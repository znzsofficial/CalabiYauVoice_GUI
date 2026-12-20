import test from 'node:test';
import assert from 'node:assert/strict';
import { proxyApi } from '../src/api/proxy.ts';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';

const origin = 'https://wiki.example.test';
const pageQuery = '/api/wiki?' + new URLSearchParams({ action: 'parse', page: '香奈美/语音台词', prop: 'parsetree', format: 'json' });
const tree = '<root><template><title>语音台词</title></template></root>';

function setup(t, reply) {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'caches');
  const stored = new Map();
  Object.defineProperty(globalThis, 'caches', { configurable: true, value: { default: {
    match: async key => stored.get(key.url)?.clone(),
    put: async (key, response) => { stored.set(key.url, response.clone()); },
  } } });
  t.after(() => {
    if (descriptor) Object.defineProperty(globalThis, 'caches', descriptor);
    else delete globalThis.caches;
  });
  const fetch = t.mock.method(globalThis, 'fetch', reply);
  const request = (path, headers = {}) => {
    const url = new URL(path, origin);
    return proxyApi(new Request(url, { headers }), undefined, url);
  };
  return { fetch, request };
}

test('GitHub stars cache only real nonnegative integer counts, including zero', async t => {
  let body;
  const { request } = setup(t, async () => new Response(body));
  for (body of ['{', 'null', '{}', ...['1', null, -1, 0.5, 2 ** 53].map(stargazers_count => JSON.stringify({ stargazers_count }))]) {
    await assert.rejects(request('/api/github-stars'), { status: 502 });
  }
  for (const stars of [0, 123]) {
    body = JSON.stringify({ stargazers_count: stars });
    const response = await request('/api/github-stars');
    assert.equal(response.headers.get('Cache-Control'), 'public, max-age=300');
    assert.deepEqual(await response.json(), { stars });
  }
});

test('site cache batch returns only validated voice hits and never contacts Wiki', async t => {
  const { fetch, request } = setup(t, async () => Response.json({ parse: { parsetree: { '*': tree } } }));
  assert.equal((await request(pageQuery)).status, 200);
  const batch = '/api/voice/cached?' + new URLSearchParams([['title', '香奈美'], ['title', '星绘']]);
  assert.deepEqual(await (await request(batch)).json(), { schemaVersion: 1, pages: [['香奈美', tree]] });
  assert.equal((await request(pageQuery + '&origin=*')).status, 200);
  assert.equal(fetch.mock.callCount(), 1);
  assert.equal((await request('/api/voice/cached?title=wrong%2Fsubpage')).status, 400);
});

test('no-store and failed voice reads do not populate or overwrite the edge cache', async t => {
  let payload = { parse: { parsetree: { '*': '<root>not voice data</root>' } } };
  const { fetch, request } = setup(t, async () => Response.json(payload));
  await request(pageQuery);
  payload = { parse: { parsetree: { '*': tree } } };
  await request(pageQuery, { 'Cache-Control': 'no-store' });
  const batch = '/api/voice/cached?' + new URLSearchParams({ title: '香奈美' });
  assert.deepEqual((await (await request(batch)).json()).pages, []);
  await request(pageQuery);
  payload = { error: { code: 'ratelimited' } };
  await request(pageQuery, { 'Cache-Control': 'no-cache' });
  assert.deepEqual((await (await request(batch)).json()).pages, [['香奈美', tree]]);
  assert.equal(fetch.mock.callCount(), 4);
});

test('malformed or incomplete Wiki metadata is never newly cached as a successful read', async t => {
  const catalog = '/api/wiki?' + new URLSearchParams({ action: 'query', list: 'categorymembers', cmtitle: 'Category:超弦体',
    cmnamespace: '0', cmtype: 'page', cmlimit: '500', format: 'json' });
  const sidebar = '/api/wiki?action=query&meta=allmessages&ammessages=sidebar&format=json';
  const members = { query: { categorymembers: [{ ns: 0, pageid: 1, title: '香奈美' }] } };
  const { request, fetch } = setup(t, async () => Response.json(payload));
  let payload;
  for (const [path, bad, good] of [
    [catalog, [{ ...members, continue: null }, { ...members, continue: { continue: '-||' } },
      { ...members, continue: { continue: '-||', cmcontinue: 'page|2' } }, { query: { categorymembers: [null] } }], members],
    [sidebar, [{ query: { allmessages: [{ '*': '无效响应 **' }] } }],
      { query: { allmessages: [{ '*': '* 首页\n** 游戏介绍' }] } }],
    [pageQuery, [{ parse: { parsetree: { '*': '<root><template><title>语音台词</title></root>' } } }],
      { parse: { parsetree: { '*': tree } } }],
  ]) {
    for (payload of bad) {
      const response = await request(path);
      assert.equal(response.headers.get('Cache-Control'), 'no-store');
      assert.deepEqual(await response.json(), payload);
    }
    payload = good;
    assert.deepEqual(await (await request(path)).json(), good);
    const calls = fetch.mock.callCount();
    assert.deepEqual(await (await request(path)).json(), good);
    assert.equal(fetch.mock.callCount(), calls, 'only the complete valid result becomes an edge hit');
  }

  const arbitrary = '/api/wiki?action=query&generator=categorymembers&gcmtitle=fixture&prop=imageinfo&format=json';
  payload = { query: { pages: {} }, continue: { continue: '-||' } };
  for (let i = 0; i < 2; i++) assert.equal((await request(arbitrary)).headers.get('Cache-Control'), 'no-store');
  assert.equal(fetch.mock.callCount(), 11);
});

test('explicit revalidation bypasses reads and sends cache directives while keeping route keys isolated', async t => {
  let count = 0;
  const { request } = setup(t, async (_url, options) => {
    count++;
    const headers = new Headers(options.headers);
    assert.equal(headers.get('Cache-Control'), count === 2 ? 'no-cache' : count === 3 ? 'no-store' : null);
    assert.equal(options.cache, count === 2 || count === 3 ? 'no-store' : undefined);
    return Response.json({ parse: { parsetree: { '*': tree } }, count });
  });
  assert.equal((await (await request(pageQuery)).json()).count, 1);
  const refreshed = await request(pageQuery, { 'Cache-Control': 'max-age=0, no-cache' });
  assert.equal(refreshed.headers.get('Cache-Control'), 'no-store');
  assert.equal((await refreshed.json()).count, 2);
  assert.equal((await (await request(pageQuery, { 'Cache-Control': 'no-store' })).json()).count, 3);
  assert.equal((await (await request(pageQuery)).json()).count, 2);
  assert.equal((await (await request(pageQuery + '&extra=1')).json()).count, 4);
  assert.equal((await (await request(pageQuery)).json()).count, 2);
});

test('the Workers runtime shares a successful voice lookup with cache-only reads', async () => {
  const worker = await build({
    stdin: { contents: `
      import { proxyApi } from './src/api/proxy.ts';
      export default { async fetch(request, env) {
        return proxyApi(request, env, new URL(request.url));
      } };
    `, resolveDir: process.cwd() }, bundle: true, format: 'esm', platform: 'browser', write: false,
  });
  let requests = 0;
  const cacheControls = [];
  const largeTree = tree.replace('</root>', `${'a'.repeat(322_000)}</root>`);
  const miniflare = new Miniflare({
    modules: true, script: worker.outputFiles[0].text, compatibilityDate: '2026-05-25',
    outboundService: async request => {
      requests++;
      cacheControls.push(request.headers.get('Cache-Control'));
      return Response.json({ parse: { parsetree: { '*': largeTree } } });
    },
  });
  try {
    assert.equal((await miniflare.dispatchFetch(origin + pageQuery)).status, 200);
    const query = new URLSearchParams({ title: '香奈美' });
    const response = await miniflare.dispatchFetch(`${origin}/api/voice/cached?${query}`);
    assert.equal(response.status, 200);
    assert.deepEqual((await response.json()).pages, [['香奈美', largeTree]]);
    assert.equal(requests, 1);
    const refresh = await miniflare.dispatchFetch(origin + pageQuery, { headers: { 'Cache-Control': 'no-cache' } });
    assert.equal(refresh.status, 200);
    assert.match(cacheControls[1], /\bno-cache\b/);
    assert.equal(requests, 2);
  } finally {
    await miniflare.dispose();
  }
});

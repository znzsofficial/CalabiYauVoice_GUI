import test from 'node:test';
import assert from 'node:assert/strict';
import { proxyApi } from '../src/api/proxy.js';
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

test('the Workers runtime shares a successful voice lookup with cache-only reads', async () => {
  const worker = await build({
    stdin: { contents: `
      import { proxyApi } from './src/api/proxy.js';
      export default { async fetch(request, env) {
        return proxyApi(request, env, new URL(request.url));
      } };
    `, resolveDir: process.cwd() }, bundle: true, format: 'esm', platform: 'browser', write: false,
  });
  let requests = 0;
  const largeTree = tree.replace('</root>', `${'a'.repeat(322_000)}</root>`);
  const miniflare = new Miniflare({
    modules: true, script: worker.outputFiles[0].text, compatibilityDate: '2026-05-25',
    outboundService: async () => {
      requests++;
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
  } finally {
    await miniflare.dispose();
  }
});

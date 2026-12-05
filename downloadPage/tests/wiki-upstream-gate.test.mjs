import assert from 'node:assert/strict';
import test from 'node:test';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';

const voice = '/api/wiki?' + new URLSearchParams({ action: 'parse', page: '香奈美/语音台词', prop: 'parsetree', format: 'json' });
const generic = '/api/wiki?action=query&list=search&srsearch=test';
const media = site => '/api/file-download?' + new URLSearchParams({ url: site });
const origin = 'https://example.test';
const wikiHost = 'wiki.biligame.com';
const cdnHost = 'patchwiki.biligame.com';
const voiceTree = '<root><template><title>语音台词</title></template></root>';

async function setup(t, outboundService) {
  const { outputFiles } = await build({
    stdin: { contents: `import { proxyApi } from './src/api/proxy.js';
      import { recordWikiBlock } from './src/api/wikiUpstreamGate.js';
      export default { async fetch(request, env) {
        const url = new URL(request.url);
        if (url.pathname === '/fixture/age-cache') {
          const key = new URL('/api/wiki-cache-v2', url);
          key.search = url.search;
          key.searchParams.sort();
          const hit = await caches.default.match(key);
          const aged = new Response(hit.body, hit);
          aged.headers.set('X-Wiki-Fresh-Until', '0');
          await caches.default.put(key, aged);
          return new Response(null, { status: 204 });
        }
        if (url.pathname === '/fixture/report-block') {
          return recordWikiBlock(env.DB, 'wiki.biligame.com', Number(url.searchParams.get('status')), url.searchParams.get('retry'));
        }
        return proxyApi(request, env, url);
      } };`, resolveDir: process.cwd() },
    bundle: true, write: false, platform: 'browser', format: 'esm',
  });
  const worker = new Miniflare({ modules: true, script: outputFiles[0].text, compatibilityDate: '2026-05-25',
    d1Databases: ['DB'], outboundService });
  t.after(() => worker.dispose());
  const db = await worker.getD1Database('DB');
  await db.prepare('CREATE TABLE maintenance_state (key TEXT PRIMARY KEY, value TEXT)').run();
  return {
    request: (path, options) => worker.dispatchFetch(origin + path, options),
    expire: host => db.prepare("UPDATE maintenance_state SET value=json_set(value,'$.until',0) WHERE key=?").bind(`wiki_upstream:${host}`).run(),
    state: async host => {
      const row = await db.prepare('SELECT value FROM maintenance_state WHERE key=?').bind(`wiki_upstream:${host}`).first();
      return row && JSON.parse(row.value);
    },
  };
}

test('567 is shared by requests from independent clients; cache and the healthy CDN stay usable', async t => {
  const calls = [];
  const { request, state } = await setup(t, async req => {
    const url = new URL(req.url);
    calls.push(url);
    if (url.hostname === cdnHost) return new Response('file', { headers: { 'Content-Type': 'audio/mpeg' } });
    if (url.searchParams.get('prop') === 'parsetree') return Response.json({ parse: { parsetree: { '*': voiceTree } } });
    return new Response(null, { status: 567, headers: { 'Retry-After': '401' } });
  });
  assert.equal((await request(voice)).status, 200);
  const refused = await request(generic);
  assert.equal(refused.status, 503);
  assert.ok(Number(refused.headers.get('Retry-After')) >= 400);
  assert.deepEqual(await refused.json(), { error: 'Wiki 暂时限制访问，请稍后再试', errorCode: 'wiki_upstream_cooldown', upstreamStatus: 567 });
  assert.equal((await request(generic, { headers: { 'X-Guest-Id': 'another-user' } })).status, 503);
  assert.equal((await request(media(`https://${wikiHost}/klbq/Special:Redirect/file/test.mp3`))).status, 503);
  assert.equal((await request(voice)).status, 200);
  assert.equal((await request(media(`https://${cdnHost}/images/test.mp3`))).status, 200);
  assert.equal(calls.length, 3);
  assert.equal((await state(wikiHost)).status, 567);
  assert.equal(await state(cdnHost), null);
});

test('recovery is a single probe and busy is distinct from cooldown', async t => {
  let markStarted, finishResponse;
  const started = new Promise(resolve => { markStarted = resolve; });
  const waiting = new Promise(resolve => { finishResponse = resolve; });
  let calls = 0;
  const { request, expire, state } = await setup(t, async () => {
    calls++;
    if (calls === 1) return Response.json({ error: { code: 'ratelimited' } });
    if (calls === 2) {
      markStarted();
      await waiting;
    }
    return Response.json({ query: { search: [] } });
  });
  assert.equal((await request(generic)).status, 429);
  await expire(wikiHost);
  const probe = request(generic);
  await started;
  try {
    const busy = await request(generic + '2');
    assert.equal(busy.status, 503);
    assert.equal(busy.headers.get('Retry-After'), '2');
    assert.equal((await busy.json()).errorCode, 'wiki_upstream_busy');
    assert.equal(calls, 2);
  } finally { finishResponse(); }
  assert.equal((await probe).status, 200);
  assert.equal(await state(wikiHost), null);
  assert.equal((await request(generic)).status, 200);
  assert.equal(calls, 3);
});

test('a stale public record survives policy refusal and is never sent as fresh', async t => {
  let calls = 0;
  const { request } = await setup(t, async () => {
    calls++;
    return calls === 1 ? Response.json({ parse: { parsetree: { '*': voiceTree } } }) : new Response('<html>blocked</html>');
  });
  assert.equal((await request(voice)).status, 200);
  // An explicit refresh bypasses the stored record, but a failed refresh cannot replace it.
  const refresh = await request(voice, { headers: { 'Cache-Control': 'no-cache' } });
  assert.equal(refresh.status, 503);
  assert.equal((await refresh.json()).upstreamStatus, 567);
  assert.equal((await request(voice.replace('/api/wiki', '/fixture/age-cache'))).status, 204);
  const stale = await request(voice);
  assert.equal(stale.headers.get('X-Wiki-Cache'), 'stale');
  assert.equal(stale.headers.get('Cache-Control'), 'no-store');
  assert.deepEqual(await stale.json(), { parse: { parsetree: { '*': voiceTree } } });
  assert.equal(calls, 2);
});

test('a new refusal wins over a late successful probe and a shorter refusal', async t => {
  let markStarted, finishResponse;
  const started = new Promise(resolve => { markStarted = resolve; });
  const waiting = new Promise(resolve => { finishResponse = resolve; });
  const { request, expire, state } = await setup(t, async () => {
    markStarted();
    await waiting;
    return Response.json({ query: { search: [] } });
  });
  await request('/fixture/report-block?status=429&retry=120');
  await expire(wikiHost);
  const probe = request(generic);
  await started;
  try {
    await request('/fixture/report-block?status=567&retry=400');
    const latest = await state(wikiHost);
    const shorter = await request('/fixture/report-block?status=429&retry=60');
    assert.equal(shorter.status, 503);
    assert.equal((await shorter.json()).upstreamStatus, 567);
    assert.deepEqual(await state(wikiHost), latest);
  } finally { finishResponse(); }
  assert.equal((await probe).status, 200);
  assert.equal((await state(wikiHost)).status, 567);
  assert.equal((await request(generic + '2')).status, 503);
});

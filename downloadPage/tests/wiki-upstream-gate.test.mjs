import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';

const voice = '/api/wiki?' + new URLSearchParams({ action: 'parse', page: '香奈美/语音台词', prop: 'parsetree', format: 'json' });
const generic = '/api/wiki?action=query&list=search&srsearch=test';
const media = site => '/api/file-download?' + new URLSearchParams({ url: site });
const origin = 'https://example.test';
const wikiHost = 'wiki.biligame.com';
const cdnHost = 'patchwiki.biligame.com';
const voiceTree = '<root><template><title>语音台词</title></template></root>';
const workerConfig = JSON.parse(await readFile(new URL('../wrangler.jsonc', import.meta.url), 'utf8'));

async function setup(t, outboundService) {
  const { outputFiles } = await build({
    stdin: { contents: `import { proxyApi } from './src/api/proxy.ts';
      import { recordWikiBlock } from './src/api/wikiUpstreamGate.ts';
      export default { async fetch(request, env, ctx) {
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
        if (request.headers.has('X-Fixture-Cancellation')) {
          const controller = new AbortController();
          const timer = setTimeout(() => controller.abort(), 500);
          try { return await proxyApi(new Request(request, { signal: controller.signal }), env, url, ctx); }
          catch (error) {
            if (error.name !== 'AbortError') throw error;
            return new Response(null, { status: 499 });
          } finally { clearTimeout(timer); }
        }
        return proxyApi(request, env, url);
      } };`, resolveDir: process.cwd() },
    bundle: true, write: false, platform: 'browser', format: 'esm',
  });
  const worker = new Miniflare({ modules: true, script: outputFiles[0].text,
    compatibilityDate: workerConfig.compatibility_date, compatibilityFlags: workerConfig.compatibility_flags,
    d1Databases: ['DB'], outboundService });
  t.after(() => worker.dispose());
  const db = await worker.getD1Database('DB');
  await db.prepare('CREATE TABLE maintenance_state (key TEXT PRIMARY KEY, value TEXT)').run();
  return {
    request: (path, options) => worker.dispatchFetch(origin + path, options),
    failStore: () => db.prepare('DROP TABLE maintenance_state').run(),
    seedGate: value => db.prepare('INSERT OR REPLACE INTO maintenance_state(key,value) VALUES (?,?)')
      .bind(`wiki_upstream:${wikiHost}`, value).run(),
    expire: host => db.prepare("UPDATE maintenance_state SET value=json_set(value,'$.until',0) WHERE key=?").bind(`wiki_upstream:${host}`).run(),
    state: async host => {
      const row = await db.prepare('SELECT value FROM maintenance_state WHERE key=?').bind(`wiki_upstream:${host}`).first();
      return row && JSON.parse(row.value);
    },
  };
}

test('corrupt gates recover through cooldown and a probe without allowing a burst or losing a newer refusal', async t => {
  let calls = 0;
  const { request, state, seedGate, expire } = await setup(t, async () => {
    calls++;
    return Response.json({ query: { search: [] } });
  });
  for (const raw of [null, '{', 'null', '[]', '{"status":200,"until":0}', '{"status":567,"until":"0"}',
    '{"status":429,"until":-1}', '{"status":503,"until":0,"probe":"orphan"}']) {
    await seedGate(raw);
    const response = await request(generic);
    assert.equal(response.status, 503);
    assert.equal((await response.json()).errorCode, 'wiki_upstream_cooldown');
    assert.ok((await state(wikiHost)).until > Date.now());
  }
  const deadline = Date.now() + 120_000;
  await seedGate(`{"status":567.0,"until":${deadline}.0}`);
  const shorter = await request('/fixture/report-block?status=429&retry=60');
  assert.equal(shorter.status, 503);
  assert.deepEqual(await state(wikiHost), { status: 567, until: deadline });
  await seedGate(JSON.stringify({ status: 567, until: deadline, probeUntil: 'oops' }));
  await Promise.all([request(generic), request(generic), request(generic)]);
  assert.equal((await state(wikiHost)).until, deadline);
  await seedGate('{');
  await Promise.all([request(generic), request('/fixture/report-block?status=567&retry=400')]);
  assert.equal((await state(wikiHost)).status, 567);
  assert.equal(calls, 0);
  await expire(wikiHost);
  assert.equal((await request(generic)).status, 200);
  assert.equal(calls, 1);
  assert.equal(await state(wikiHost), null);
});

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

test('a definitive missing file clears recovery without masking its status or blocking other queries', async t => {
  const { request, expire, state } = await setup(t, async req => new URL(req.url).pathname.endsWith('/missing.mp3')
    ? new Response('missing', { status: 404, headers: { 'Content-Type': 'text/html' } })
    : Response.json({ query: { search: [] } }));
  await request('/fixture/report-block?status=567&retry=60');
  await expire(wikiHost);
  const missing = await request(media(`https://${wikiHost}/klbq/Special:Redirect/file/missing.mp3`));
  assert.equal(missing.status, 404);
  assert.equal(missing.headers.get('Retry-After'), null);
  assert.equal(await state(wikiHost), null);
  assert.equal((await request(generic)).status, 200);
});

test('a gate-store outage preserves stale public data and returns a clear 503 for uncached requests', async t => {
  let calls = 0;
  const { request, failStore } = await setup(t, async () => {
    calls++;
    return Response.json({ parse: { parsetree: { '*': voiceTree } } });
  });
  await request(voice);
  await request(voice.replace('/api/wiki', '/fixture/age-cache'));
  await failStore();
  const stale = await request(voice);
  assert.equal(stale.status, 200);
  assert.equal(stale.headers.get('X-Wiki-Cache'), 'stale');
  assert.deepEqual(await stale.json(), { parse: { parsetree: { '*': voiceTree } } });
  for (const path of [generic, media(`https://${wikiHost}/klbq/test.mp3`)]) {
    const unavailable = await request(path);
    assert.equal(unavailable.status, 503);
    assert.equal(unavailable.headers.get('Retry-After'), '5');
    assert.deepEqual(await unavailable.json(), { error: 'Wiki 暂时无法确认访问状态，请稍后再试', errorCode: 'wiki_upstream_busy' });
  }
  assert.equal(calls, 1);
});

test('an aborted request releases the probe without extending cooldown', { timeout: 15_000 }, async t => {
  const held = Promise.withResolvers();
  const { request, expire, state } = await setup(t, async req => {
    const url = new URL(req.url);
    if (url.searchParams.get('srsearch') === 'cancel') await held.promise;
    return Response.json({ query: { search: [] } });
  });
  await request('/fixture/report-block?status=567&retry=60');
  await expire(wikiHost);
  try {
    const cancelled = await request(generic.replace('srsearch=test', 'srsearch=cancel'), { headers: { 'X-Fixture-Cancellation': '1' } });
    assert.equal(cancelled.status, 499);
    assert.deepEqual(await state(wikiHost), { status: 567, until: 0 });
    assert.equal((await request(generic)).status, 200);
    assert.equal(await state(wikiHost), null);
  } finally { held.resolve(); }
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

test('a 503 preserves old data, honors Retry-After, and a malformed recovery cannot release the gate', async t => {
  let calls = 0;
  const lastGood = { parse: { parsetree: { '*': voiceTree } } };
  const { request, expire, state } = await setup(t, async () => {
    calls++;
    if (calls === 1) return Response.json(lastGood);
    if (calls === 2) return new Response(null, { status: 503, headers: { 'Retry-After': '80' } });
    if (calls === 3) return Response.json({ parse: {} });
    return Response.json(lastGood);
  });
  await request(voice);
  await request(voice.replace('/api/wiki', '/fixture/age-cache'));

  const old = await request(voice);
  assert.equal(old.headers.get('X-Wiki-Cache'), 'stale');
  assert.equal(old.headers.get('Cache-Control'), 'no-store');
  assert.ok(Number(old.headers.get('Retry-After')) >= 79);
  assert.deepEqual(await old.json(), lastGood);
  for (const path of [generic, generic + '2', media(`https://${wikiHost}/klbq/test.mp3`)]) {
    const blocked = await request(path);
    assert.equal(blocked.status, 503);
    assert.equal((await blocked.json()).upstreamStatus, 503);
  }
  assert.equal(calls, 2);

  await expire(wikiHost);
  const staleAfterProbe = await request(voice);
  assert.equal(staleAfterProbe.headers.get('X-Wiki-Cache'), 'stale');
  assert.deepEqual(await staleAfterProbe.json(), lastGood);
  const retry = await request(generic + '3');
  assert.equal(retry.status, 503);
  assert.ok(Number(retry.headers.get('Retry-After')) >= 29);
  assert.equal((await state(wikiHost)).probe, undefined);
  assert.equal(calls, 3);

  await expire(wikiHost);
  const recovered = await request(voice);
  assert.equal(recovered.headers.get('X-Wiki-Cache'), null);
  assert.equal(await state(wikiHost), null);
  assert.equal(calls, 4);
});

test('a failed file probe retains a longer Retry-After and the cooldown stays on its own origin', async t => {
  const calls = [];
  let retryDate;
  const balanceHost = 'klbq-prod-www.idreamsky.com';
  const { request, expire, state } = await setup(t, async req => {
    const host = new URL(req.url).hostname;
    calls.push(host);
    if (host === cdnHost) return new Response('audio', { headers: { 'Content-Type': 'audio/mpeg' } });
    if (host === balanceHost) {
      assert.equal(req.headers.get('Cache-Control'), 'no-cache');
      assert.equal(req.headers.has('X-Wiki-Cookie'), false);
      return Response.json({ code: 0 }, { headers: { 'Cache-Control': 'public, max-age=600' } });
    }
    retryDate = new Date(Date.now() + 75_000).toUTCString();
    return new Response(null, { status: 502, headers: { 'Retry-After': retryDate } });
  });
  await request('/fixture/report-block?status=503&retry=15');
  await expire(wikiHost);
  const path = media(`https://${wikiHost}/klbq/test.mp3`);
  const failed = await request(path);
  assert.equal(failed.status, 502);
  assert.equal(failed.headers.get('Retry-After'), retryDate);
  const blocked = await request(path);
  assert.equal(blocked.status, 503);
  assert.ok(Number(blocked.headers.get('Retry-After')) >= 73);
  assert.equal((await request(media(`https://${cdnHost}/images/test.mp3`))).status, 200);
  const balance = await request('/api/balance/settings', { headers: { 'Cache-Control': 'no-cache', 'X-Wiki-Cookie': 'test' } });
  assert.equal(balance.status, 200);
  assert.equal(balance.headers.get('Cache-Control'), 'no-store');
  assert.equal(await state(cdnHost), null);
  assert.deepEqual(calls, [wikiHost, cdnHost, balanceHost]);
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

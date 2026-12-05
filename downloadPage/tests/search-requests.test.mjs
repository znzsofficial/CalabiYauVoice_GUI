import test from 'node:test';
import assert from 'node:assert/strict';
import { build } from 'esbuild';
import { setImmediate as immediate } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import JSZip from 'jszip';

// In-memory bundles resolve the application's extensionless TS imports without
// writing shared build output. Every test gets fresh module-level caches/queue.
const bundles = await Promise.all(['searchApi.ts', 'voice/voiceIndexBuilder.ts', 'download/index.ts', 'exactFileLookup.ts', '../nav/media.ts'].map(async entry => {
  const result = await build({ entryPoints: [fileURLToPath(new URL(`../src/search/${entry}`, import.meta.url))], bundle: true, write: false, format: 'esm', platform: 'browser' });
  return result.outputFiles[0].text;
}));
let moduleId = 0;
const load = (index = 0) => import(`data:text/javascript;base64,${Buffer.from(bundles[index]).toString('base64')}#${moduleId++}`);
const json = (body = {}, status = 200, headers = {}) => new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json', ...headers } });
const flush = async () => { for (let i = 0; i < 6; i++) await immediate(); };
const deferred = () => { let resolve, reject; const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; }); return { promise, resolve, reject }; };
const abortError = () => new DOMException('cancelled', 'AbortError');

function setup(t, fetcher) {
  let now = 0;
  let sequence = 0;
  const timers = new Map();
  const calls = [];
  t.mock.method(Date, 'now', () => now);
  t.mock.method(globalThis, 'setTimeout', (callback, delay) => {
    const id = ++sequence;
    timers.set(id, { at: now + delay, callback });
    return id;
  });
  t.mock.method(globalThis, 'clearTimeout', id => timers.delete(id));
  t.mock.method(globalThis, 'fetch', (url, options) => {
    calls.push({ url, at: now, signal: options?.signal });
    return fetcher(url, options, calls.length);
  });
  return {
    calls, timers,
    async advance(ms) {
      const until = now + ms;
      for (;;) {
        const next = [...timers].filter(([, timer]) => timer.at <= until).sort((a, b) => a[1].at - b[1].at)[0];
        if (!next) break;
        now = next[1].at;
        timers.delete(next[0]);
        next[1].callback();
        await flush();
      }
      now = until;
      await flush();
    },
  };
}

test('Wiki misses are serial, with a 6.5s quiet period after success and failure', async t => {
  const first = deferred();
  const clock = setup(t, (_url, _options, n) => n === 1 ? first.promise : n === 2 ? Promise.reject(new Error('offline')) : Promise.resolve(json()));
  const api = await load();
  const a = api.fetchWithTimeout('/api/wiki?a', 20_000);
  const b = api.fetchWithTimeout('/api/wiki?b', 20_000);
  const failed = assert.rejects(b, /offline/);
  const c = api.fetchWithTimeout('/api/wiki?c', 20_000);
  await clock.advance(1_000);
  assert.equal(clock.calls.length, 1);
  first.resolve(json());
  await a;
  await clock.advance(6_499);
  assert.equal(clock.calls.length, 1);
  await clock.advance(1);
  await failed;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 7_500]);
  await clock.advance(6_500);
  await c;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 7_500, 14_000]);
  assert.equal(clock.timers.size, 0);
});

test('exact file lists share one lookup and retain the requested names and order', async t => {
  const info = (url, size) => [{ url: `https://patchwiki.biligame.com/${url}.mp3`, size, mime: 'audio/mpeg' }];
  const clock = setup(t, async () => json({ query: {
    normalized: [{ from: 'File:demo_曲.mp3', to: '文件:Demo 曲.mp3' }],
    redirects: [
      { from: '文件:Demo 曲.mp3', to: '文件:香奈美角色曲.mp3' },
      { from: '文件:另一个名字.mp3', to: '香奈美角色曲伴奏.mp3' },
    ],
    pages: [
      { title: '文件:不存在.mp3', ns: 6, missing: true },
      { title: '文件:香奈美角色曲伴奏.mp3', ns: 6, imageinfo: info('backing', 55) },
      { title: '文件:香奈美角色曲.mp3', ns: 6, imageinfo: info('song', 77) },
    ],
  } }));
  const api = await load(3);
  const names = api.parseFileNames(' File:demo_曲.mp3,不存在.mp3，\n文件：香奈美角色曲伴奏.mp3；demo 曲.mp3、不能|用.mp3\n另一个名字.mp3');
  assert.deepEqual(names, ['demo_曲.mp3', '不存在.mp3', '香奈美角色曲伴奏.mp3', '不能|用.mp3', '另一个名字.mp3']);
  assert.deepEqual(api.parseFileNames('"Track, Remix.mp3";"歌名；伴奏.mp3"\n'), ['Track, Remix.mp3', '歌名；伴奏.mp3']);
  const { matches, error } = await api.lookupExactFiles(names);
  assert.equal(error, undefined);
  assert.deepEqual(matches.map(result => [result.name, result.status, result.file?.name, result.file?.size]), [
    [names[0], 'found', names[0], 77], [names[1], 'missing', undefined, undefined],
    [names[2], 'found', names[2], 55], [names[3], 'invalid', undefined, undefined],
    [names[4], 'missing', undefined, undefined],
  ]);
  assert.equal(clock.calls.length, 1);
  const params = new URL(clock.calls[0].url, 'https://example.test').searchParams;
  assert.equal(params.get('titles'), 'File:demo_曲.mp3|File:不存在.mp3|File:香奈美角色曲伴奏.mp3|File:另一个名字.mp3');
  assert.equal(params.get('prop'), 'imageinfo');
});

test('a broken imageinfo page does not become a fresh browser cache entry', async t => {
  const clock = setup(t, async (_url, _options, call) => json(call === 1 ? {
    continue: { continue: '||' },
    query: { pages: [
      { ns: 6, title: 'File:Demo A.png', imageinfo: [{ url: 'https://example.test/a.png' }] },
    ] },
  } : { query: { pages: [
    { ns: 6, title: 'File:Demo A.png', imageinfo: [{ url: 'https://example.test/a.png' }] },
    { ns: 6, title: 'File:Demo B.png', imageinfo: [{ url: 'https://example.test/b.png' }] },
  ] } }));
  const { lookupExactFiles } = await load(3);
  const names = ['Demo A.png', 'Demo B.png'];
  const incomplete = await lookupExactFiles(names);
  assert.deepEqual(incomplete.matches.map(row => row.status), ['found', 'unresolved']);
  assert.ok(incomplete.error);

  const retry = lookupExactFiles(names);
  await clock.advance(6_500);
  const resolved = await retry;
  assert.equal(clock.calls.length, 2);
  assert.deepEqual(resolved.matches.map(row => row.status), ['found', 'found']);
});

test('a refresh blocked by a short cooldown invalidates the old browser cache hit', async t => {
  const clock = setup(t, async (url, _options, call) => url.includes('gate') ? json({
    errorCode: 'wiki_upstream_cooldown', upstreamStatus: 429,
  }, 429, { 'Retry-After': '3' }) : json({ call }));
  const { fetchWithTimeout } = await load();
  const url = '/api/wiki?demo=old';
  assert.deepEqual(await (await fetchWithTimeout(url, 10_000)).json(), { call: 1 });
  const blocked = assert.rejects(fetchWithTimeout('/api/wiki?gate', 10_000), { name: 'WikiBackoffError' });
  await clock.advance(6_500);
  await blocked;
  await assert.rejects(fetchWithTimeout(url, 10_000, undefined, true), { name: 'WikiBackoffError' });

  const retry = fetchWithTimeout(url, 10_000);
  // Cooldown is still active at first, so the next normal read must also reject instead of hitting cache.
  await assert.rejects(retry, { name: 'WikiBackoffError' });
  await clock.advance(6_500);
  assert.deepEqual(await (await fetchWithTimeout(url, 10_000)).json(), { call: 3 });
  assert.equal(clock.calls.length, 3);
});

test('file lookup follows Wiki continuation and serializes batches above the Wiki title limit', async t => {
  const clock = setup(t, async (url, _options, request) => {
    const params = new URL(url, 'https://example.test').searchParams;
    const titles = params.get('titles').split('|');
    if (request === 1) {
      assert.equal(titles.length, 50);
      return json({ continue: { continue: '||', iicontinue: 'next' }, query: { pages: [] } });
    }
    if (request === 2) assert.equal(params.get('iicontinue'), 'next');
    return json({ query: { pages: titles.map(title => ({ title, ns: 6, imageinfo: [{ url: 'https://patchwiki.biligame.com/file.mp3' }] })) } });
  });
  const api = await load(3);
  const pending = api.lookupExactFiles(Array.from({ length: 51 }, (_, index) => `test-${index}.mp3`));
  await flush();
  await clock.advance(6_500);
  await clock.advance(6_500);
  assert.equal((await pending).matches.filter(match => match.status === 'found').length, 51);
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6500, 13000]);
});

test('a later exact-file request failure preserves completed matches and marks unchecked names', async t => {
  const clock = setup(t, async (_url, _options, request) => request === 1 ? json({ query: { pages: [
    { title: '文件:test-0.mp3', ns: 6, imageinfo: [{ url: 'https://patchwiki.biligame.com/file.mp3' }] },
  ] } }) : json({}, 429));
  const api = await load(3);
  const pending = api.lookupExactFiles(Array.from({ length: 51 }, (_, index) => `test-${index}.mp3`));
  await flush();
  await clock.advance(6_500);
  const { matches, error } = await pending;
  assert.equal(error.status, 429);
  assert.deepEqual([matches[0].status, matches[1].status, matches.at(-1).status], ['found', 'missing', 'unresolved']);
});

test('a failed file lookup continuation preserves hits already returned in the same batch', async t => {
  const clock = setup(t, async (_url, _options, request) => request === 1 ? json({
    continue: { continue: '||', iicontinue: 'next' },
    query: { pages: [{ title: '文件:found.mp3', ns: 6, imageinfo: [{ url: 'https://patchwiki.biligame.com/file.mp3' }] }] },
  }) : json({}, 429));
  const api = await load(3);
  const pending = api.lookupExactFiles(['found.mp3', 'unchecked.mp3']);
  await flush();
  await clock.advance(6_500);
  const { matches, error } = await pending;
  assert.equal(error.status, 429);
  assert.deepEqual(matches.map(match => match.status), ['found', 'unresolved']);
});

test('exact file validation keeps valid equivalents and strips only the outer Wiki namespace', async t => {
  const api = await load(3);
  const tooLong = `A${'_'.repeat(260)}B.mp3`;
  const names = api.parseFileNames(`${tooLong}, A_B.mp3; 文件：文件:冒号.mp3; File:文件：全角.mp3; Alias.mp3`);
  assert.deepEqual(names, [tooLong, 'A_B.mp3', '文件:冒号.mp3', '文件：全角.mp3', 'Alias.mp3']);
  const url = 'https://patchwiki.biligame.com/original.mp3';
  const clock = setup(t, async (_url, _options) => json({ query: {
    redirects: [{ from: 'File:Alias.mp3', to: '文件:文件：全角.mp3' }],
    pages: [
      { ns: 6, title: '文件:A B.mp3', imageinfo: [{ url }] },
      { ns: 6, title: 'File:文件:冒号.mp3', imageinfo: [{ url }] },
      { ns: 6, title: '文件:文件：全角.mp3', imageinfo: [{ url }] },
    ],
  } }));
  const { matches, error } = await api.lookupExactFiles(names);
  assert.equal(error, undefined);
  assert.deepEqual(matches.map(row => [row.status, row.file?.name]), [
    ['invalid', undefined], ['found', 'A_B.mp3'], ['found', '文件_冒号.mp3'], ['found', '文件：全角.mp3'], ['found', 'Alias.mp3'],
  ]);
  assert.equal(new URL(clock.calls[0].url, 'https://local.test').searchParams.get('titles'),
    'File:A_B.mp3|File:文件:冒号.mp3|File:文件：全角.mp3|File:Alias.mp3');
});

test('stale exact file continuation cannot override fresh missing or supply an unverified address', async t => {
  const url = 'https://patchwiki.biligame.com/old.mp3';
  const clock = setup(t, async (_url, _options, n) => n === 1 ? json({
    continue: { iicontinue: 'next', continue: '||' },
    query: { pages: [{ title: 'File:Removed.mp3', ns: 6, missing: true }] },
  }) : json({ query: { pages: [
    { title: 'File:Removed.mp3', ns: 6, imageinfo: [{ url }] },
    { title: 'File:Unchecked.mp3', ns: 6, imageinfo: [{ url }] },
  ] } }, 200, { 'x-wiki-cache': 'stale', 'cache-control': 'no-store' }));
  const api = await load(3);
  const pending = api.lookupExactFiles(['Removed.mp3', 'Unchecked.mp3']);
  await flush();
  await clock.advance(6_500);
  const { matches, error } = await pending;
  assert.match(error.message, /新旧状态不一致/);
  assert.deepEqual(matches.map(row => row.status), ['missing', 'unresolved']);
  assert.equal(clock.calls.length, 2);
});

test('manual exact retry bypasses cached rows and keeps prior hits only for unresolved names', async t => {
  const url = 'https://patchwiki.biligame.com/file.mp3';
  const headers = [];
  const clock = setup(t, async (_url, options, n) => {
    headers.push(options.headers['Cache-Control']);
    return n === 1 ? json({ query: { pages: ['Removed.mp3', 'Unchecked.mp3'].map(name => ({
      title: `File:${name}`, ns: 6, imageinfo: [{ url }],
    })) } }) : json({
      continue: { titles: 'not-a-cursor', iicontinue: 'next' },
      query: { pages: [{ title: 'File:Removed.mp3', ns: 6, missing: true }] },
    });
  });
  const api = await load(3);
  const names = ['Removed.mp3', 'Unchecked.mp3'];
  const first = await api.lookupExactFiles(names);
  const retry = api.lookupExactFiles(names, undefined, true);
  await clock.advance(6_500);
  const result = await retry;
  assert.match(result.error.message, /无效的分页标记/);
  assert.deepEqual(api.retainExactFileMatches(result.matches, first.matches).map(row => [row.status, row.stale]), [
    ['missing', undefined], ['found', true],
  ]);
  assert.deepEqual(headers, [undefined, 'no-cache']);
  assert.equal(clock.calls.length, 2);
});

test('ZIP filenames are safe to extract on case-insensitive file systems', async () => {
  const { uniqueFileName } = await load(2);
  const names = new Set();
  assert.equal(uniqueFileName('Demo.mp3', names), 'Demo.mp3');
  assert.equal(uniqueFileName('demo.mp3', names), 'demo-2.mp3');
  assert.equal(uniqueFileName('Demo-2.MP3', names), 'Demo-2-2.MP3');
});

test('exact file downloads prefer CDN and fall back to the proxy on incomplete media', async t => {
  const cdnUrl = 'https://patchwiki.biligame.com/kanami.mp3';
  const clock = setup(t, async (url, _options, request) => new Response(request === 1 ? 'x' : 'mp3'));
  const { downloadFilesInParallel } = await load(2);
  const [file] = await downloadFilesInParallel([{ name: '香奈美角色曲.mp3', url: cdnUrl, size: 3 }], 1, () => {}, { preferDirect: true });
  assert.equal(await file.blob.text(), 'mp3');
  assert.deepEqual(clock.calls.map(call => call.url), [cdnUrl, `/api/file-download?url=${encodeURIComponent(cdnUrl)}`]);
});

test('a generic HTTP 503 observes the usual request gap without starting a cooldown', async t => {
  const clock = setup(t, (_url, _options, n) => Promise.resolve(n === 1 ? json({}, 503) : json()));
  const api = await load();
  await assert.rejects(api.fetchWithTimeout('/api/wiki?bad', 1_000), /Wiki/);
  const next = api.fetchWithTimeout('/api/wiki?good', 1_000);
  await clock.advance(6_499);
  assert.equal(clock.calls.length, 1);
  await clock.advance(1);
  await next;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6_500]);
});

test('queued duplicate cache misses become immediate hits without taking another request slot', async t => {
  const first = deferred();
  const clock = setup(t, (_url, _options, n) => n === 1 ? first.promise : Promise.resolve(json()));
  const api = await load();
  const a = api.fetchWithTimeout('/api/wiki?same', 10_000);
  const duplicate = api.fetchWithTimeout('/api/wiki?same', 10_000);
  const next = api.fetchWithTimeout('/api/wiki?other', 10_000);
  first.resolve(json());
  await Promise.all([a, duplicate]);
  assert.equal(clock.calls.length, 1);
  await clock.advance(6_500);
  await next;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6_500]);
});

test('pre-aborted and queued cancellation remove work without shifting the lane', async t => {
  const clock = setup(t, async () => json());
  const api = await load();
  const cancelled = new AbortController();
  cancelled.abort();
  await assert.rejects(api.fetchWithTimeout('/api/wiki?never', 1_000, cancelled.signal), { name: 'AbortError' });
  await api.fetchWithTimeout('/api/wiki?first', 1_000);
  const queued = new AbortController();
  const rejected = assert.rejects(api.fetchWithTimeout('/api/wiki?cancel', 1_000, queued.signal), { name: 'AbortError' });
  const next = api.fetchWithTimeout('/api/wiki?next', 1_000);
  queued.abort();
  await rejected;
  await clock.advance(6_500);
  await next;
  assert.deepEqual(clock.calls.map(call => call.url), ['/api/wiki?first', '/api/wiki?next']);
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6_500]);
  assert.equal(clock.timers.size, 0);
});

test('in-flight abort retains the quiet period, never caches its response, and does not poison later work', async t => {
  const clock = setup(t, (_url, options, n) => n === 1 ? new Promise((_ok, reject) => options.signal.addEventListener('abort', () => reject(abortError()), { once: true })) : Promise.resolve(json()));
  const api = await load();
  const controller = new AbortController();
  const rejected = assert.rejects(api.fetchWithTimeout('/api/wiki?same', 10_000, controller.signal), { name: 'AbortError' });
  await clock.advance(200);
  controller.abort();
  await rejected;
  const next = api.fetchWithTimeout('/api/wiki?same', 1_000);
  await clock.advance(6_499);
  assert.equal(clock.calls.length, 1);
  await clock.advance(1);
  await next;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6_700]);
  assert.equal(clock.timers.size, 0);
});

test('timeout starts only at transport start, not while queued', async t => {
  const clock = setup(t, (_url, options, n) => n === 1 ? Promise.resolve(json()) : new Promise((_ok, reject) => options.signal.addEventListener('abort', () => reject(abortError()), { once: true })));
  const api = await load();
  await api.fetchWithTimeout('/api/wiki?first', 1_000);
  const rejected = assert.rejects(api.fetchWithTimeout('/api/wiki?timeout', 1_000), { name: 'AbortError' });
  await clock.advance(6_499);
  assert.equal(clock.calls.length, 1);
  await clock.advance(1);
  assert.equal(clock.calls.length, 2);
  await clock.advance(999);
  assert.equal(clock.calls[1].signal.aborted, false);
  await clock.advance(1);
  await rejected;
  assert.equal(clock.calls[1].signal.aborted, true);
  assert.equal(clock.timers.size, 0);
});

test('fresh cache bypasses a busy lane; media downloads do not enter the Wiki scheduler; expired entries re-fetch', async t => {
  const pending = deferred();
  const clock = setup(t, (url) => url === '/api/wiki?busy' ? pending.promise : Promise.resolve(json()));
  const api = await load();
  await api.fetchWithTimeout('/api/wiki?cached', 1_000);
  const busy = api.fetchWithTimeout('/api/wiki?busy', 100_000);
  await clock.advance(6_500);
  await api.fetchWithTimeout('/api/wiki?cached', 1_000);
  await api.fetchWithTimeout('/api/file-download?url=cdn', 1_000);
  assert.deepEqual(clock.calls.map(call => call.url), ['/api/wiki?cached', '/api/wiki?busy', '/api/file-download?url=cdn']);
  pending.resolve(json());
  await busy;
  await clock.advance(60_000);
  await api.fetchWithTimeout('/api/wiki?cached', 1_000);
  assert.equal(clock.calls.length, 4);
});

for (const scenario of [
  { name: '429 Retry-After', response: () => json({}, 429, { 'retry-after': '120' }), status: 429, cooldown: 120_000 },
  { name: 'raw 403 with a short Retry-After', response: () => json({}, 403, { 'retry-after': '7' }), status: 403, cooldown: 300_000 },
  { name: 'proxy-wrapped 403', response: () => json({ upstreamStatus: 403 }, 502), status: 403, cooldown: 300_000 },
  { name: 'raw EdgeOne 567', response: () => json({}, 567), status: 567, cooldown: 300_000 },
  { name: 'proxy-wrapped 567', response: () => json({ upstreamStatus: 567, error: 'blocked' }, 502), status: 567, cooldown: 300_000 },
  { name: 'proxy-wrapped HTML 200', response: () => json({ upstreamStatus: 200, error: 'blocked' }, 502), status: 567, cooldown: 300_000 },
  { name: 'HTML interstitial', response: () => new Response('<!doctype html>', { headers: { 'content-type': 'text/html' } }), status: 567, cooldown: 300_000 },
  { name: 'MediaWiki ratelimited payload', response: () => json({ error: { code: 'ratelimited' } }), status: 429, cooldown: 60_000 },
  { name: 'explicit 429 cooldown', response: () => json({ errorCode: 'wiki_upstream_cooldown', upstreamStatus: 429 }, 429, { 'retry-after': '9' }), status: 429, cooldown: 9000 },
  { name: 'explicit 567 cooldown', response: () => json({ errorCode: 'wiki_upstream_cooldown', upstreamStatus: 567 }, 503, { 'retry-after': '9' }), status: 567, cooldown: 9000 },
  { name: 'explicit 503 cooldown without upstream status', response: () => json({ errorCode: 'wiki_upstream_cooldown' }, 503, { 'retry-after': '9' }), status: 503, cooldown: 9000 },
]) test(`${scenario.name} rejects queued/fallback requests and backs off without sleeping`, async t => {
  const clock = setup(t, (_url, _options, n) => Promise.resolve(n === 2 ? scenario.response() : json()));
  const api = await load();
  await api.fetchWithTimeout('/api/wiki?cached', 1_000);
  const blocked = assert.rejects(api.fetchVoicePageParsetree('Test/语音台词'), { name: 'WikiBackoffError', status: scenario.status });
  const queued = assert.rejects(api.fetchWithTimeout('/api/wiki?queued', 1_000), { name: 'WikiBackoffError' });
  await clock.advance(6_500);
  await Promise.all([blocked, queued]);
  await api.fetchWithTimeout('/api/wiki?cached', 1_000);
  await assert.rejects(api.fetchWithTimeout('/api/wiki?fallback', 1_000), { name: 'WikiBackoffError' });
  assert.equal(clock.calls.length, 2);
  assert.equal(clock.timers.size, 0);
  await clock.advance(scenario.cooldown - 1);
  await assert.rejects(api.fetchWithTimeout('/api/wiki?fallback', 1_000), { name: 'WikiBackoffError' });
  await clock.advance(1);
  await api.fetchWithTimeout('/api/wiki?fallback', 1_000);
  assert.equal(clock.calls.length, 3);
});

test('an explicit navigation cooldown rejects queued searches and honours an HTTP-date Retry-After', async t => {
  const active = deferred();
  const clock = setup(t, (url, _options, n) => n === 1 ? active.promise : Promise.resolve(n === 2 ? json({
    errorCode: 'wiki_upstream_cooldown', upstreamStatus: 403,
  }, 503, { 'retry-after': new Date(2_000).toUTCString() }) : json({ url })));
  const api = await load();
  const first = api.fetchWithTimeout('/api/wiki?active', 10_000);
  const blocked = { name: 'WikiBackoffError', status: 403, retryAt: 2_000, message: /限制本站访问/ };
  const queued = assert.rejects(api.fetchWithTimeout('/api/wiki?queued', 10_000), blocked);
  await assert.rejects(api.fetchNavWiki('/api/wiki?directory', {}, true), blocked);
  await queued;
  active.resolve(json());
  await first;
  await clock.advance(1_999);
  await assert.rejects(api.fetchNavWiki('/api/wiki?directory', {}, true), blocked);
  assert.equal(clock.calls.length, 2);
  assert.equal(clock.timers.size, 0);
  await clock.advance(1);
  await api.fetchNavWiki('/api/wiki?directory', {}, true);
  assert.equal(clock.calls.length, 3);
});

const busyResponse = (seconds = '2') => json({ errorCode: 'wiki_upstream_busy' }, 503, { 'retry-after': seconds });

test('a busy recovery probe stops voice fallback without imposing cooldown on other work', async t => {
  const clock = setup(t, async (_url, _options, n) => n === 1 ? busyResponse() : json());
  const api = await load();
  await assert.rejects(api.fetchVoicePageParsetree('Test/语音台词'), {
    name: 'WikiBusyError', status: 503, retryAt: 2_000, message: /正在处理其他 Wiki 请求/,
  });
  await api.fetchNavWiki('/api/wiki?directory', {});
  const search = api.fetchWithTimeout('/api/wiki?search', 1_000);
  await clock.advance(6_500);
  await search;
  const title = new URL(clock.calls[0].url, 'https://example.test').searchParams.get('page');
  assert.equal(title, 'Test/语音台词');
  assert.deepEqual(clock.calls.slice(1).map(call => call.url), ['/api/wiki?directory', '/api/wiki?search']);
});

test('a directory retries a short busy response once without holding the search lane', async t => {
  const clock = setup(t, async url => url.endsWith('directory') ? busyResponse() : json());
  const api = await load();
  const directory = assert.rejects(api.fetchNavWiki('/api/wiki?directory', {}, true), { name: 'WikiBusyError' });
  await api.fetchWithTimeout('/api/wiki?search', 1_000);
  await clock.advance(1_999);
  assert.deepEqual(clock.calls.map(call => call.at), [0, 0]);
  await clock.advance(1);
  await directory;
  assert.deepEqual(clock.calls.map(call => call.at), [0, 0, 2_000]);
  assert.equal(clock.timers.size, 0);
});

test('directory busy retry is cancellable and ignores delays over two seconds', async t => {
  const clock = setup(t, async (_url, _options, n) => busyResponse(n === 1 ? '3' : '2'));
  const api = await load();
  await assert.rejects(api.fetchNavWiki('/api/wiki?directory', {}, true), { name: 'WikiBusyError' });
  const controller = new AbortController();
  const directory = assert.rejects(api.fetchNavWiki('/api/wiki?directory', { signal: controller.signal }, true), { name: 'AbortError' });
  await flush();
  assert.equal(clock.timers.size, 1);
  controller.abort();
  await directory;
  await clock.advance(5_000);
  assert.equal(clock.calls.length, 2);
  assert.equal(clock.timers.size, 0);
});

for (const [reason, response] of [
  ['shared cooldown', () => json({ errorCode: 'wiki_upstream_cooldown', upstreamStatus: 567 }, 503, { 'retry-after': '2' })],
  ['busy recovery probe', busyResponse],
]) test(`navigation media pauses visible batches until a ${reason} expires`, async t => {
  const clock = setup(t, async (_url, _options, n) => n === 1 ? response() : json({ query: { pages: {} } }));
  const { createNavMediaLoader } = await load(4);
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  const setItem = t.mock.fn();
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: { getItem: () => null, setItem } });
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'localStorage', original);
    else delete globalThis.localStorage;
  });
  const publish = t.mock.fn();
  const loader = createNavMediaLoader(new AbortController().signal, publish);
  const assets = Array.from({ length: 81 }, (_, i) => ({ kind: 'weapons', title: `w${i}`, files: [`w${i}.png`] }));
  loader.request(assets);
  await flush();
  loader.request(assets);
  await clock.advance(1_999);
  assert.equal(clock.calls.length, 1);
  assert.equal(publish.mock.callCount(), 0);
  assert.equal(setItem.mock.callCount(), 0);
  assert.equal(clock.timers.size, 1);
  loader.release(assets);
  loader.request(assets.slice(-1));
  await clock.advance(1);
  await flush();
  assert.equal(clock.calls.length, 2);
  assert.equal(new URL(clock.calls[1].url, 'https://example.test').searchParams.get('titles'), '文件:w80.png');
});

test('stale Wiki data is usable without populating the search response cache', async t => {
  const clock = setup(t, async (_url, _options, n) => n === 1
    ? json({ from: 'stale' }, 200, { 'x-wiki-cache': 'stale', 'cache-control': 'no-store' }) : json({ from: 'fresh' }));
  const api = await load();
  const url = '/api/wiki?catalog';
  assert.deepEqual(await (await api.fetchWithTimeout(url, 1_000)).json(), { from: 'stale' });
  const next = api.fetchWithTimeout(url, 1_000);
  await clock.advance(6_500);
  assert.deepEqual(await (await next).json(), { from: 'fresh' });
  assert.equal(clock.calls.length, 2);
});

test('voice title fallback carries cancellation into queued page-id lookup', async t => {
  const clock = setup(t, async () => json({ error: { code: 'missingtitle' } }));
  const api = await load();
  const controller = new AbortController();
  const rejected = assert.rejects(api.fetchVoicePageParsetree('Missing/语音台词', controller.signal), { name: 'AbortError' });
  await flush();
  assert.equal(clock.calls.length, 1);
  controller.abort();
  await rejected;
  await clock.advance(20_000);
  assert.equal(clock.calls.length, 1);
  assert.equal(clock.timers.size, 0);
});

test('failed voice catalog lookup is never cached as a successful empty voice page', async t => {
  const clock = setup(t, (_url, _options, n) => Promise.resolve(n === 1 ? json({ error: { code: 'missingtitle' } }) : json({}, 500)));
  const api = await load();
  const rejected = assert.rejects(api.fetchVoicePageParsetree('Broken/语音台词'), /Wiki/);
  await flush();
  await clock.advance(6_500);
  await rejected;
  assert.equal(clock.calls.length, 2);
});

test('voice category fallback is scoped to its caller, including in-flight abort', async t => {
  const clock = setup(t, (_url, options, n) => n === 1
    ? Promise.resolve(json({ error: { code: 'missingtitle' } }))
    : n === 2 ? Promise.resolve(json({ query: { pages: {} } }))
      : new Promise((_ok, reject) => options.signal.addEventListener('abort', () => reject(abortError()), { once: true })));
  const api = await load();
  const controller = new AbortController();
  const rejected = assert.rejects(api.fetchVoicePageParsetree('Catalog/语音台词', controller.signal), { name: 'AbortError' });
  await flush();
  await clock.advance(13_000);
  assert.equal(clock.calls.length, 3);
  assert.match(clock.calls[2].url, /categorymembers/);
  controller.abort();
  await rejected;
  assert.equal(clock.calls[2].signal.aborted, true);
  assert.equal(clock.timers.size, 0);
});

test('character catalog and suggestions accept lifecycle cancellation while queued', async t => {
  const clock = setup(t, async () => json({ query: { categorymembers: [], prefixsearch: [] } }));
  const api = await load();
  await api.fetchWithTimeout('/api/wiki?first', 1_000);
  const controller = new AbortController();
  const characters = assert.rejects(api.fetchAllCharacters(controller.signal), { name: 'AbortError' });
  const suggestions = assert.rejects(api.fetchPrefixSuggestions({ search: 'x', namespace: '0', limit: 8, nsNameMap: {}, signal: controller.signal }), { name: 'AbortError' });
  controller.abort();
  await Promise.all([characters, suggestions]);
  await clock.advance(20_000);
  assert.equal(clock.calls.length, 1);
  assert.equal(clock.timers.size, 0);
});

test('ordinary search returns text before combined metadata, then backfills article thumbnails', async t => {
  const items = [
    { title: '卡娜美', ns: 0, snippet: '卡娜美的语音' },
    { title: '条目_别名', ns: 0 },
    { title: 'File:Kanami.mp3', ns: 6 },
    { title: '文件:Kanami.png', ns: 6 },
  ];
  const audio = 'https://patchwiki.biligame.com/Kanami.mp3';
  const image = 'https://patchwiki.biligame.com/Kanami.png';
  const thumb = 'https://patchwiki.biligame.com/Kanami-120.png';
  const clock = setup(t, async (_url, _options, n) => {
    if (n === 1) return json({ query: { search: items, searchinfo: { totalhits: 31 } } });
    if (n === 2) return json({ query: {
      normalized: [{ from: 'File:Kanami.mp3', to: '文件:Kanami.mp3' }, { from: '条目_别名', to: '条目 别名' }],
      pages: {
        1: { title: '卡娜美', categories: [{ title: '分类:超弦体' }] },
        2: { title: '条目 别名', categories: [{ title: 'Category:资料' }] },
        3: { title: '文件:Kanami.mp3', imageinfo: [{ url: audio, mime: 'audio/mpeg', size: 123 }] },
        4: { title: '文件:Kanami.png', imageinfo: [{ url: image, thumburl: thumb, mime: 'image/png', size: 456 }] },
      },
    } });
    return json({ query: {
      normalized: [{ from: '条目_别名', to: '条目 别名' }],
      pages: { 2: { title: '条目 别名', revisions: [{ slots: { main: { '*': '[[文件:备用.png|图标]]' } } }] } },
    } });
  });
  const api = await load();
  const search = await api.searchWiki({ search: '卡娜美', namespace: '0|6', limit: 20, offset: 20, sort: 'relevance' });
  assert.equal(search.query.search[0].snippet, '卡娜美的语音');
  assert.equal(search.query.searchinfo.totalhits, 31);
  assert.equal(clock.calls.length, 1);

  const updates = [];
  const hydration = api.hydrateSearchResultMetadata(search.query.search, metadata => updates.push(metadata));
  await clock.advance(6_499);
  assert.equal(clock.calls.length, 1);
  assert.equal(updates.length, 0);

  await clock.advance(1);
  assert.equal(clock.calls.length, 2);
  assert.equal(updates.length, 1);
  const params = new URL(clock.calls[1].url, 'https://local.test').searchParams;
  assert.equal(params.get('prop'), 'categories|imageinfo');
  assert.equal(params.get('iiurlwidth'), '120');
  assert.deepEqual(params.get('titles').split('|'), items.map(item => item.title));
  const [metadata] = updates;
  assert.deepEqual(metadata.get('File:Kanami.mp3').file, { url: audio, mime: 'audio/mpeg', size: 123 });
  assert.equal(metadata.get('File:Kanami.mp3').image, undefined);
  assert.equal(metadata.get('文件:Kanami.png').image.full, api.proxyMediaUrl(image));
  assert.equal(metadata.get('文件:Kanami.png').image.thumb, api.proxyMediaUrl(thumb));
  assert.deepEqual(metadata.get('卡娜美').categories, ['超弦体']);
  assert.deepEqual(metadata.get('条目_别名').categories, ['资料']);

  await clock.advance(6_500);
  await hydration;
  const fallback = new URL(clock.calls[2].url, 'https://local.test').searchParams;
  assert.equal(fallback.get('prop'), 'revisions');
  assert.equal(fallback.get('titles'), '卡娜美|条目_别名');
  assert.deepEqual([...updates[1].keys()], ['条目_别名']);
  assert.match(decodeURIComponent(updates[1].get('条目_别名').image.full), /Special:Redirect\/file\//);
  assert.deepEqual(clock.calls.map(call => call.at), [0, 6_500, 13_000]);
});

test('ordinary metadata cancellation abandons queued thumbnail fallback after first publication', async t => {
  const clock = setup(t, async () => json({ query: { pages: { 1: { title: 'Article' } } } }));
  const api = await load();
  const controller = new AbortController();
  const publish = t.mock.fn();
  const hydration = api.hydrateSearchResultMetadata([{ title: 'Article', ns: 0 }], publish, controller.signal);
  const rejected = assert.rejects(hydration, { name: 'AbortError' });
  await flush();
  assert.equal(publish.mock.callCount(), 1);
  assert.equal(new URL(clock.calls[0].url, 'https://local.test').searchParams.get('prop'), 'categories');
  controller.abort();
  await rejected;
  await clock.advance(6_500);
  assert.equal(clock.calls.length, 1);
  assert.equal(publish.mock.callCount(), 1);
  assert.equal(clock.timers.size, 0);
});

test('ordinary metadata stops on rate limits without issuing a thumbnail fallback', async t => {
  const clock = setup(t, async () => json({}, 429));
  const api = await load();
  const publish = t.mock.fn();
  await assert.rejects(api.hydrateSearchResultMetadata([{ title: 'Article', ns: 0 }], publish), {
    name: 'WikiBackoffError', status: 429,
  });
  assert.equal(publish.mock.callCount(), 0);
  assert.equal(clock.calls.length, 1);
  assert.equal(clock.timers.size, 0);
});

test('ordinary search rejects a missing result payload and keeps rows when the next offset cannot advance', async t => {
  const clock = setup(t, async (_url, _options, n) => n === 1 ? json({}) : json({
    continue: { continue: '-||', sroffset: 0 },
    query: { search: [{ title: 'A', ns: 0 }, { title: 'A', ns: 0 }], searchinfo: { totalhits: 3 } },
  }));
  const api = await load();
  const params = { search: 'A', namespace: '0', offset: 0, limit: 2, sort: 'relevance' };
  await assert.rejects(api.searchWiki(params), /未返回有效的搜索结果/);
  const retry = api.searchWiki({ ...params, fresh: true });
  await clock.advance(6_500);
  const result = await retry;
  assert.deepEqual(result.query.search.map(row => row.title), ['A']);
  assert.equal(result.next, undefined);
  assert.match(result.pagingError, /分页未推进/);
});

test('an advancing search offset is usable after a short page', async t => {
  const clock = setup(t, async (url, _options, n) => {
    if (n === 1) return json({
      continue: { continue: '-||', sroffset: 1 },
      query: { search: [{ title: 'A', ns: 0 }], searchinfo: { totalhits: 2 } },
    });
    const params = new URL(url, 'https://local.test').searchParams;
    assert.equal(params.get('sroffset'), '1');
    assert.equal(params.get('continue'), '-||');
    return json({ query: { search: [{ title: 'B', ns: 0 }], searchinfo: { totalhits: 2 } } });
  });
  const api = await load();
  const params = { search: 'A', namespace: '0', offset: 0, limit: 20, sort: 'relevance' };
  const first = await api.searchWiki(params);
  assert.deepEqual(first.next, { offset: 1, token: '-||' });
  const next = api.searchWiki({ ...params, offset: first.next.offset, continueToken: first.next.token });
  await clock.advance(6_500);
  assert.deepEqual((await next).query.search.map(row => row.title), ['B']);
});

test('category pagination applies only the validated cursor and preserves first occurrences on no progress', async t => {
  const alpha = { title: '分类:甲', pageid: 1, ns: 14 };
  const beta = { title: '分类:乙', pageid: 2, ns: 14 };
  const clock = setup(t, async (url, _options, n) => {
    const params = new URL(url, 'https://local.test').searchParams;
    if (n === 2) {
      assert.equal(params.get('continue'), '-||');
      assert.equal(params.get('cmcontinue'), 'one');
    }
    return json({
      continue: { cmcontinue: ['one', 'two', 'three'][n - 1], continue: '-||' },
      query: { categorymembers: n === 1 ? [alpha] : [alpha, beta] },
    });
  });
  const api = await load();
  const pending = api.fetchCategoryMembers('Category:Test', 14, 'subcat');
  await flush();
  await clock.advance(13_000);
  const { items, error } = await pending;
  assert.deepEqual(items, [alpha, beta]);
  assert.match(error.message, /没有返回新结果/);
  assert.equal(clock.calls.length, 3);
});

test('category files retain early assets and confirmed missing rows when the combined cursor repeats', async t => {
  const cdn = 'https://patchwiki.biligame.com/a.png';
  const clock = setup(t, async (url, _options, n) => {
    const params = new URL(url, 'https://local.test').searchParams;
    if (n === 2) {
      assert.equal(params.get('gcmcontinue'), 'more');
      assert.equal(params.get('iicontinue'), 'image');
    }
    return json({
      continue: { gcmcontinue: 'more', iicontinue: 'image', continue: String(n) },
      query: { pages: n === 1 ? { 1: { title: 'File:A.png', ns: 6, imageinfo: [{ url: cdn }] } }
        : { '-1': { title: '文件:已移除.png', ns: 6, missing: '' } } },
    });
  });
  const api = await load();
  const pending = api.fetchCategoryFiles('Category:Test', false);
  await flush();
  await clock.advance(6_500);
  const result = await pending;
  assert.deepEqual(result.items.map(file => [file.name, file.url]), [['A.png', cdn]]);
  assert.deepEqual(result.missing, ['已移除.png']);
  assert.match(result.error.message, /重复返回分页标记/);
  assert.equal(clock.calls.length, 2);
});

test('voice catalog rejects stale avatar listings instead of replacing the bundled catalog', async t => {
  const clock = setup(t, async () => json({
    query: { categorymembers: [{ title: '旧角色', pageid: 1, ns: 0 }] },
  }, 200, { 'x-wiki-cache': 'stale', 'cache-control': 'no-store' }));
  const api = await load();
  await assert.rejects(api.fetchAllCharacters(), /分类成员未更新/);
  assert.equal(clock.calls.length, 1);
});

test('ZIP export skips compression for a cancelled job and never saves if cancelled during compression', async t => {
  const { saveZip } = await load(2);
  const blobUrl = t.mock.method(URL, 'createObjectURL', () => 'blob:test');
  const controller = new AbortController();
  const compression = deferred();
  const zip = { generateAsync: t.mock.fn(() => compression.promise) };

  await assert.rejects(saveZip(zip, 'test.zip', AbortSignal.abort()), { message: '已取消下载' });
  assert.equal(zip.generateAsync.mock.callCount(), 0);

  const result = saveZip(zip, 'test.zip', controller.signal);
  assert.equal(zip.generateAsync.mock.callCount(), 1);
  controller.abort();
  compression.resolve(new Blob());
  await assert.rejects(result, { message: '已取消下载' });
  assert.equal(blobUrl.mock.callCount(), 0);
});

test('ZIP output keeps alias entry names and reports both missing and failed files', async t => {
  const { downloadFilesZip } = await load(2);
  const url = 'https://patchwiki.biligame.com/clip.mp3';
  t.mock.method(globalThis, 'fetch', async target => target.includes('gone.mp3') ? new Response(null, { status: 404 }) : new Response('mp3'));
  let saved;
  t.mock.method(URL, 'createObjectURL', blob => { saved = blob; return 'blob:test'; });
  globalThis.document = { body: { append() {} }, createElement: () => ({ click() {}, remove() {} }) };
  t.after(() => { delete globalThis.document; });
  const progress = [];
  const result = await downloadFilesZip([
    { name: '请求名一.mp3', url }, { name: '请求名二.mp3', url }, { name: 'gone.mp3', url: url.replace('clip', 'gone') },
  ], {
    missing: [{ name: '从未找到.mp3', error: '未找到文件' }],
    fileName: 'test.zip', concurrency: 2, signal: new AbortController().signal,
    onProgress: update => progress.push(update), onPacking: () => {},
  });
  assert.deepEqual(result, { downloaded: 2, failed: 2 });
  assert.equal(progress.at(-1).finished, 3);
  assert.equal(progress.at(-1).failed, 1);
  const archive = await JSZip.loadAsync(await saved.arrayBuffer());
  assert.equal(await archive.file('请求名一.mp3').async('string'), 'mp3');
  assert.equal(await archive.file('请求名二.mp3').async('string'), 'mp3');
  const report = await archive.file('_download_failed.txt').async('string');
  assert.match(report, /从未找到\.mp3.*未找到文件/);
  assert.match(report, /gone\.mp3/);
});

test('voice index stops on WAF, preserves last good data, and leaves later titles pending', async t => {
  const clock = setup(t, async () => json({ upstreamStatus: 567 }, 502));
  const builder = await load(1);
  const previous = [{ title: 'old', lines: [] }];
  const updates = [];
  const result = await builder.buildVoiceSearchIndexMap([
    { title: 'A' }, { title: 'B' }, { title: 'C' },
  ], { baseIndex: new Map([['A', previous]]), revalidateAll: true, concurrency: 8, onProgress: progress => updates.push(progress) });
  assert.equal(clock.calls.length, 1);
  assert.deepEqual(result.index.get('A'), previous);
  assert.deepEqual(result.failures.map(item => item.title), ['A']);
  assert.equal(result.index.has('B'), false);
  assert.equal(updates.length, 1);
  assert.equal(updates[0].done, 1);
  assert.equal(updates[0].total, 3);
});

test('a cold voice index stops after consecutive ordinary upstream failures, keeping verified rows', async t => {
  const clock = setup(t, async (_url, _options, n) => n === 1
    ? json({ error: { code: 'missingtitle' } })
    : n === 2 ? json({ query: { pages: { '-1': { title: 'A/语音台词', missing: '' } } } })
      : n === 3 ? json({}, 502) : Promise.reject(new TypeError('offline')));
  const builder = await load(1);
  const updates = [];
  const pending = builder.buildVoiceSearchIndexMap(['A', 'B', 'C', 'D'].map(title => ({ title })), {
    onProgress: value => updates.push(value),
  });
  await flush();
  await clock.advance(19_500);
  const result = await pending;
  assert.deepEqual([...result.index], [['A', []]]);
  assert.deepEqual(result.failures.map(row => row.title), ['B', 'C']);
  assert.match(result.stopped, /连续请求失败/);
  assert.deepEqual(updates.map(update => [update.done, update.total]), [[3, 4]]);
  assert.equal(clock.calls.length, 4);
});

test('voice index transport timeouts are reported as failures, not as caller cancellation', async t => {
  const clock = setup(t, (_url, { signal }) => new Promise((_resolve, reject) => {
    signal.addEventListener('abort', () => reject(signal.reason), { once: true });
  }));
  const builder = await load(1);
  const pending = builder.buildVoiceSearchIndexMap(['A', 'B', 'C'].map(title => ({ title })), {
    signal: new AbortController().signal,
  });
  await flush();
  await clock.advance(36_500);
  const result = await pending;
  assert.deepEqual(result.failures.map(row => [row.title, row.error]), [['A', '查询语音超时'], ['B', '查询语音超时']]);
  assert.match(result.stopped, /连续请求失败/);
  assert.deepEqual(clock.calls.map(call => call.at), [0, 21_500]);
});

test('voice fallback propagates stale parse-by-id and cannot construct absence from a stale title reply', async t => {
  const stale = { 'x-wiki-cache': 'stale', 'cache-control': 'no-store' };
  const clock = setup(t, async (_url, _options, n) => {
    if (n === 1) return json({ error: { code: 'missingtitle' } });
    if (n === 2) return json({ query: { pages: { 10: { title: 'Test', pageid: 10 } } } });
    if (n === 3) return json({ parse: { parsetree: { '*': '<cached/>' } } }, 200, stale);
    return json({ error: { code: 'missingtitle' } }, 200, stale);
  });
  const api = await load();
  const pending = api.fetchVoicePageParsetree('Test/语音台词');
  await flush();
  await clock.advance(13_000);
  assert.deepEqual(await pending, { tree: '<cached/>', stale: true });
  const missing = assert.rejects(api.fetchVoicePageParsetree('ActuallyStale/语音台词'), /无法确认语音页是否存在/);
  await clock.advance(6_500);
  await missing;
  assert.equal(clock.calls.length, 4);
});

test('unparseable voice data is a failure, not a successful empty index', async t => {
  setup(t, async () => json({ parse: { parsetree: { '*': '<invalid-voice-data />' } } }));
  const builder = await load(1);
  const result = await builder.buildVoiceSearchIndexMap([{ title: 'Broken' }]);
  assert.equal(result.index.has('Broken'), false);
  assert.deepEqual(result.failures.map(item => item.title), ['Broken']);
});

test('voice index publishes cached chapters before the first slow upstream page', async t => {
  const pending = deferred();
  const clock = setup(t, async url => url.startsWith('/api/voice/cached?')
    ? json({ schemaVersion: 1, pages: [['B', '<cached/>']] }) : pending.promise);
  const saved = Object.getOwnPropertyDescriptor(globalThis, 'DOMParser');
  const element = (tagName, textContent, childNodes = [], attributes = {}) => ({
    tagName, textContent, childNodes, nodeType: 1, getAttribute: key => attributes[key], hasAttribute: key => key in attributes,
  });
  const part = (name, value) => element('part', '', [name, element('value', value)]);
  const sections = {
    querySelector: () => null,
    childNodes: [element('template', '', [element('title', '语音台词'), part(element('name', 'ja'), '1'),
      part(element('name', '', [], { index: '1' }), '登场'), part(element('name', '', [], { index: '5' }), '日本語のみ')])],
  };
  Object.defineProperty(globalThis, 'DOMParser', { configurable: true, value: class {
    parseFromString() { return { documentElement: sections }; }
  } });
  t.after(() => {
    if (saved) Object.defineProperty(globalThis, 'DOMParser', saved);
    else delete globalThis.DOMParser;
  });

  const builder = await load(1);
  const updates = [];
  const work = builder.buildVoiceSearchIndexMap([{ title: 'A' }, { title: 'B' }], {
    readEdgeCache: true, onProgress: update => updates.push(update),
  });
  await flush();
  assert.equal(updates[0].done, 1);
  assert.deepEqual([...updates[0].index.keys()], ['B']);
  assert.equal(updates[0].index.get('B')[0].lines[0].jpText, '日本語のみ');
  assert.equal(clock.calls.length, 2);
  assert.equal(new URL(clock.calls[1].url, 'https://local.test').searchParams.get('page'), 'A/语音台词');
  pending.resolve(json({ parse: { parsetree: { '*': '<fresh/>' } } }));
  assert.equal((await work).index.size, 2);
});

test('voice index fills only old-cache gaps, serializes even requested concurrency, and batches publications', async t => {
  const clock = setup(t, async url => {
    const params = new URL(url, 'https://local.test').searchParams;
    return params.get('action') === 'parse'
      ? json({ error: { code: 'missingtitle' } })
      : json({ query: { pages: { '-1': { title: params.get('titles').split('|')[0], missing: '' } } } });
  });
  const builder = await load(1);
  const updates = [];
  const promise = builder.buildVoiceSearchIndexMap(['Old', 'A', 'B', 'C', 'D', 'E'].map(title => ({ title })), {
    baseIndex: new Map([['Old', []]]), concurrency: 4, onProgress: progress => updates.push(progress),
  });
  await flush();
  assert.equal(clock.calls.length, 1);
  // Five missing titles each need parse + verified missing title lookup.
  for (let i = 0; i < 9; i++) await clock.advance(6_500);
  const result = await promise;
  assert.equal(clock.calls.length, 10);
  assert.ok(clock.calls.every(call => !decodeURIComponent(call.url).includes('Old')));
  assert.equal(result.index.size, 6);
  assert.deepEqual(result.failures, []);
  assert.deepEqual(updates.map(progress => progress.done), [4, 5]);
  assert.deepEqual(clock.calls.map(call => call.at), Array.from({ length: 10 }, (_, i) => i * 6_500));
});

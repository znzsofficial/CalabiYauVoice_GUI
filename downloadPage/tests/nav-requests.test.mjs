import test from 'node:test';
import assert from 'node:assert/strict';
import { setImmediate } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const bundle = await build({
  stdin: {
    contents: ['sidebar', 'media', 'wallpaper'].map(name => `export * from './${name}';`).join('\n'),
    resolveDir: fileURLToPath(new URL('../src/nav/', import.meta.url)),
  },
  bundle: true, write: false, format: 'esm', platform: 'browser',
});
const { fetchNavSections, readCachedNavSections, createNavMediaLoader, getRandomWallpaper, isWallpaperEnabled, readCurrentWallpaper } =
  await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);

const SIDEBAR_KEY = 'downloadPage.nav.sidebar';
const MEDIA_KEY = 'calabiyau.nav.media.v1';
const CURRENT_WALLPAPER_KEY = 'calabiyau.nav.wallpaper.current';

function mockStorage(t, name) {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, name);
  const values = new Map();
  Object.defineProperty(globalThis, name, {
    configurable: true,
    value: { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) }
  });
  t.after(() => {
    if (descriptor) Object.defineProperty(globalThis, name, descriptor);
    else delete globalThis[name];
  });
  return values;
}

function getTitles(url) {
  return new URL(url, 'https://example.test').searchParams.get('titles').split('|');
}

const json = (data, status = 200) => new Response(JSON.stringify(data), { status });
const sidebar = title => json({ query: { allmessages: [{ '*': `* 首页\n** ${title}` }] } });

test('stale sidebar remains readable after explicit refresh fails or is cancelled', async t => {
  const storage = mockStorage(t, 'localStorage');
  mockStorage(t, 'sessionStorage');
  let now = 0;
  t.mock.method(Date, 'now', () => now);
  const controller = new AbortController();
  let response = () => sidebar('旧目录');
  const fetch = t.mock.method(globalThis, 'fetch', async () => response());

  const sections = await fetchNavSections();
  assert.deepEqual(readCachedNavSections(), { sections, stale: false });
  now += 60 * 60 * 1000;
  assert.deepEqual(readCachedNavSections(), { sections, stale: true });
  const lastGood = storage.get(SIDEBAR_KEY);
  assert.equal(fetch.mock.callCount(), 1);

  response = () => json({ error: { info: '上游错误' } });
  await assert.rejects(fetchNavSections(controller.signal, true), /上游错误/);
  assert.equal(fetch.mock.calls[1].arguments[1].cache, 'no-store');
  assert.equal(storage.get(SIDEBAR_KEY), lastGood);

  response = () => {
    controller.abort();
    return sidebar('迟到的目录');
  };
  await assert.rejects(fetchNavSections(controller.signal), { name: 'AbortError' });
  assert.equal(storage.get(SIDEBAR_KEY), lastGood);
});

test('directory falls back to the legacy session entry when the persistent entry is invalid', t => {
  const local = mockStorage(t, 'localStorage');
  const session = mockStorage(t, 'sessionStorage');
  local.set(SIDEBAR_KEY, '{"sections":[{"items":[null]}]}');
  const sections = [{ title: '首页', items: [{ title: '首页', url: null, children: [] }] }];
  session.set(SIDEBAR_KEY, JSON.stringify({ time: Date.now(), sections }));
  assert.deepEqual(readCachedNavSections(), { sections, stale: false });
});

test('media batches only requested names and reuses cached assets and overlapping requests', async t => {
  const storage = mockStorage(t, 'localStorage');
  const cachedAvatar = 'https://example.test/avatar.png';
  storage.set('calabiyau.nav.avatars.map', JSON.stringify({ time: Date.now(), map: { 星绘: cachedAvatar } }));
  const calls = [];
  let releaseFirst;
  const firstRequest = new Promise(resolve => { releaseFirst = resolve; });
  t.mock.method(globalThis, 'fetch', async url => {
    const titles = getTitles(url);
    calls.push(titles);
    if (calls.length === 1) await firstRequest;
    return json({ query: { pages: Object.fromEntries(titles.map((title, i) => [i, { title, missing: '' }])) } });
  });

  const published = [];
  const loader = createNavMediaLoader(new AbortController().signal, (...args) => published.push(args));
  assert.deepEqual(published, [['avatars', '星绘', cachedAvatar]]);
  await setImmediate();
  assert.equal(calls.length, 0);

  const assets = Array.from({ length: 21 }, (_, i) => ({ kind: 'weapons', title: `w${i}`, files: [`w${i}.png`, `w${i}.jpg`] }));
  loader.request([...assets, { kind: 'avatars', title: '星绘', files: ['星绘头像.png'] }]);
  await setImmediate();
  assert.deepEqual(calls.map(batch => batch.length), [40]);
  loader.request(assets);
  releaseFirst();
  await setImmediate();
  assert.deepEqual(calls.map(batch => batch.length), [40, 2]);
  assert.equal(new Set(calls.flat()).size, 42);
  loader.request(assets);
  await setImmediate();
  assert.equal(calls.length, 2);
});

test('failed or incomplete media lookup leaves stale assets intact and eligible for a later lookup', async t => {
  const storage = mockStorage(t, 'localStorage');
  let now = Date.now();
  t.mock.method(Date, 'now', () => now);
  const oldUrl = 'https://example.test/old.png';
  const newUrl = 'https://example.test/new.png';
  storage.set(MEDIA_KEY, JSON.stringify({ avatars: {}, weapons: {}, maps: { '88区': { time: 0, url: oldUrl } } }));
  const lastGood = storage.get(MEDIA_KEY);
  const controller = new AbortController();
  let response = () => json({}, 429);
  t.mock.method(globalThis, 'fetch', async (_url, { signal }) => {
    assert.equal(signal, controller.signal);
    return response();
  });

  const published = [];
  const loader = createNavMediaLoader(controller.signal, (...args) => published.push(args));
  const asset = { kind: 'maps', title: '88区', files: ['地图-88区.png', '地图-88区.jpg'] };
  loader.request([asset]);
  await setImmediate();
  assert.equal(storage.get(MEDIA_KEY), lastGood);

  now += 60_000;
  response = () => json({ query: { pages: { '-1': { title: '文件:地图-88区.png', missing: '' } } } });
  loader.request([asset]);
  await setImmediate();
  assert.equal(storage.get(MEDIA_KEY), lastGood);

  response = () => json({ query: { pages: { 1: { title: 'File:地图-88区.jpg', imageinfo: [{ url: newUrl }] } } } });
  loader.request([asset]);
  await setImmediate();
  assert.deepEqual(published, [['maps', '88区', oldUrl], ['maps', '88区', newUrl]]);
  assert.equal(JSON.parse(storage.get(MEDIA_KEY)).maps['88区'].url, newUrl);
});

test('cancellation discards a late media batch and skips the remaining queued names', async t => {
  const storage = mockStorage(t, 'localStorage');
  const controller = new AbortController();
  const fetch = t.mock.method(globalThis, 'fetch', async () => {
    controller.abort();
    return json({ query: { pages: { 1: { title: '文件:w0.png', imageinfo: [{ url: 'https://example.test/late.png' }] } } } });
  });
  const published = [];
  const loader = createNavMediaLoader(controller.signal, (...args) => published.push(args));
  const assets = Array.from({ length: 41 }, (_, i) => ({ kind: 'weapons', title: `w${i}`, files: [`w${i}.png`] }));
  loader.request(assets);
  await setImmediate();
  assert.equal(fetch.mock.callCount(), 1);
  assert.equal(storage.has(MEDIA_KEY), false);
  assert.deepEqual(published, []);
});

test('disabled wallpaper preference and cached selection are readable without metadata requests', async t => {
  const local = mockStorage(t, 'localStorage');
  const session = mockStorage(t, 'sessionStorage');
  let now = Date.now();
  t.mock.method(Date, 'now', () => now);
  local.set('calabiyau.nav.wallpaper.enabled', 'false');
  const current = { fileName: '壁纸-旧.png', title: '旧', url: 'https://example.test/old.png' };
  session.set(CURRENT_WALLPAPER_KEY, JSON.stringify(current));
  let response = () => json({}, 429);
  const fetch = t.mock.method(globalThis, 'fetch', async url => response(url));

  assert.equal(isWallpaperEnabled(), false);
  assert.deepEqual(readCurrentWallpaper(), current);
  assert.equal(fetch.mock.callCount(), 0);

  const { signal } = new AbortController();
  assert.deepEqual(await getRandomWallpaper(false, current, signal), current);
  assert.equal(fetch.mock.callCount(), 0);
  await assert.rejects(getRandomWallpaper(true, current, signal), { name: 'WikiBackoffError', status: 429 });
  assert.equal(fetch.mock.callCount(), 1);
  assert.deepEqual(readCurrentWallpaper(), current);

  now += 60_000;
  response = url => url.includes('action=parse')
    ? json({ parse: { wikitext: { '*': '[[文件:壁纸-旧.png]]\n[[文件:壁纸-新.png]]' } } })
    : json({ query: { pages: { 1: { imageinfo: [{ url: 'https://example.test/new.png' }] } } } });
  const next = await getRandomWallpaper(true, current, signal);
  assert.equal(next.fileName, '壁纸-新.png');
  assert.deepEqual(readCurrentWallpaper(), next);
  assert.equal(isWallpaperEnabled(), false);
});

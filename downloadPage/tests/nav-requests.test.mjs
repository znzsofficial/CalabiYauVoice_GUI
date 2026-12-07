import test from 'node:test';
import assert from 'node:assert/strict';
import { setImmediate } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const bundle = await build({
  stdin: {
    contents: ['sidebar', 'media', 'wallpaper', 'avatars', 'gameAssets', 'toolboxes'].map(name => `export * from './${name}';`).join('\n'),
    resolveDir: fileURLToPath(new URL('../src/nav/', import.meta.url)),
  },
  bundle: true, write: false, format: 'esm', platform: 'browser',
});
const { fetchNavSections, readCachedNavSections, createNavMediaLoader, getRandomWallpaper, isWallpaperEnabled, readCurrentWallpaper,
  getAvatarAsset, getGameAsset, getFilterToolsModal, isFilterToolsGroup, parseSidebar, saveCurrentWallpaper, discardWallpaper } =
  await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);

const SIDEBAR_KEY = 'downloadPage.nav.sidebar';
const MEDIA_KEY = 'calabiyau.nav.media.v1';
const CURRENT_WALLPAPER_KEY = 'calabiyau.nav.wallpaper.current';

function mockStorage(t, name) {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, name);
  const values = new Map();
  Object.defineProperty(globalThis, name, {
    configurable: true,
    value: { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), removeItem: key => values.delete(key) }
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

const json = (data, status = 200, headers) => new Response(JSON.stringify(data), { status, headers });
const sidebar = title => json({ query: { allmessages: [{ '*': `* 首页\n** ${title}` }] } });
const busy = () => mediaBackoff('wiki_upstream_busy');
const flushMedia = async () => { for (let i = 0; i < 6; i++) await setImmediate(); };

test('published image names include the operations portraits, the new sniper and the Rift', () => {
  assert.deepEqual(['宣传车', '官博娘', '卡璐酱'].map(title => getAvatarAsset({ title }).files[0]),
    ['宣传车头像像素.png', '官博娘头像.jpg', '卡璐酱头像.jpg']);
  assert.equal(getGameAsset('weapons', '伏闪').files[0], '伏闪-weapon.png');
  assert.equal(getGameAsset('maps', '维里昂裂隙').files[0], '地图-维里昂裂隙.png');
  assert.equal(getGameAsset('maps', '新地图').files[0], '地图-新地图.png');
});

test('the catalog dialog follows the current sidebar order and destinations', () => {
  const [home] = parseSidebar('* 首页\n** 图鉴工具\n*** 战斗模式/弦溯战线/掉落图鉴(基点)|弦溯战线掉落图鉴\n*** 另一路径|新图鉴');
  assert.ok(isFilterToolsGroup(home.items[0].title));
  assert.ok(isFilterToolsGroup('常用筛选表'));
  const links = home.items[0].children;
  const modal = getFilterToolsModal(links);
  assert.deepEqual(modal.items.map(({ title, url }) => [title, url]), links.map(({ title, url }) => [title, url]));
  assert.equal(modal.items[0].tag, '弦溯战线');
});

test('a cached missing avatar is queried again when its file candidates change', async t => {
  const local = mockStorage(t, 'localStorage');
  local.set(MEDIA_KEY, JSON.stringify({ avatars: { 宣传车: { time: Date.now() } }, weapons: {}, maps: {} }));
  const fetch = t.mock.method(globalThis, 'fetch', async url => json({ query: {
    pages: Object.fromEntries(getTitles(url).map((title, i) => [i, { title, missing: '' }]))
  } }));
  const loader = createNavMediaLoader(new AbortController().signal, () => {});
  const group = [getAvatarAsset({ title: '宣传车' })];
  loader.request(group);
  await flushMedia();
  assert.ok(getTitles(fetch.mock.calls[0].arguments[0]).includes('文件:宣传车头像像素.png'));
  loader.request(group);
  await flushMedia();
  assert.equal(fetch.mock.callCount(), 1);
  loader.request([{ ...group[0], files: ['new.png'] }]);
  await flushMedia();
  assert.equal(fetch.mock.callCount(), 2);
});

function mediaBackoff(errorCode) {
  return json({ errorCode }, 503, { 'content-type': 'application/json', 'retry-after': '2' });
}

function mockMediaClock(t) {
  let now = Date.now();
  let sequence = 0;
  const timers = new Map();
  t.mock.method(Date, 'now', () => now);
  t.mock.method(globalThis, 'setTimeout', (callback, delay) => {
    const id = ++sequence;
    timers.set(id, { callback, at: now + delay });
    return id;
  });
  t.mock.method(globalThis, 'clearTimeout', id => timers.delete(id));
  return {
    timers,
    async advance(ms) {
      now += ms;
      for (const [id, { callback, at }] of [...timers]) {
        if (at > now) continue;
        timers.delete(id);
        callback();
      }
      await flushMedia();
    }
  };
}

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
  const oldUrl = 'https://example.test/old.png';
  const newUrl = 'https://example.test/new.png';
  storage.set(MEDIA_KEY, JSON.stringify({ avatars: {}, weapons: {}, maps: { '88区': { time: 0, url: oldUrl } } }));
  const lastGood = storage.get(MEDIA_KEY);
  const controller = new AbortController();
  let response = () => json({}, 500);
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

test('media waits for imageinfo continuation before saving the preferred file and its alias', async t => {
  const storage = mockStorage(t, 'localStorage');
  const requests = [];
  const url = 'https://example.test/preferred.png';
  const fallback = 'https://example.test/fallback.jpg';
  let malformed = true;
  t.mock.method(globalThis, 'fetch', async address => {
    const params = new URL(address, 'https://example.test').searchParams;
    requests.push(params.get('iicontinue'));
    if (params.get('iicontinue')) {
      return json({ query: { pages: { 2: { title: 'File:New.png', imageinfo: [{ url: '//example.test/preferred.png' }] } } } });
    }
    return json({
      continue: malformed ? { continue: '||' } : { continue: '||', iicontinue: '2|text' },
      query: {
        redirects: [{ from: '文件:Preferred.png', to: 'File:New.png' }],
        pages: { 1: { title: '文件:Fallback.jpg', imageinfo: [{ url: fallback }] } },
      },
    });
  });
  const seen = [];
  const loader = createNavMediaLoader(new AbortController().signal, (...args) => seen.push(args));
  const assets = [{ kind: 'maps', title: 'Map', files: ['Preferred.png', 'Fallback.jpg'] }];
  loader.request(assets);
  await flushMedia();
  assert.equal(storage.has(MEDIA_KEY), false);

  malformed = false;
  loader.request(assets);
  await flushMedia();
  assert.deepEqual(requests, [null, null, '2|text']);
  assert.deepEqual(seen, [['maps', 'Map', url]]);
  assert.equal(JSON.parse(storage.get(MEDIA_KEY)).maps.Map.url, url);
});

test('a media group that left the viewport does not request its next page', async t => {
  const storage = mockStorage(t, 'localStorage');
  let release;
  const reply = new Promise(resolve => { release = resolve; });
  const fetch = t.mock.method(globalThis, 'fetch', () => reply);
  const loader = createNavMediaLoader(new AbortController().signal, () => assert.fail('hidden media published'));
  const group = [{ kind: 'avatars', title: 'A', files: ['A.png'] }];
  loader.request(group);
  await flushMedia();
  loader.release(group);
  release(json({ continue: { iicontinue: 'next' }, query: { pages: {} } }));
  await flushMedia();
  assert.equal(fetch.mock.callCount(), 1);
  assert.equal(storage.has(MEDIA_KEY), false);
});

for (const reason of ['busy', 'cooldown']) {
  test(`media resumes still-visible groups once at Retry-After after Wiki ${reason}`, async t => {
    const storage = mockStorage(t, 'localStorage');
    const clock = mockMediaClock(t);
    const calls = [];
    t.mock.method(globalThis, 'fetch', async url => {
      const titles = getTitles(url);
      calls.push(titles);
      if (calls.length === 1) return mediaBackoff(`wiki_upstream_${reason}`);
      return json({ query: { pages: Object.fromEntries(titles.map((title, i) => [i, { title, missing: '' }])) } });
    });
    const loader = createNavMediaLoader(new AbortController().signal, () => {});
    const assets = Array.from({ length: 42 }, (_, i) => ({ kind: 'weapons', title: `w${i}`, files: [`w${i}.png`] }));
    const exited = assets.slice(0, 40);
    loader.request(exited);
    loader.request(assets.slice(39, 41));
    await flushMedia();

    loader.release(exited);
    loader.request(assets.slice(41));
    await clock.advance(1_999);
    assert.deepEqual(calls.map(batch => batch.length), [40]);
    assert.equal(clock.timers.size, 1);
    assert.equal(storage.has(MEDIA_KEY), false);

    await clock.advance(1);
    assert.deepEqual(calls[1], ['文件:w39.png', '文件:w40.png', '文件:w41.png']);
    assert.equal(clock.timers.size, 0);
    assert.equal(calls.length, 2);
  });
}

test('media stops automatic recovery after a second backoff and defers new demand until Retry-After', async t => {
  mockStorage(t, 'localStorage');
  const clock = mockMediaClock(t);
  const fetch = t.mock.method(globalThis, 'fetch', async () => busy());
  const controller = new AbortController();
  const loader = createNavMediaLoader(controller.signal, () => {});
  loader.request([{ kind: 'maps', title: 'map', files: ['map.png'] }]);
  await flushMedia();
  await clock.advance(2_000);
  assert.equal(fetch.mock.callCount(), 2);
  assert.equal(clock.timers.size, 0);

  loader.request([{ kind: 'maps', title: 'new', files: ['new.png'] }]);
  await clock.advance(1_999);
  assert.equal(fetch.mock.callCount(), 2);
  await clock.advance(1);
  assert.equal(fetch.mock.callCount(), 3);
  assert.deepEqual(getTitles(fetch.mock.calls[2].arguments[0]), ['文件:new.png']);
  controller.abort();
});

for (const cancel of ['group exit', 'loader abort']) {
  test(`media cancels a scheduled retry on ${cancel}`, async t => {
    mockStorage(t, 'localStorage');
    const clock = mockMediaClock(t);
    const fetch = t.mock.method(globalThis, 'fetch', async () => busy());
    const controller = new AbortController();
    const loader = createNavMediaLoader(controller.signal, () => {});
    const group = [{ kind: 'maps', title: 'map', files: ['map.png'] }];
    loader.request(group);
    await flushMedia();
    assert.equal(clock.timers.size, 1);

    if (cancel === 'group exit') loader.release(group);
    else controller.abort();
    assert.equal(clock.timers.size, 0);
    await clock.advance(2_000);
    assert.equal(fetch.mock.callCount(), 1);
  });
}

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
  assert.deepEqual(readCurrentWallpaper(), current, 'resolving a candidate does not publish it before image decoding');
  assert.equal(local.has('calabiyau.nav.wallpaper.url.壁纸-新.png'), false);
  saveCurrentWallpaper(next);
  discardWallpaper(current);
  assert.deepEqual(readCurrentWallpaper(), next);
  assert.equal(local.get('calabiyau.nav.wallpaper.url.壁纸-新.png'), next.url);
  assert.equal(isWallpaperEnabled(), false);
});

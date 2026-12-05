import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';
import { hasBalanceStats } from '../src/balanceView.ts';

const bundle = await build({
  entryPoints: [fileURLToPath(new URL('../src/balanceRequests.ts', import.meta.url))],
  bundle: true, write: false, format: 'esm', platform: 'browser',
});
const { createBalanceDataLoader, createBalanceSettingsLoader, reconcileBalanceFilters } =
  await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);

const query = { mode: 'ranked', map: '', rank: [], season1: '18', season2: '' };
const empty = { jData: { iRet: 0, data1: { side1: [], side2: [] } } };
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; });
  return { promise, resolve, reject };
};

function setup(fetchJson = async () => empty) {
  const calls = [];
  const updates = [];
  const loader = createBalanceDataLoader((url, options) => {
    calls.push({ url, options, payload: JSON.parse(options.body) });
    return fetchJson(calls.length);
  }, update => updates.push(update));
  return { loader, calls, updates };
}

test('balance shares in-flight and cached data by code and rank set; the season direction matters', async () => {
  const first = deferred();
  const { loader, calls, updates } = setup(n => n === 1 ? first.promise : Promise.resolve(empty));
  const filters = { ...query, rank: ['9', '2'], season2: '7' };
  const pending = loader.load(filters);
  await loader.load({ ...filters, rank: ['2', '9', '2'] });
  assert.equal(calls.length, 1);
  assert.deepEqual(updates.map(update => update.status), ['loading']);
  assert.equal(calls[0].url, '/api/balance/data');
  assert.equal(calls[0].options.method, 'POST');
  assert.deepEqual(calls[0].payload, {
    iChartId: '338985', iSubChartId: '338985', sIdeToken: 'b7FM3m',
    mode: 'ranked', map: '-255', rank: ['9', '2'], season1: '18', season2: '7',
  });
  first.resolve(empty);
  await pending;
  await loader.load({ ...filters, map: '-255', rank: ['2', '9'] });
  assert.equal(calls.length, 1);
  assert.equal(updates.at(-1).status, 'ready');

  await loader.load({ ...filters, mode: 'casual' });
  await loader.load({ ...filters, map: '2' });
  await loader.load({ ...filters, rank: ['2'] });
  await loader.load({ ...filters, season1: '7', season2: '18' });
  await loader.load({ ...filters, season2: '' });
  assert.equal(calls.length, 6);
  assert.equal(calls.at(-1).payload.season2, '0');
});

test('a newer query or closing the dialog aborts transport and ignores stale completions', async () => {
  const stale = deferred();
  const closed = deferred();
  const { loader, calls, updates } = setup(n => {
    if (n === 2) return stale.promise;
    if (n === 3) return closed.promise;
    return Promise.resolve(empty);
  });
  await loader.load(query);
  const mapQuery = { ...query, map: '2' };
  const superseded = loader.load(mapQuery);
  await loader.load(query); // A cache hit cancels a different in-flight query as well.
  assert.equal(calls.length, 2);
  assert.equal(calls[1].options.signal.aborted, true);
  stale.resolve(empty);
  await superseded;

  const canceled = loader.load(mapQuery);
  assert.equal(calls.length, 3, 'an aborted success must not seed the cache');
  loader.cancel();
  assert.equal(calls[2].options.signal.aborted, true);
  await loader.load(mapQuery);
  closed.reject(new Error('late failure'));
  await canceled;
  assert.deepEqual(updates.map(update => update.status), ['loading', 'ready', 'loading', 'ready', 'loading', 'loading', 'ready']);
});

test('refresh requests fresh data; cache entries expire and are bounded', async t => {
  let now = 0;
  t.mock.method(Date, 'now', () => now);
  const { loader, calls, updates } = setup(async n => ({ jData: { iRet: 0, data1: { side1: [{ id: n, winRate: 50 }] } } }));
  await loader.load(query);
  await loader.load({ ...query, rank: ['-255'], season2: '0' });
  assert.equal(calls.length, 1);
  now = 1_000;
  await loader.load(query, true);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].options.cache, 'no-store');

  now = 60_999;
  await loader.load(query);
  assert.equal(calls.length, 2);
  assert.equal(updates.at(-1).snapshot.result.attackers[0].id, 2);
  now = 61_000;
  await loader.load(query);
  assert.equal(calls.length, 3);

  for (let map = 1; map <= 24; map++) await loader.load({ ...query, map: String(map) });
  await loader.load(query);
  assert.equal(calls.length, 28, 'the oldest still-fresh entry was evicted');
});

test('successful no-match results are reusable; rejections and upstream errors are retried', async () => {
  const zeroRow = { id: 1, winRate: 0, selectRate: 0, kd: 0, damageAve: 0, score: 0 };
  const historicalRow = { id: 2, winRate: '0', kd: '0' };
  const { loader, calls, updates } = setup(async n => {
    if (n === 1) throw new Error('offline');
    if (n === 2) return { jData: { iRet: 1, sMsg: 'upstream rejected' } };
    return { jData: { iRet: '0', data1: { side2: [zeroRow] }, data2: { side2: [zeroRow, historicalRow] } } };
  });
  const filters = { ...query, season2: '7' };
  await loader.load(filters);
  await loader.load(filters);
  assert.deepEqual(updates.filter(update => update.status === 'error').map(update => update.error.message), ['offline', 'upstream rejected']);
  await loader.load(filters);
  await loader.load(filters);
  assert.equal(calls.length, 3);
  assert.equal(updates.at(-1).status, 'ready');
  const { result, compare } = updates.at(-1).snapshot;
  assert.deepEqual(result.attackers, []);
  assert.deepEqual(result.defenders.filter(hasBalanceStats), []);
  assert.deepEqual(compare.defenders, { 2: { winRate: 0, kd: 0 } });
});

test('malformed primary responses are retried; a single explicitly empty side remains valid', async () => {
  const duplicate = { id: 101, winRate: 48 };
  const malformed = [undefined, {}, { side1: null }, { side1: [null] },
    { side2: [{ winRate: 48 }] }, { side1: [duplicate, { ...duplicate, id: '101' }] }];
  const { loader, calls, updates } = setup(async n => ({
    jData: { iRet: 0, data1: n <= malformed.length ? malformed[n - 1] : { side2: [] } },
  }));
  for (const _ of malformed) {
    await loader.load(query);
    assert.equal(updates.at(-1).status, 'error');
    assert.equal(updates.at(-1).snapshot, undefined);
  }
  await loader.load(query);
  await loader.load(query);
  assert.equal(calls.length, malformed.length + 1);
  assert.deepEqual(updates.at(-1).snapshot.result, { attackers: [], defenders: [] });
});

test('a broken comparison leaves the new main table on reopen and never reuses the old complete hit', async () => {
  const withStats = (winRate, data2) => ({ jData: {
    iRet: 0, data1: { side1: [{ id: 101, heroName: '香奈美', winRate }] }, data2,
  } });
  const { loader, calls, updates } = setup(async n => {
    if (n === 1) return withStats(48, { side1: { 101: { winRate: 45 } } });
    if (n === 2) return withStats(50, { side1: { 101: { id: 105, winRate: 46 } } });
    if (n === 3) return { jData: { iRet: 0, data1: {} } };
    return withStats(51, { side1: [{ id: 101, winRate: 47 }] });
  });
  const filters = { ...query, season2: '17' };
  const last = () => updates.at(-1);
  const mainRate = () => last().snapshot.result.attackers[0].winRate;
  await loader.load(filters);
  assert.equal(mainRate(), 48);
  await loader.load(filters, true);
  assert.equal(mainRate(), 50);
  assert.equal(last().snapshot.compare, null);
  assert.equal(last().snapshot.comparisonMalformed, true);

  loader.cancel(); // Close/reopen keeps the loader for this page instance.
  const reopen = loader.load(filters);
  assert.equal(calls.length, 3);
  assert.equal(mainRate(), 50);
  await reopen;
  assert.equal(last().status, 'error');
  assert.equal(mainRate(), 50);

  await loader.load(filters);
  await loader.load(filters);
  assert.equal(calls.length, 4);
  assert.equal(mainRate(), 51);
  assert.deepEqual(last().snapshot.compare.attackers, { 101: { winRate: 47 } });
});

test('settings refresh retains only a valid catalog on failure and reconciles the live form on recovery', async t => {
  const fixture = (mode, map) => {
    const entries = rows => rows.map(row => ({ content: JSON.stringify(row) }));
    return { code: 0, data: { value: {
      setting: {
        mode: entries(mode), map: entries(map), rank: entries([{ code: 'gold', name: '黄金' }]),
        season: entries([{ code: 18, name: '本赛季' }, { code: '17', name: '上赛季' }]),
      },
      role_list: {
        position: entries([{ position_code: 'duel', position_name: '对枪' }]),
        role_list: entries([{ character_code: '101', character_name: '香奈美', position_code: 'duel' }]),
      },
    } } };
  };
  const mode = { code: 'ranked', name: '排位爆破' };
  const alternate = { code: 'casual', name: '休闲爆破' };
  const map = { code: '404', name: '404 基地' };
  const selected = { mode: 'casual', map: '404', rank: ['gold'], season1: '17', season2: '18' };
  const updates = [];
  const fetchJson = t.mock.fn(async () => fixture([mode, alternate], [map]));
  const loader = createBalanceSettingsLoader(fetchJson, update => updates.push(update));
  const last = () => updates.at(-1);
  assert.equal(await loader.load(), true);
  const settings = last().settings;
  assert.equal(settings.positions[0].name, '对枪');
  assert.equal(settings.characters[0].code, '101');
  assert.equal(reconcileBalanceFilters(settings, { ...selected, mode: '', season1: '' }).mode, 'ranked');
  assert.equal(await loader.load(), true);
  assert.equal(fetchJson.mock.callCount(), 1);

  fetchJson.mock.mockImplementation(async () => fixture([], []));
  assert.equal(await loader.load(true), true);
  assert.equal(last().status, 'stale');
  assert.equal(last().settings, settings);
  assert.deepEqual(reconcileBalanceFilters(last().settings, selected), selected);
  assert.equal(fetchJson.mock.calls[1].arguments[0], '/api/balance/settings');
  assert.equal(fetchJson.mock.calls[1].arguments[1].headers['Cache-Control'], 'no-cache');

  const delayed = deferred();
  fetchJson.mock.mockImplementation(async () => delayed.promise);
  const cancelled = loader.load();
  loader.cancel();
  assert.equal(fetchJson.mock.calls[2].arguments[1].signal.aborted, true);
  fetchJson.mock.mockImplementation(async () => fixture([mode], []));
  assert.equal(await loader.load(), true);
  delayed.resolve(fixture([alternate], [map]));
  assert.equal(await cancelled, false);
  assert.equal(last().status, 'ready');
  assert.deepEqual(reconcileBalanceFilters(last().settings, selected), { ...selected, mode: 'ranked', map: '' });
  assert.equal(fetchJson.mock.callCount(), 4);
});

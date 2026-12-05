import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';
import { hasBalanceStats } from '../src/balanceView.ts';

const bundle = await build({
  entryPoints: [fileURLToPath(new URL('../src/balanceRequests.ts', import.meta.url))],
  bundle: true, write: false, format: 'esm', platform: 'browser',
});
const { createBalanceDataLoader } = await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);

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

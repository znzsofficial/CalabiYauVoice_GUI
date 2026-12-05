import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL('../src/search/download/queue.ts', import.meta.url))],
  bundle: true,
  write: false,
  format: 'esm',
  platform: 'browser',
});
const { downloadFilesInParallel, downloadUrlWithRetry } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString('base64')}`
);

const cdn = 'https://patchwiki.biligame.com/';
const file = name => ({ name, url: cdn + name });

test('visible CDN policy statuses stop retries and proxy fallback', async t => {
  for (const status of [403, 429, 567]) {
    await t.test(`HTTP ${status}`, async t => {
      const fetchMock = t.mock.method(globalThis, 'fetch', async () => new Response('blocked', {
        status, headers: { 'Retry-After': '60' },
      }));

      await assert.rejects(downloadUrlWithRetry(file('one.mp3').url), {
        status,
        retryAfter: '60',
        message: new RegExp(`HTTP ${status}`),
      });
      assert.equal(fetchMock.mock.callCount(), 1);

      const results = await downloadFilesInParallel([file('one.mp3'), file('two.mp3')], 1, () => {}, { preferDirect: true });
      assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), [cdn + 'one.mp3', cdn + 'one.mp3']);
      assert.deepEqual(results.map(({ index, name, ok }) => ({ index, name, ok })), [
        { index: 0, name: 'one.mp3', ok: false }, { index: 1, name: 'two.mp3', ok: false },
      ]);
      assert.match(results[0].error, new RegExp(`HTTP ${status}`));
      assert.match(results[1].error, /未开始下载/);
    });
  }
});

test('proxy gates retain the error details and stop retrying', async t => {
  for (const [status, upstreamStatus, errorCode] of [
    [429, 567, 'wiki_upstream_cooldown'],
    [503, undefined, 'wiki_upstream_busy'],
    [502, 403, undefined],
    [502, 429, undefined],
  ]) {
    await t.test(`${status}, ${upstreamStatus ?? errorCode}`, async t => {
      const fetchMock = t.mock.method(globalThis, 'fetch', async () => Response.json({
        error: '上游暂时不接受请求', upstreamStatus, errorCode,
      }, { status, headers: { 'Retry-After': '120' } }));

      await assert.rejects(downloadUrlWithRetry('/api/file-download?url=example'), {
        status,
        upstreamStatus,
        errorCode,
        retryAfter: '120',
        message: new RegExp(`上游暂时不接受请求.*HTTP ${upstreamStatus ?? status}`),
      });
      assert.equal(fetchMock.mock.callCount(), 1);
    });
  }
});

test('client HTTP errors are terminal while ordinary transfer failures get bounded retries', async t => {
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 404 }));
  await assert.rejects(downloadUrlWithRetry('/missing'), { status: 404 });
  assert.equal(fetchMock.mock.callCount(), 1);

  fetchMock.mock.mockImplementation(async () => new Response(null, { status: 503 }));
  await assert.rejects(downloadUrlWithRetry('/temporary', { retries: 1 }), { status: 503 });
  assert.equal(fetchMock.mock.callCount(), 3);
});

test('a CORS failure with no visible status can still use the proxy', async t => {
  const clip = file('cors.mp3');
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
    if (url === clip.url) throw new TypeError('Failed to fetch');
    return new Response('clip');
  });

  const [result] = await downloadFilesInParallel([clip], 1, () => {}, { preferDirect: true });
  assert.equal(result.ok, true);
  assert.equal(await result.blob.text(), 'clip');
  assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), [
    clip.url, `/api/file-download?url=${encodeURIComponent(clip.url)}`,
  ]);
});

test('a batch keeps completed transfers and records every skipped file without starting more fetches', async t => {
  const files = ['done.mp3', 'blocked.mp3', 'cors.mp3', 'inflight.mp3', 'skip1.mp3', 'skip2.mp3'].map(file);
  // A relative URL sends the blocked file through the Worker even with preferDirect enabled.
  files[1].url = `/api/file-download?url=${encodeURIComponent(files[1].url)}`;
  const { promise: blocked, resolve: sendBlock } = Promise.withResolvers();
  const { promise: cors, reject: failCors } = Promise.withResolvers();
  const { promise: inflight, resolve: finishInflight } = Promise.withResolvers();
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
    if (url === files[0].url) return new Response('done');
    if (url === files[1].url) return blocked;
    if (url === files[2].url) return cors;
    if (url === files[3].url) {
      sendBlock(Response.json({ error: 'Wiki 繁忙，请稍后再试', errorCode: 'wiki_upstream_busy' }, { status: 503 }));
      return inflight;
    }
    assert.fail(`unexpected fetch ${url}`);
  });
  const signal = new AbortController().signal;
  const progress = [];
  const results = await downloadFilesInParallel(files, 3, update => {
    progress.push(update);
    if (update.currentName === 'blocked.mp3') {
      failCors(new TypeError('Failed to fetch'));
      finishInflight(new Response('inflight'));
    }
  }, { signal, preferDirect: true });

  assert.deepEqual(results.map(({ index, name, ok }) => [index, name, ok]), files.map(({ name }, index) => [
    index, name, index === 0 || index === 3,
  ]));
  assert.equal(await results[0].blob.text(), 'done');
  assert.equal(await results[3].blob.text(), 'inflight');
  for (const index of [1, 2, 4, 5]) assert.match(results[index].error, /Wiki 繁忙.*HTTP 503/);
  assert.deepEqual(progress.at(-1), { finished: 6, total: 6, failed: 4, currentName: 'skip2.mp3' });

  const [nextCategory] = await downloadFilesInParallel([file('skip3.mp3')], 1, () => {}, { signal });
  assert.match(nextCategory.error, /未开始下载.*Wiki 繁忙/);
  assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), files.slice(0, 4).map(({ url }) => url));
});

test('a worker already waiting to retry does not fetch again after a peer hits the gate', async t => {
  const files = ['retry.mp3', 'blocked.mp3', 'skip.mp3'].map(file);
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
    if (url.includes('retry.mp3')) return new Response(null, { status: 502 });
    assert.match(url, /blocked\.mp3/);
    // Let the other worker schedule its retry before this policy response arrives.
    await new Promise(resolve => setTimeout(resolve, 0));
    return new Response(null, { status: 429 });
  });

  const results = await downloadFilesInParallel(files, 2, () => {});
  assert.equal(fetchMock.mock.callCount(), 2);
  assert.equal(results.length, 3);
  for (const result of results) assert.match(result.error, /HTTP 429/);
});

test('cancellation during backoff stops retries and leaves untouched files unrequested', async t => {
  const controller = new AbortController();
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => {
    setTimeout(() => controller.abort(), 0);
    return new Response(null, { status: 502 });
  });
  const results = await downloadFilesInParallel([file('one.mp3'), file('two.mp3')], 1, () => {}, { signal: controller.signal });
  assert.equal(fetchMock.mock.callCount(), 1);
  assert.deepEqual(results, [{ ok: false, index: 0, name: 'one.mp3', error: '已取消' }]);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';
import { lightboxSequence } from '../src/search/lightboxImages.ts';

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
const fileProxyUrl = url => `/api/file-download?url=${encodeURIComponent(url)}`;
const busyResponse = (retryAfter, status = 503) => Response.json({
  error: 'Wiki 繁忙，请稍后再试', errorCode: 'wiki_upstream_busy',
}, { status, headers: retryAfter === undefined ? {} : { 'Retry-After': retryAfter } });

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

test('busy without a usable Retry-After fails only that file, even in a policy-status envelope', async t => {
  const files = ['no-delay.mp3', 'long-delay.mp3', 'invalid-delay.mp3', 'done.mp3'].map(file);
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
    if (url === fileProxyUrl(files[0].url)) return busyResponse(undefined, 429);
    if (url === fileProxyUrl(files[1].url)) return busyResponse('3');
    if (url === fileProxyUrl(files[2].url)) return busyResponse('1.5');
    return new Response('done');
  });
  const { signal } = new AbortController();
  const progress = [];
  const results = await downloadFilesInParallel(files, 1, update => progress.push(update), { signal });

  assert.deepEqual(results.map(({ index, name, ok }) => [index, name, ok]), files.map(({ name }, index) => [index, name, index === 3]));
  for (const result of results.slice(0, 3)) assert.match(result.error, /Wiki 繁忙/);
  assert.equal(await results[3].blob.text(), 'done');
  assert.deepEqual(progress.at(-1), { finished: 4, total: 4, failed: 3, currentName: 'done.mp3' });

  const nextCategory = file('next-category.mp3');
  const [nextResult] = await downloadFilesInParallel([nextCategory], 1, () => {}, { signal });
  assert.equal(nextResult.ok, true);
  assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), [...files, nextCategory].map(({ url }) => fileProxyUrl(url)));
});

test('a short Retry-After waits before retrying the same file once', async t => {
  const now = Date.UTC(2026, 11, 5);
  for (const [retryAfter, retrySucceeds] of [['2', false], [new Date(now + 1000).toUTCString(), true]]) {
    await t.test(retryAfter, async t => {
      t.mock.method(Date, 'now', () => now);
      const waits = [];
      t.mock.method(globalThis, 'setTimeout', (callback, ms) => waits.push({ callback, ms }));
      const target = fileProxyUrl(file('busy.mp3').url);
      let attempts = 0;
      const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
        if (url === target && (++attempts === 1 || !retrySucceeds)) return busyResponse(retryAfter);
        return new Response('done');
      });
      const results = downloadFilesInParallel([file('busy.mp3'), file('next.mp3')], 1, () => {});
      await new Promise(resolve => setImmediate(resolve));
      assert.equal(fetchMock.mock.callCount(), 1);
      assert.deepEqual(waits.map(wait => wait.ms), [retrySucceeds ? 1000 : 2000]);
      waits[0].callback();

      assert.deepEqual((await results).map(({ index, ok }) => [index, ok]), [[0, retrySucceeds], [1, true]]);
      assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), [target, target, fileProxyUrl(file('next.mp3').url)]);
    });
  }
});

test('explicit busy on the direct route does not trigger proxy fallback, even if its retry fails', async t => {
  const setTimer = globalThis.setTimeout;
  t.mock.method(globalThis, 'setTimeout', (callback, ms) => setTimer(callback, ms === 2_000 ? 0 : ms));
  const clip = file('direct.mp3');
  let attempts = 0;
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => {
    if (++attempts === 1) return busyResponse('2');
    throw new TypeError('Failed to fetch');
  });
  const [result] = await downloadFilesInParallel([clip], 1, () => {}, { preferDirect: true });

  assert.equal(result.ok, false);
  assert.deepEqual(fetchMock.mock.calls.map(call => call.arguments[0]), [clip.url, clip.url]);
});

test('category lightbox rejects truncated data even without a matching search result', async t => {
  const full = '/api/file-download?url=category.png';
  const { images, index } = lightboxSequence(full, { full, size: 4 }, [], false);
  const selected = images[index];
  t.mock.method(globalThis, 'fetch', async () => new Response('abc'));
  await assert.rejects(downloadUrlWithRetry(selected.full, { retries: 0 }, selected.size), /文件大小与 Wiki 记录不符/);
});

test('lightbox navigation keeps original file sizes when results change', () => {
  const results = [{ image: { full: 'a', size: 12 } }, {}, { image: { full: 'b', size: 34 } }];
  const { images, index } = lightboxSequence('b', undefined, results, true);
  results[2].image.size = 99;
  assert.equal(index, 1);
  assert.deepEqual(images, [{ full: 'a', size: 12 }, { full: 'b', size: 34 }]);
});

test('image downloads reject a successful HTML interstitial without retrying it', async t => {
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => new Response('<html>blocked</html>', {
    headers: { 'Content-Type': 'text/html; charset=utf-8' },
  }));
  await assert.rejects(downloadUrlWithRetry('/api/image-download?url=example'), { status: 567 });
  assert.equal(fetchMock.mock.callCount(), 1);
});

test('client HTTP errors are terminal while ordinary transfer failures get bounded retries', async t => {
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => Response.json({ error: '文件请求失败（HTTP 404）' }, { status: 404 }));
  await assert.rejects(downloadUrlWithRetry(fileProxyUrl(file('missing.mp3').url)), { status: 404, message: /文件请求失败/ });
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
    clip.url, fileProxyUrl(clip.url),
  ]);
});

test('a batch keeps completed transfers and records every skipped file without starting more fetches', async t => {
  const files = ['done.mp3', 'blocked.mp3', 'cors.mp3', 'inflight.mp3', 'skip1.mp3', 'skip2.mp3'].map(file);
  // A relative URL sends the blocked file through the Worker even with preferDirect enabled.
  files[1].url = fileProxyUrl(files[1].url);
  const { promise: blocked, resolve: sendBlock } = Promise.withResolvers();
  const { promise: cors, reject: failCors } = Promise.withResolvers();
  const { promise: inflight, resolve: finishInflight } = Promise.withResolvers();
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => {
    if (url === files[0].url) return new Response('done');
    if (url === files[1].url) return blocked;
    if (url === files[2].url) return cors;
    if (url === files[3].url) {
      sendBlock(Response.json({
        error: 'Wiki 暂时限制访问', errorCode: 'wiki_upstream_cooldown', upstreamStatus: 567,
      }, { status: 503 }));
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
  for (const index of [1, 2, 4, 5]) assert.match(results[index].error, /Wiki 暂时限制访问.*HTTP 503.*HTTP 567/);
  assert.deepEqual(progress.at(-1), { finished: 6, total: 6, failed: 4, currentName: 'skip2.mp3' });

  const [nextCategory] = await downloadFilesInParallel([file('skip3.mp3')], 1, () => {}, { signal });
  assert.match(nextCategory.error, /未开始下载.*Wiki 暂时限制访问/);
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
  for (const [reason, response] of [['ordinary failure', () => new Response(null, { status: 502 })], ['busy', () => busyResponse('2')]]) {
    await t.test(reason, async t => {
      const controller = new AbortController();
      const fetchMock = t.mock.method(globalThis, 'fetch', async () => response());
      const pending = downloadFilesInParallel([file('one.mp3'), file('two.mp3')], 1, () => {}, { signal: controller.signal });
      await new Promise(resolve => setImmediate(resolve));
      controller.abort();
      assert.deepEqual(await pending, [{ ok: false, index: 0, name: 'one.mp3', error: '已取消' }]);
      assert.equal(fetchMock.mock.callCount(), 1);
    });
  }
});

test('cancellation keeps completed transfers and suppresses later progress callbacks', async t => {
  const controller = new AbortController();
  const second = Promise.withResolvers();
  const fetchMock = t.mock.method(globalThis, 'fetch', async url => url.includes('done.mp3') ? new Response('mp3') : second.promise);
  const progress = [];
  const work = downloadFilesInParallel(['done.mp3', 'late.mp3', 'skip.mp3'].map(file), 1, update => progress.push(update), { signal: controller.signal });
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(fetchMock.mock.callCount(), 2);
  controller.abort();
  second.resolve(new Response('old response'));
  const results = await work;
  assert.equal(results[0].ok, true);
  assert.equal(results[1].ok, false);
  assert.equal(progress.length, 1);
  assert.equal(progress[0].finished, 1);
});

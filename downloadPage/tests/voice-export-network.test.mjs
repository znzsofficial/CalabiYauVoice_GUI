import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { setTimeout as delay } from 'node:timers/promises';
import { build } from 'esbuild';
import JSZip from 'jszip';

const sourceDir = fileURLToPath(new URL('../src/search/voice/', import.meta.url));
const { outputFiles } = await build({
  stdin: {
    contents: `export * from './voiceDownload.ts'; export * from './voiceAudioRequests.ts';`,
    resolveDir: sourceDir,
  },
  bundle: true,
  write: false,
  format: 'esm',
  platform: 'browser',
});
const bundle = `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString('base64')}`;

const subtitleOptions = {
  characterTitle: '角色', folderMode: 'none', subtitleMode: 'merged', subtitleFormat: 'full', exportDetailFiles: false,
};
const subtitleSections = [{
  title: '初遇 / 告别',
  lines: [
    { category: '招呼', cnAudio: '', cnText: '你好', jpText: 'こんにちは' },
    { category: '告别', cnAudio: 'bye.mp3', cnText: '', jpText: 'またね' },
    { category: '其他', cnText: '未选择', jpText: '未選択' },
  ],
}];
const selected = { 0: new Set([0, 1]) };

test('subtitle save uses local TXT or ZIP and includes selected lines without audio', async t => {
  const { buildVoiceSubtitleExport, saveVoiceSubtitleExport } = await import(bundle);
  const saved = [];
  const fetchMock = t.mock.method(globalThis, 'fetch', () => { throw new Error('unexpected request'); });
  let currentBlob;
  t.mock.method(URL, 'createObjectURL', blob => {
    currentBlob = blob;
    return 'blob:subtitle';
  });
  globalThis.document = {
    body: { append() {} },
    createElement: () => ({ click() { saved.push({ name: this.download, blob: currentBlob }); }, remove() {} }),
  };
  t.after(() => { delete globalThis.document; });

  const chinese = new Set(['cn']);
  const txt = buildVoiceSubtitleExport(subtitleSections, selected, chinese, subtitleOptions);
  assert.equal(txt.format, 'txt');
  await saveVoiceSubtitleExport(txt, new AbortController().signal);
  assert.equal(saved[0].name, '角色-subtitles_中文.txt');
  assert.equal(await saved[0].blob.text(), '[招呼]\n你好\n');

  const zip = buildVoiceSubtitleExport(subtitleSections, selected, new Set(['cn', 'jp']), {
    ...subtitleOptions, folderMode: 'chapter', subtitleMode: 'perLine', subtitleFormat: 'plain', exportDetailFiles: true,
  });
  assert.equal(zip.format, 'zip');
  await saveVoiceSubtitleExport(zip, new AbortController().signal);
  const archive = await JSZip.loadAsync(await saved[1].blob.arrayBuffer());
  assert.match(saved[1].name, /^角色-字幕-\d{4}-\d{2}-\d{2}\.zip$/);
  assert.deepEqual(Object.values(archive.files).filter(file => !file.dir).map(file => file.name), [
    '初遇_告别/001_cn.txt', '初遇_告别/001_jp.txt', '初遇_告别/002_jp.txt',
    '初遇_告别/招呼_001.txt', '初遇_告别/告别_002.txt',
  ]);
  assert.equal(await archive.file('初遇_告别/001_jp.txt').async('string'), 'こんにちは');
  assert.equal(await archive.file('初遇_告别/告别_002.txt').async('string'), '[日文] またね');
  assert.equal(buildVoiceSubtitleExport(subtitleSections, selected, chinese, { ...subtitleOptions, subtitleMode: 'none' }), null);

  const controller = new AbortController();
  controller.abort();
  await assert.rejects(saveVoiceSubtitleExport(zip, controller.signal), { name: 'AbortError' });
  assert.equal(saved.length, 2);
  assert.equal(fetchMock.mock.callCount(), 0);
});

test('small exports go directly to the filename proxy without a metadata request', async t => {
  const { downloadVoiceAudio } = await import(`${bundle}#small`);
  const files = t.mock.method(globalThis, 'fetch', async () => new Response('audio'));
  const signal = new AbortController().signal;
  const results = await downloadVoiceAudio(['A+.mp3'], 4, signal, () => {}, () => assert.fail('unexpected metadata lookup'));
  assert.equal(files.mock.callCount(), 1);
  assert.match(files.mock.calls[0].arguments[0], /^\/api\/file-download\?url=/);
  assert.equal(results[0].name, 'A+.mp3');
  assert.equal(results[0].ok, true);
});

test('large exports batch literal names, follow aliases, and preserve queue output order with fallback', async t => {
  const { downloadVoiceAudio } = await import(`${bundle}#large`);
  const names = ['dist 声音+, &.mp3', 'Redirect_clip.mp3', 'Unavailable.mp3', 'external.mp3', '4.mp3', '5.mp3', '6.mp3', '7.mp3'];
  const cdn = 'https://patchwiki.biligame.com/';
  const mediaUrls = [];
  let lookups = 0;
  let active = 0;
  let peak = 0;
  let resolved = false;
  const progress = [];
  t.mock.method(globalThis, 'fetch', async url => {
    if (url.startsWith('/api/wiki?')) {
      lookups++;
      assert.deepEqual(new URL(url, cdn).searchParams.get('titles').split('|'), names.map(name => `File:${name}`));
      return Response.json({ query: {
        redirects: [{ from: 'File:Redirect clip.mp3', to: 'File:Actual.mp3' }],
        pages: [
          { ns: 6, title: `File:${names[0]}`, imageinfo: [{ url: `${cdn}literal.mp3`, size: 1 }] },
          { ns: 6, title: 'File:Actual.mp3', imageinfo: [{ url: `${cdn}actual.mp3`, size: 1 }] },
          { ns: 6, title: 'File:external.mp3', imageinfo: [{ url: 'https://other.example/audio' }] },
        ],
      } });
    }
    mediaUrls.push(url);
    peak = Math.max(peak, ++active);
    try {
      if (url === `${cdn}literal.mp3`) {
        await delay(20);
        return new Response('a');
      }
      if (url === `${cdn}actual.mp3`) throw new TypeError('CORS');
      const target = new URL(url, cdn).searchParams.get('url');
      if (target === `${cdn}actual.mp3`) return new Response('b');
      assert.match(target, /Special:Redirect\/file\//);
      return new Response('fallback');
    } finally {
      active--;
    }
  });
  const signal = new AbortController().signal;
  const results = await downloadVoiceAudio(names, 2, signal, update => progress.push(update), () => { resolved = true; });
  assert.equal(resolved, true);
  assert.equal(lookups, 1);
  assert.equal(peak, 2);
  assert.notEqual(progress[0].currentName, names[0]);
  assert.deepEqual(results.map(result => result.name), names);
  assert.deepEqual(await Promise.all(results.map(result => result.blob.text())), ['a', 'b', ...names.slice(2).map(() => 'fallback')]);
  assert.deepEqual(mediaUrls.slice(0, 3), [`${cdn}literal.mp3`, `${cdn}actual.mp3`, `/api/file-download?url=${encodeURIComponent(`${cdn}actual.mp3`)}`]);
});

test('cancelling metadata lookup stops the export before any media request', async t => {
  const { downloadVoiceAudio } = await import(`${bundle}#cancel`);
  const controller = new AbortController();
  const fetchMock = t.mock.method(globalThis, 'fetch', async (url, { signal }) => {
    assert.match(url, /^\/api\/wiki\?/);
    controller.abort();
    signal.throwIfAborted();
  });
  const names = Array.from({ length: 8 }, (_, index) => `${index}.mp3`);
  await assert.rejects(downloadVoiceAudio(names, 2, controller.signal, () => {}, () => {}), { name: 'AbortError' });
  assert.equal(fetchMock.mock.callCount(), 1);
});

test('cancelling during a CDN fetch stops the queue before proxy fallback or more clips', async t => {
  const { downloadVoiceAudio } = await import(`${bundle}#cancel-media`);
  const controller = new AbortController();
  const names = Array.from({ length: 8 }, (_, index) => `${index}.mp3`);
  const cdn = 'https://patchwiki.biligame.com/';
  const fetchMock = t.mock.method(globalThis, 'fetch', async (url, { signal }) => {
    if (url.startsWith('/api/wiki?')) {
      return Response.json({ query: {
        pages: names.map(name => ({ ns: 6, title: `File:${name}`, imageinfo: [{ url: `${cdn}${name}` }] })),
      } });
    }
    assert.equal(url, `${cdn}${names[0]}`);
    controller.abort();
    signal.throwIfAborted();
  });
  await assert.rejects(downloadVoiceAudio(names, 1, controller.signal, () => {}, () => {}), { name: 'AbortError' });
  assert.equal(fetchMock.mock.callCount(), 2);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { build } from 'esbuild';
import { fileURLToPath } from 'node:url';
import { toggleVoiceSelection } from '../src/search/voice/voiceSelection.ts';

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL('../src/search/voice/voiceDownload.ts', import.meta.url))],
  bundle: true,
  write: false,
  format: 'esm',
  platform: 'browser',
});
const { buildVoiceZipEntries } = await import(`data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString('base64')}`);

function line(fields) {
  return { category: '问候', cnAudio: '', cnText: '', jpAudio: '', jpText: '', enAudio: '', enText: '', ...fields };
}

const sections = [
  { title: '初遇 / 任务', lines: [line({ cnAudio: 'one.mp3', cnText: '你好' }), line({ jpAudio: 'two.mp3' })] },
  { title: '告别', lines: [line({ cnAudio: 'three.mp3', cnText: '再见', jpText: 'またね' }), line({ cnText: '仅台词' })] },
];
const selections = { 0: new Set([0, 1]), 1: new Set([0, 1]) };

function plan(overrides = {}, languages = new Set(['cn', 'jp', 'en'])) {
  return buildVoiceZipEntries(sections, selections, languages, {
    characterTitle: '角色',
    mergeMode: 'none',
    exportFormat: 'mp3',
    folderMode: 'chapter',
    namingMode: 'category',
    namingTemplate: '{category}_{text}',
    subtitleMode: 'perLine',
    subtitleFormat: 'plain',
    exportDetailFiles: true,
    ...overrides,
  });
}

test('filtered bulk selection preserves a hidden guided choice and the other chapter', () => {
  const chapter = { 0: toggleVoiceSelection(new Set(), [2]), 1: new Set([1]) };
  chapter[0] = toggleVoiceSelection(chapter[0], [0]);
  chapter[0] = toggleVoiceSelection(chapter[0], [0, 4]);
  assert.deepEqual(chapter[0], new Set([0, 2, 4]));

  chapter[0] = toggleVoiceSelection(chapter[0], [0, 4]);
  assert.deepEqual(chapter[0], new Set([2]));
  assert.deepEqual(chapter[1], new Set([1]));
});

test('per-line ZIP entries retain chapter paths and the actual subtitle and detail numbering', () => {
  const { audioFiles, textFiles, clipCount } = plan();
  assert.equal(clipCount, 3);
  assert.deepEqual(audioFiles.map(file => file.path), [
    '初遇_任务/问候_001.mp3', '初遇_任务/问候_002.mp3', '告别/问候_003.mp3',
  ]);
  assert.deepEqual(textFiles, [
    { path: '001_cn.txt', text: '你好' },
    { path: '002_cn.txt', text: '再见' },
    { path: '001_jp.txt', text: 'またね' },
    { path: '问候_001.txt', text: '[中文] 你好' },
    { path: '问候_003.txt', text: '[中文] 再见\n[日文] またね' },
  ]);

  const template = plan({ namingMode: 'template', namingTemplate: '{index}_{lang}_{original}' });
  assert.deepEqual(template.audioFiles.map(file => file.path), [
    '初遇_任务/1_cn_one.mp3', '初遇_任务/2_jp_two.mp3', '告别/3_cn_three.mp3',
  ]);
});

test('merged ZIP entries only include available audio and text languages', () => {
  const { audioFiles, textFiles } = plan({
    mergeMode: 'byLang', folderMode: 'both', subtitleMode: 'merged', subtitleFormat: 'full', exportDetailFiles: false,
  });
  assert.deepEqual(audioFiles.map(file => file.path), ['中文/merged/角色-中文-合并.mp3', '日文/merged/角色-日文-合并.mp3']);
  assert.deepEqual(textFiles, [
    { path: '中文/subtitles/subtitles_中文.txt', text: '[问候]\n你好\n\n[问候]\n再见\n' },
    { path: '日文/subtitles/subtitles_日文.txt', text: '[问候]\nまたね\n' },
  ]);
  assert.deepEqual(plan({ mergeMode: 'all' }, new Set(['en'])), { audioFiles: [], textFiles: [], clipCount: 0 });
});

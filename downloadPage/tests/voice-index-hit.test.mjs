import test from 'node:test';
import assert from 'node:assert/strict';
import { findVoiceIndexMatch, resolveVoiceIndexHit } from '../src/search/voice/voiceIndexTypes.ts';

const line = { category: '问候', cnText: '', jpText: 'こんにちは', enText: 'Hello there' };
const otherLine = { ...line, enText: 'Hello again' };
const hit = {
  sectionIndex: 1, sectionTitle: '对白', lineIndex: 1, line, matchField: 'enText', query: 'Hello',
};

test('subtitle hits identify the matching language or category without spanning fields', () => {
  assert.equal(findVoiceIndexMatch(line, 'hello'), 'enText');
  assert.equal(findVoiceIndexMatch(line, 'こんにちは'), 'jpText');
  assert.equal(findVoiceIndexMatch(line, '问候'), 'category');
  assert.equal(findVoiceIndexMatch(line, 'こんにちは hello'), undefined);
});

test('a moved chapter and row resolve by title and all indexed line content', () => {
  const sections = [
    { title: '新章节', lines: [] },
    { title: '别的章节', lines: [otherLine, line] },
    { title: '对白', lines: [otherLine, otherLine, { ...line, jpAudio: 'hello.mp3' }] },
  ];
  assert.deepEqual(resolveVoiceIndexHit(sections, hit), { sectionIndex: 2, lineIndex: 2 });
});

test('duplicate hits use nearest chapter, then nearest row, then page order', () => {
  const sections = [
    { title: '对白', lines: [line, otherLine, line] },
    { title: '插入章节', lines: [] },
    { title: '对白', lines: [otherLine, line] },
    { title: '对白', lines: [otherLine, line] },
  ];
  assert.deepEqual(resolveVoiceIndexHit(sections, { ...hit, sectionIndex: 0 }), { sectionIndex: 0, lineIndex: 0 });
  assert.deepEqual(resolveVoiceIndexHit(sections, hit), { sectionIndex: 2, lineIndex: 1 });
  sections[2].lines = [line, otherLine, line];
  assert.deepEqual(resolveVoiceIndexHit(sections, hit), { sectionIndex: 0, lineIndex: 0 });
});

test('a stale hit does not resolve to the old index or another row containing the query', () => {
  assert.equal(resolveVoiceIndexHit([
    { title: '别的章节', lines: [line] },
    { title: '对白', lines: [otherLine, otherLine] },
  ], hit), undefined);
});

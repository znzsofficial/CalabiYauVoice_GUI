import test from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

async function loadModule(entryPath) {
  const bundle = await build({
    entryPoints: [fileURLToPath(new URL(entryPath, import.meta.url))],
    bundle: true,
    write: false,
    format: 'esm',
    platform: 'browser',
  });
  return import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);
}

const {
  buildSearchQuery,
  categoryFilesCacheKey,
  clampDownloadConcurrency,
  normalizeCategoryTitle,
  normalizeSearchResult,
  paginationPages,
  resolveActiveNSParam,
  subcategoryErrorMessage,
} = await loadModule('../src/search/searchQueryHelpers.ts');

const {
  daysText,
  getSubgroupIcon,
  getWeaponOwnerDisplay,
  resolveBirthdayAvatar,
} = await loadModule('../src/nav/navCatalogMeta.ts');

test('searchQueryHelpers normalizes category titles and query prefixes', () => {
  assert.equal(normalizeCategoryTitle('  分类:角色_语音  '), 'Category:角色 语音');
  assert.equal(normalizeCategoryTitle('   '), '');
  assert.equal(buildSearchQuery('星绘', 'intitle:'), 'intitle:星绘');
  assert.equal(buildSearchQuery('intitle:星绘', 'insource:'), 'intitle:星绘');
  assert.equal(buildSearchQuery('insource:星绘', 'intitle:'), 'insource:星绘');
  assert.equal(buildSearchQuery('   ', 'intitle:'), '');
  assert.equal(categoryFilesCacheKey('Category:角色语音', true), 'audio:Category:角色语音');
  assert.equal(categoryFilesCacheKey('Category:立绘', false), 'all:Category:立绘');
});

test('searchQueryHelpers resolves namespaces, concurrency bounds, and pagination', () => {
  assert.equal(resolveActiveNSParam('default', []), '0');
  assert.equal(resolveActiveNSParam('images', []), '6');
  assert.equal(resolveActiveNSParam('voiceCategory', [0]), '14');
  assert.equal(resolveActiveNSParam('advanced', [6, 14]), '6|14');
  assert.equal(resolveActiveNSParam('advanced', []), '0');

  assert.equal(clampDownloadConcurrency(0), 1);
  assert.equal(clampDownloadConcurrency(99), 16);
  assert.equal(clampDownloadConcurrency(6.8), 6);
  assert.equal(clampDownloadConcurrency('bad'), 1);

  assert.deepEqual(paginationPages(1, 1), []);
  assert.deepEqual(paginationPages(1, 5), [1, 2, 3, '...', 5]);
  assert.deepEqual(paginationPages(5, 10), [1, '...', 3, 4, 5, 6, 7, '...', 10]);
  assert.deepEqual(paginationPages(9, 10), [1, '...', 7, 8, 9, 10]);
});

test('searchQueryHelpers normalizes search items and abort errors', () => {
  const item = normalizeSearchResult({
    title: '米雪儿·李',
    ns: 0,
    pageid: 42,
    size: 2048,
    wordcount: 300,
    snippet: 'test',
    timestamp: '2026-12-20T08:00:00Z',
  }, 2);
  assert.equal(item.nsName, '条目');
  assert.equal(item.dateStr, '2026-12-20');
  assert.equal(item.delay, '0.06s');
  assert.ok(item.url.endsWith(encodeURIComponent('米雪儿·李')));

  const abortErr = new DOMException('Aborted', 'AbortError');
  assert.equal(subcategoryErrorMessage(abortErr), '加载子分类超时，请稍后重试');
  assert.equal(subcategoryErrorMessage(abortErr, true), 'Subcategory request timed out');
  assert.equal(subcategoryErrorMessage(new Error('上游错误')), '上游错误');
});

test('navCatalogMeta maps weapon owners, icons, and birthday avatars', () => {
  assert.deepEqual(getWeaponOwnerDisplay('警探'), { name: '米雪儿', avatarKey: '米雪儿·李' });
  assert.deepEqual(getWeaponOwnerDisplay('静风'), { name: '通用', avatarKey: '' });
  assert.equal(getWeaponOwnerDisplay('未知武器'), null);

  assert.equal(getSubgroupIcon('爆破地图'), 'lucide:flame');
  assert.equal(getSubgroupIcon('猫娘的百宝箱'), 'lucide:box');
  assert.equal(getSubgroupIcon('其他未知分组'), 'lucide:folder-git-2');

  assert.equal(resolveBirthdayAvatar({ '米雪儿·李': 'https://a/1.png' }, '米雪儿'), 'https://a/1.png');
  assert.equal(resolveBirthdayAvatar({}, '明'), '');
  assert.equal(daysText(1), '1 day');
  assert.equal(daysText(3), '3 days');
});

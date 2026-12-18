import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { balanceAvatarIds, balanceAvatarSources } from '../src/balanceAvatars.ts';
import { balanceDelta, formatBalanceMetric, filterBalanceHeroes, parseBalanceHero, parseCompareSide } from '../src/balanceView.ts';

const hero = (id, name, winRate) => ({ id, heroName: name, winRate, selectRate: 10, kd: 1, damageAve: 200, score: 200 });
const placeholder = { winRate: 0, selectRate: 0, kd: 0, damageAve: 0, score: 0 };

test('search and position filtering preserve valid rows and stable numeric ordering', () => {
  const rows = [hero(3, '星绘', 51), hero(2, '白墨', 51), { id: 1, heroName: '旧角色', ...placeholder }];
  const meta = { 3: { code: '3', name: '星绘', position_code: 'support' } };
  assert.deepEqual(filterBalanceHeroes(rows, meta, '', '', 'winRate', true).map(x => x.id), [2, 3]);
  assert.deepEqual(filterBalanceHeroes(rows, meta, ' 星绘 ', 'support', 'winRate', false).map(x => x.id), [3]);
  assert.equal(filterBalanceHeroes(rows, meta, '不存在', '', 'winRate', true).length, 0);
  const alternate = name => name === '白墨' ? 'Bai Mo' : name;
  assert.deepEqual(filterBalanceHeroes(rows, meta, ' BAI-mo ', '', 'winRate', true, alternate), [rows[1]]);
  assert.deepEqual(filterBalanceHeroes(rows, meta, 'Bai Mo', 'support', 'winRate', true, alternate), []);
  assert.equal(rows[0].id, 3, 'does not mutate response');
});

test('partial rows retain real zeros and sort unavailable metrics last in either direction', () => {
  const rows = [
    { id: 1, kd: 1, winRate: null, selectRate: '', damageAve: false, score: Infinity },
    { id: 2, winRate: '0' },
    { id: 3, winRate: '52.5' },
    { id: 4, selectRate: 8 },
    { id: 5 },
    { id: 6, ...placeholder }
  ].map(parseBalanceHero);
  assert.deepEqual(rows[0], { id: 1, heroName: '', kd: 1 });
  assert.equal(formatBalanceMetric(rows[1].winRate, 'winRate'), '0.00%');
  assert.deepEqual(filterBalanceHeroes(rows, {}, '', '', 'winRate', false).map(row => row.id), [2, 3, 1, 4]);
  assert.deepEqual(filterBalanceHeroes(rows, {}, '', '', 'winRate', true).map(row => row.id), [3, 2, 1, 4]);
});

test('comparison accepts both upstream side shapes and drops only empty or complete all-zero rows', () => {
  const previous = parseCompareSide({ 1: { kd: 0 }, 2: { winRate: 0, kd: '1.25' }, 3: placeholder, 4: null });
  assert.deepEqual(previous, { 1: { kd: 0 }, 2: { winRate: 0, kd: 1.25 } });
  assert.deepEqual(parseCompareSide([{ id: 8, winRate: 0 }, { id: 3, ...placeholder }]), { 8: { winRate: 0 } });
  assert.equal(balanceDelta(1, previous[1].kd, 'kd'), '+1.00');
  assert.equal(balanceDelta(50, previous[1].winRate, 'winRate'), '');
});

test('comparisons use percentage points, do not invent missing values and round before checking sign', () => {
  assert.equal(balanceDelta(52.5, 50, 'winRate'), '+2.50 pp');
  assert.equal(balanceDelta(48, 50, 'winRate'), '−2.00 pp');
  assert.equal(balanceDelta(50, undefined, 'winRate'), '');
  assert.equal(balanceDelta(1.001, 1, 'kd'), '持平');
  assert.equal(formatBalanceMetric(undefined, 'score'), '—');
  assert.equal(formatBalanceMetric(NaN, 'winRate'), '—');
  assert.equal(formatBalanceMetric(0, 'kd'), '0.00');
  assert.equal(formatBalanceMetric(47.61, 'winRate'), '47.61%');
});

test('all known portraits are bundled as small WebP files; future characters use official URLs', () => {
  assert.equal(new Set(balanceAvatarIds).size, 24);
  for (const id of balanceAvatarIds) {
    const bytes = readFileSync(new URL(`../public/balance-avatars/${id}.webp`, import.meta.url));
    assert.equal(bytes.toString('ascii', 0, 4), 'RIFF');
    assert.equal(bytes.toString('ascii', 8, 12), 'WEBP');
    assert.ok(bytes.length < 20000, `portrait ${id} should stay optimized`);
    assert.deepEqual(balanceAvatarSources(id, 'https://official.example/avatar.png'), [`/balance-avatars/${id}.webp`, 'https://official.example/avatar.png']);
  }
  assert.deepEqual(balanceAvatarSources(999, 'https://official.example/new.png'), ['https://official.example/new.png']);
  assert.deepEqual(balanceAvatarSources(999), []);
  assert.deepEqual(balanceAvatarSources(999, 'javascript:alert(1)'), []);
});

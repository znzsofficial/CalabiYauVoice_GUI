import { englishName, normalizeTerm, gameTerm } from './i18n/glossary';
import terms from './i18n/data/glossary.json';
import type { Cell } from './csv';
import builds from './i18n/data/builds.json';
import { TITLE_ALIASES, SYNONYM_MAP } from './nav/searchAliases';

export type Metric = 'dps' | 'ttk210' | 'ttk230';
export const englishMetrics = { dps: 'DPS', ttk210: '210 HP TTK', ttk230: '230 HP TTK' };
export const metrics = { dps: 'DPS', ttk210: '210 血 TTK', ttk230: '230 血 TTK' };

export interface Weapon {
  name: string; state: string; meters: number[]; damage: number[]; ammo: number; rpm: number;
  dps: number[]; head: number; bonus: number | null;
  ttk210: number[]; ttk230: number[];
  head210: (number | null)[]; head230: (number | null)[];
  btk210: (number | null)[]; btk230: (number | null)[];
}
interface Ranking {
  weaponCount: number;
  weapons: {zh: string; en: string; target: string | null}[];
  ranges: Record<string, 'STANDARD' | 'HIP_FIRE_ONLY' | 'ADS_AND_SLUGS'>;
}
export interface WeaponTable {
  schema: number; stateCount: number; sampleCount: number; version: string; seasons: string; author: string; source: string;
  revision: number; notes: Record<string, string>; rows: Weapon[];
  ranking?: Ranking;
}
interface Reading { row: Weapon; i: number }
export interface Sample extends Reading { rank: number }

export function weaponKey(row: Weapon) {
  return row.name.length + ':' + row.name + row.state;
}

export const isBaseState = (state: string) => state === '无' || state === '无/多重射击';

export function englishBuild(state: string) {
  const labels: Record<string, string> = builds;
  return formatWeaponState(state).split(' + ').map(part => labels[part] ?? part).join(' + ');
}

export function formatWeaponState(state: string) {
  if (state === '无') return '基础';
  if (state === '无/多重射击') return '多重射击';
  return state.replace(/^无-/, '').replaceAll('-', ' + ');
}

export function statesForCharacter(table: WeaponTable, name: string) {
  return table.rows.filter(row => row.name === name);
}

export function distanceNotice(table: WeaponTable, distance: number, baseOnly: boolean, english = false): string | null {
  const coverage = table.ranking?.ranges[distance];
  if (!coverage || coverage === 'STANDARD') return null;
  if (english) {
    if (coverage === 'HIP_FIRE_ONLY') return `Only shotgun hip fire is recorded at ${distance} m.`;
    return baseOnly ? 'No shotgun hip fire at this range. Choose All builds for ADS choke and slugs.'
      : 'Shotgun data at this range only covers ADS choke and slugs.';
  }
  if (coverage === 'HIP_FIRE_ONLY') return distance + ' 米仅收录霰弹枪腰射数据。';
  return distance + (baseOnly
    ? ' 米没有霰弹枪腰射数据。切换到「含强化与技能」可查看开镜收束和独头弹。'
    : ' 米的霰弹枪只收录开镜收束和独头弹。');
}

export function sampleAt(row: Weapon, distance: number): Reading | null {
  const i = row.meters.indexOf(distance);
  return i < 0 ? null : {row, i};
}

export function nearestDistance(row: Weapon, distance: number) {
  return row.meters.reduce((best, m) => Math.abs(m - distance) < Math.abs(best - distance) ? m : best);
}

export const unionMeters = (a: Weapon, b: Weapon) => [...new Set([...a.meters, ...b.meters])].sort((x,y) => x-y);
export const deltaFrom = ({row,i}: Reading, baseline: number, metric: Metric) => row[metric][i] - baseline;
export const shotIntervalSec = (row: Weapon) => 60 / row.rpm;
export const magEmptySec = (row: Weapon) => 60 * (row.ammo - 1) / row.rpm;

// Local balance portrait IDs. 静风 is a weapon and has no corresponding portrait.
const avatarIds = new Map<string, number>([
  ['米雪儿',101], ['奥黛丽',105], ['玛德蕾娜',107], ['信',108], ['令',109], ['白墨',110],
  ['绯莎',112], ['芙拉薇娅',115], ['艾卡',119], ['珐格兰丝',120], ['忧雾',121], ['玛拉',122],
  ['蕾欧娜',123], ['千代',125], ['诺诺',126], ['拉薇',128], ['汐',130], ['伊薇特',131],
  ['明',132], ['梅瑞狄斯',133], ['星绘',146], ['加拉蒂亚',205]
]);
const canonical = (name: string) => name.replace('珐格兰斯', '珐格兰丝').split('·')[0];
export const resolveWeaponAvatarId = (name: string) => avatarIds.get(canonical(name)) ?? null;

function nameMatches(name: string, term: string) {
  const title = canonical(name);
  const aliases = Object.hasOwn(TITLE_ALIASES, title) ? TITLE_ALIASES[title] : [];
  const targets = Object.hasOwn(SYNONYM_MAP, term) ? SYNONYM_MAP[term] : [];
  return title.includes(term)
    || aliases.some(alias => alias.toLowerCase() === term)
    || targets.some(target => canonical(target) === title);
}

// null is an explicitly unlisted weapon; undefined allows free text and nickname search.
function rankingSource(table: WeaponTable, query: string): string | null | undefined {
  const entity = gameTerm(query);
  const key = normalizeTerm(query);
  const weapon = table.ranking?.weapons.find(w => w.zh === query.trim() || normalizeTerm(w.en) === key
    || (entity?.kind === 'weapon' && entity.zh === w.zh));
  if (weapon) return weapon.target;
  if (entity?.kind === 'weapon') return table.ranking ? null : entity.rankingTarget ?? null;
  return entity?.rankingName ?? entity?.zh;
}

function matchesWeapon(row: Weapon, query: string) {
  const term = query.trim().toLowerCase().replace('珐格兰斯', '珐格兰丝');
  const normalized = normalizeTerm(term);
  const display = formatWeaponState(row.state).toLowerCase();
  return !term || row.name.toLowerCase().includes(term) || row.state.toLowerCase().includes(term)
    || display.includes(term) || (term.includes('+') && display.replace(/\s/g, '').includes(term.replace(/\s/g, '')))
    || (!Object.hasOwn(builds, term) && nameMatches(row.name, term))
    || (normalized.length > 0 && (normalizeTerm(englishName(row.name)).includes(normalized)
      || normalizeTerm(englishBuild(row.state)).includes(normalized)));
}

export function isUnlistedWeapon(table: WeaponTable, query: string) {
  const term = query.trim().toLowerCase();
  const source = rankingSource(table, query);
  if (source === null) return true;
  if (source) return gameTerm(query)?.kind !== 'map' && !table.rows.some(row => row.name === source);
  return !!term && terms.some(t => t.kind === 'character' && nameMatches(t.zh, term)
    && !table.rows.some(row => row.name === (t.rankingName ?? t.zh)));
}

function validateRanking(table: WeaponTable, bases: Set<string>, previous?: Ranking) {
  const ranking = table.ranking;
  if (!('ranking' in table) && !previous) return;
  if (!ranking || !Array.isArray(ranking.weapons) || ranking.weaponCount !== ranking.weapons.length ||
      !ranking.ranges || typeof ranking.ranges !== 'object' || Array.isArray(ranking.ranges)) throw new Error('排行索引不完整');
  const keys = new Set<string>(), targets = new Set<string>(), weapons = new Set<string>();
  const rowKeys = new Map([...bases].map(name => [normalizeTerm(name), name] as const));
  if (rowKeys.size !== bases.size) throw new Error('排行名称冲突');
  for (const {zh, en, target} of ranking.weapons) {
    for (const name of [zh, en]) {
      const key = normalizeTerm(name);
      const entity = gameTerm(name);
      if (!key || name !== name.trim() || keys.has(key) || (entity && (entity.kind !== 'weapon' || entity.zh !== zh)) ||
          (rowKeys.has(key) && rowKeys.get(key) !== target)) throw new Error('武器名称冲突');
      keys.add(key);
    }
    weapons.add(zh);
    if (target === null) continue;
    if (!bases.has(target) || targets.has(target)) throw new Error('排行归属缺失或冲突');
    targets.add(target);
  }
  if (terms.some(t => t.kind === 'weapon' && !weapons.has(t.zh)) || previous?.weapons.some(w => !weapons.has(w.zh))) {
    throw new Error('武器索引缺失');
  }
  const meters = new Set(table.rows.flatMap(r => r.meters));
  if (Object.keys(ranking.ranges).length !== meters.size || [...meters].some(m =>
      !['STANDARD','HIP_FIRE_ONLY','ADS_AND_SLUGS'].includes(ranking.ranges[m]))) throw new Error('距离说明不完整');
}

export function parseWeaponTable(table: WeaponTable, minimum: number | WeaponTable = 1) {
  const minimumRevision = typeof minimum === 'number' ? minimum : minimum.revision;
  const nonNegative = (n: number) => Number.isSafeInteger(n) && n >= 0;
  if (table.schema !== 1 || !table.version?.trim() || !table.seasons?.trim() ||
      typeof table.author !== 'string' || typeof table.source !== 'string' || !table.notes ||
      typeof table.notes !== 'object' || Array.isArray(table.notes) || Object.values(table.notes).some(v => typeof v !== 'string') ||
      !Number.isSafeInteger(table.revision) || table.revision < minimumRevision ||
      !table.rows.length || table.rows.length !== table.stateCount ||
      table.rows.reduce((total,row) => total + row.meters.length, 0) !== table.sampleCount ||
      new Set(table.rows.map(weaponKey)).size !== table.rows.length ||
      !table.rows.every(r => typeof r.name === 'string' && r.name.trim() && typeof r.state === 'string' && r.state.trim() &&
        Number.isSafeInteger(r.ammo) && r.ammo > 0 && Number.isSafeInteger(r.rpm) && r.rpm > 0 &&
        nonNegative(r.head) && (r.bonus === null || nonNegative(r.bonus)) &&
        r.meters[0] === 10 && r.meters.every((m,i) => Number.isSafeInteger(m) && (!i || m > r.meters[i-1])) &&
        [r.damage,r.dps,r.ttk210,r.ttk230].every(a => a.length === r.meters.length && a.every(nonNegative)) &&
        [r.head210,r.head230].every(a => a.length === 2 && a.every(v => v === null || nonNegative(v))) &&
        [r.btk210,r.btk230].every(a => a.length === 3 && a.every(v => v === null || (nonNegative(v) && v > 0))))) {
    throw new Error('武器数据不完整');
  }
  const baseNames = table.rows.filter(r => isBaseState(r.state)).map(r => r.name);
  const uniqueBases = new Set(baseNames);
  if (uniqueBases.size !== baseNames.length || table.rows.some(r => !uniqueBases.has(r.name))) {
    throw new Error('武器基础状态缺失或重复');
  }
  validateRanking(table, uniqueBases, typeof minimum === 'number' ? undefined : minimum.ranking);
  return table;
}

export function rankWeapons(table: WeaponTable, metric: Metric, distance: number, base: boolean, query: string,
    direction: 'asc' | 'desc' = metric === 'dps' ? 'desc' : 'asc'): Sample[] {
  const samples: Reading[] = [];
  const source = rankingSource(table, query);
  for (const row of table.rows) {
    if (base && !isBaseState(row.state)) continue;
    const sample = sampleAt(row, distance);
    if (sample && (source === undefined ? matchesWeapon(row, query) : row.name === source)) samples.push(sample);
  }
  samples.sort((a,b) => (direction === 'desc' ? -1 : 1) * (a.row[metric][a.i] - b.row[metric][b.i]));
  let rank = 0;
  return samples.map((sample,index) => {
    const previous = samples[index - 1];
    if (!previous || previous.row[metric][previous.i] !== sample.row[metric][sample.i]) rank = index + 1;
    return {...sample,rank};
  });
}

export function weaponRows(table: WeaponTable, ranked?: {samples: Sample[]; metric: Metric}): Cell[][] {
  const samples: (Reading & { rank?: number })[] = ranked?.samples ?? table.rows.flatMap(row => row.meters.map((_, i) => ({row,i})));
  const header = ['版本','赛季','排行指标','排名','名称','状态','距离(m)','伤害','载弹','射速(RPM)','DPS',
    '210血身体TTK(ms)','230血身体TTK(ms)','爆头伤害','头伤强化伤害',
    '210血爆头TTK(ms)','210血头伤强化TTK(ms)','230血爆头TTK(ms)','230血头伤强化TTK(ms)',
    '210血身体BTK','210血爆头BTK','210血头伤强化BTK','230血身体BTK','230血爆头BTK','230血头伤强化BTK',
    '射击间隔(s)','清空时间(s)','备注','整理者','来源'];
  return [header, ...samples.map(({row:r,i,rank}) => [
    table.version, table.seasons, ranked && metrics[ranked.metric], rank,
    r.name, r.state, r.meters[i], r.damage[i], r.ammo, r.rpm, r.dps[i], r.ttk210[i], r.ttk230[i],
    ...(r.meters[i] === 10 ? [r.head, r.bonus, ...r.head210, ...r.head230, ...r.btk210, ...r.btk230] : Array(12).fill(null)),
    shotIntervalSec(r).toFixed(4), magEmptySec(r).toFixed(3),
    table.notes[r.name], table.author, table.source
  ])];
}

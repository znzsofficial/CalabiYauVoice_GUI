import { englishName, normalizeTerm, rankingSource } from './i18n/glossary';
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
export interface WeaponTable {
  schema: number; stateCount: number; sampleCount: number; version: string; seasons: string; author: string; source: string;
  revision: number; notes: Record<string, string>; rows: Weapon[];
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

export function distanceNotice(distance: number, baseOnly: boolean, english = false): string | null {
  if (english) {
    if (distance === 15 || distance === 25) return `Only shotgun hip fire is recorded at ${distance} m.`;
    if (distance !== 40 && distance !== 50) return null;
    return baseOnly ? 'No shotgun hip fire at this range. Choose All builds for ADS choke and slugs.'
      : 'Shotgun data at this range only covers ADS choke and slugs.';
  }
  if (distance === 15 || distance === 25) return distance + ' 米仅收录霰弹枪腰射数据，其余主武器按每 10 米统计。';
  if (distance !== 40 && distance !== 50) return null;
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

export function matchesWeapon(row: Weapon, query: string) {
  const source = rankingSource(query);
  if (source) return row.name === source;
  const term = query.trim().toLowerCase().replace('珐格兰斯', '珐格兰丝');
  const normalized = normalizeTerm(term);
  const display = formatWeaponState(row.state).toLowerCase();
  return !term || row.name.toLowerCase().includes(term) || row.state.toLowerCase().includes(term)
    || display.includes(term) || (term.includes('+') && display.replace(/\s/g, '').includes(term.replace(/\s/g, '')))
    || (!Object.hasOwn(builds, term) && nameMatches(row.name, term))
    || (normalized.length > 0 && (normalizeTerm(englishName(row.name)).includes(normalized)
      || normalizeTerm(englishBuild(row.state)).includes(normalized)));
}

export function isUnlistedWeapon(query: string) {
  const term = query.trim().toLowerCase();
  const source = rankingSource(query);
  if (source) return ['心夏', '香奈美', '空境', '谢幕曲'].includes(source);
  return !!term && ['心夏', '香奈美'].some(name => nameMatches(name, term));
}

export function parseWeaponTable(table: WeaponTable, minimumRevision = 1) {
  const nonNegative = (n: number) => Number.isSafeInteger(n) && n >= 0;
  if (table.schema !== 1 || !table.version?.trim() || !table.seasons?.trim() ||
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
  return table;
}

export function rankWeapons(table: WeaponTable, metric: Metric, distance: number, base: boolean, query: string,
    direction: 'asc' | 'desc' = metric === 'dps' ? 'desc' : 'asc'): Sample[] {
  const samples: Reading[] = [];
  for (const row of table.rows) {
    if (base && !isBaseState(row.state)) continue;
    const sample = sampleAt(row, distance);
    if (sample && matchesWeapon(row, query)) samples.push(sample);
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

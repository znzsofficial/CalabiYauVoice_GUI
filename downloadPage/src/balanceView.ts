export type SortField = 'winRate' | 'selectRate' | 'kd' | 'damageAve' | 'score';
type BalanceStats = Partial<Record<SortField, number>>;
type RawBalanceStats = Partial<Record<SortField, unknown>>;
export type BalanceHero = BalanceStats & { id: number; heroName: string };
export type RawBalanceHero = RawBalanceStats & { id?: number | string; heroName?: string };
export type RawCompareSide = Record<string, RawBalanceStats | null> | (RawBalanceHero | null)[];
export type BalanceOption = { code: string; name: string; character_code?: string; character_image?: string; imageUrl?: string; position_code?: string; positionCode?: string; position_name?: string };
export type BalanceSide = 'attackers' | 'defenders';
export type BalanceStatus = 'idle' | 'loading' | 'ready' | 'error';
export type BalanceSettings = { modes: BalanceOption[]; maps: BalanceOption[]; ranks: BalanceOption[]; seasons: BalanceOption[]; positions: BalanceOption[]; characters: BalanceOption[] };
export type BalanceResult = Record<BalanceSide, BalanceHero[]>;
type CompareSide = Record<string, BalanceStats>;
export type CompareData = Record<BalanceSide, CompareSide>;

export const balanceMetrics: { field: SortField; label: string }[] = [
  { field: 'winRate', label: '胜率' }, { field: 'selectRate', label: '选取率' },
  { field: 'kd', label: 'K/D' }, { field: 'damageAve', label: '回合均伤' }, { field: 'score', label: '表现分' }
];

function isMetricValue(value: number | undefined): value is number {
  return Number.isFinite(value);
}

function parseBalanceStats(raw: RawBalanceStats | null): BalanceStats {
  const stats: BalanceStats = {};
  for (const { field } of balanceMetrics) {
    const value = raw?.[field];
    if (typeof value !== 'number' && (typeof value !== 'string' || !value.trim())) continue;
    const numeric = Number(value);
    if (isMetricValue(numeric)) stats[field] = numeric;
  }
  return stats;
}

export function parseBalanceHero(raw: RawBalanceHero): BalanceHero {
  return { id: Number(raw.id ?? 0), heroName: raw.heroName || '', ...parseBalanceStats(raw) };
}

export function hasBalanceStats(stats: BalanceStats): boolean {
  // Only a complete, explicitly all-zero row is the upstream no-match placeholder.
  return balanceMetrics.some(({ field }) => isMetricValue(stats[field])) &&
    !balanceMetrics.every(({ field }) => stats[field] === 0);
}

export function parseCompareSide(side?: RawCompareSide | null): CompareSide {
  const rows = Array.isArray(side)
    ? side.flatMap(hero => hero?.id == null ? [] : [[String(Number(hero.id)), hero] as const])
    : Object.entries(side ?? {});
  return Object.fromEntries(rows
    .map(([id, raw]) => [id, parseBalanceStats(raw)] as const)
    .filter(([, stats]) => hasBalanceStats(stats)));
}

export function formatBalanceMetric(value: number | undefined, field: SortField): string {
  if (!isMetricValue(value)) return '—';
  if (field === 'winRate' || field === 'selectRate') return `${value.toFixed(2)}%`;
  return value.toFixed(field === 'kd' ? 2 : 1);
}

export function balanceDelta(current: number | undefined, previous: number | undefined, field: SortField): string {
  if (!isMetricValue(current) || !isMetricValue(previous)) return '';
  const precision = field === 'damageAve' || field === 'score' ? 1 : 2;
  const difference = Number((current - previous).toFixed(precision));
  if (difference === 0) return '持平';
  return `${difference > 0 ? '+' : '−'}${Math.abs(difference).toFixed(precision)}${field === 'winRate' || field === 'selectRate' ? ' pp' : ''}`;
}

export function filterBalanceHeroes(
  heroes: BalanceHero[], characters: Record<number, BalanceOption>, query: string,
  position: string, field: SortField, descending: boolean
): BalanceHero[] {
  const search = query.trim().toLocaleLowerCase();
  return heroes.filter(hero => {
    const meta = characters[hero.id];
    return hasBalanceStats(hero) && (!search || hero.heroName.toLocaleLowerCase().includes(search)) &&
      (!position || (meta?.position_code || meta?.positionCode) === position);
  }).sort((a, b) => {
    const left = a[field];
    const right = b[field];
    if (!isMetricValue(left)) return isMetricValue(right) ? 1 : a.id - b.id;
    if (!isMetricValue(right)) return -1;
    return (descending ? right - left : left - right) || a.id - b.id;
  });
}

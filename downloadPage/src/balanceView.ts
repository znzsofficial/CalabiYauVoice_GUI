export type SortField = 'winRate' | 'selectRate' | 'kd' | 'damageAve' | 'score';
type BalanceStats = Partial<Record<SortField, number>>;
export type BalanceHero = BalanceStats & { id: number; heroName: string };
export type BalanceOption = { code: string; name: string; character_image?: string; imageUrl?: string; position_code?: string; positionCode?: string };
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

export function isBalanceRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function parseBalanceStats(raw: Record<string, unknown>): BalanceStats {
  const stats: BalanceStats = {};
  for (const { field } of balanceMetrics) {
    const value = raw[field];
    if (typeof value !== 'number' && (typeof value !== 'string' || !value.trim())) continue;
    const numeric = Number(value);
    if (isMetricValue(numeric)) stats[field] = numeric;
  }
  return stats;
}

function heroId(value: unknown): number {
  const id = typeof value === 'string' && /^\d+$/.test(value) ? Number(value) : value;
  if (typeof id !== 'number' || !Number.isSafeInteger(id) || id <= 0) throw new Error('返回数据格式异常');
  return id;
}

export function parseBalanceHero(raw: unknown): BalanceHero {
  if (!isBalanceRecord(raw) || (raw.heroName != null && typeof raw.heroName !== 'string')) throw new Error('返回数据格式异常');
  return { id: heroId(raw.id), heroName: raw.heroName ?? '', ...parseBalanceStats(raw) };
}

export function hasBalanceStats(stats: BalanceStats): boolean {
  // Only a complete, explicitly all-zero row is the upstream no-match placeholder.
  return balanceMetrics.some(({ field }) => isMetricValue(stats[field])) &&
    !balanceMetrics.every(({ field }) => stats[field] === 0);
}

export function parseCompareSide(side?: unknown): CompareSide {
  if (side == null) return {};
  if (!Array.isArray(side) && !isBalanceRecord(side)) throw new Error('返回数据格式异常');
  const rows = new Map<number, BalanceStats>();
  for (const [key, raw] of Array.isArray(side) ? side.map(value => [null, value] as const) : Object.entries(side)) {
    if (raw === null) continue;
    if (!isBalanceRecord(raw)) throw new Error('返回数据格式异常');
    const id = heroId(key ?? raw.id);
    if ((key !== null && raw.id != null && heroId(raw.id) !== id) || rows.has(id)) throw new Error('返回数据格式异常');
    rows.set(id, parseBalanceStats(raw));
  }
  return Object.fromEntries([...rows].filter(([, stats]) => hasBalanceStats(stats)));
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
  position: string, field: SortField, descending: boolean,
  alternateName?: (name: string) => string
): BalanceHero[] {
  const search = query.trim().toLowerCase();
  const compact = search.replace(/[\s_-]/g, '');
  return heroes.filter(hero => {
    const meta = characters[hero.id];
    return hasBalanceStats(hero) && (!search || hero.heroName.toLowerCase().includes(search) ||
      (!!compact && alternateName?.(hero.heroName).toLowerCase().replace(/[\s_-]/g, '').includes(compact))) &&
      (!position || (meta?.position_code || meta?.positionCode) === position);
  }).sort((a, b) => {
    const left = a[field];
    const right = b[field];
    if (!isMetricValue(left)) return isMetricValue(right) ? 1 : a.id - b.id;
    if (!isMetricValue(right)) return -1;
    return (descending ? right - left : left - right) || a.id - b.id;
  });
}

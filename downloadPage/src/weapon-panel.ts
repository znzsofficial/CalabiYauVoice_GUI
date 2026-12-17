import { magEmptySec, shotIntervalSec, type Metric, type Weapon } from './weaponStats';

export const specs = [
  { label: '射速', unit: '发/分', read: (row: Weapon) => row.rpm, decimals: 0, better: 1 },
  { label: '弹匣容量', unit: '发', read: (row: Weapon) => row.ammo, decimals: 0, better: 1 },
  { label: '射击间隔', unit: '秒', read: shotIntervalSec, decimals: 4, better: -1 },
  { label: '清空弹匣', unit: '秒', read: magEmptySec, decimals: 3, better: 0 }
];

export function resultText(value: number | undefined, metric: Metric): string {
  if (value == null) return '—';
  if (metric === 'dps') return value + ' DPS';
  return value === 0 ? '瞬杀' : value + ' ms';
}

export function gapText(gap: number | null, metric: Metric): string {
  if (gap === null) return '—';
  if (gap === 0) return '相同';
  if (metric === 'dps') return (gap > 0 ? '高 ' : '低 ') + Math.abs(gap) + ' DPS';
  return (gap < 0 ? '快 ' : '慢 ') + Math.abs(gap) + ' ms';
}

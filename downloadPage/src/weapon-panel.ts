import { derived } from 'svelte/store';
import { english, t } from './i18n/locale';
import { magEmptySec, shotIntervalSec, type Metric, type Weapon } from './weaponStats';

export const specs = [
  { label: 'rate', unit: 'rateUnit', read: (row: Weapon) => row.rpm, decimals: 0, better: 1 },
  { label: 'magazine', unit: 'rounds', read: (row: Weapon) => row.ammo, decimals: 0, better: 1 },
  { label: 'interval', unit: 'seconds', read: shotIntervalSec, decimals: 4, better: -1 },
  { label: 'emptyTime', unit: 'seconds', read: magEmptySec, decimals: 3, better: 0 }
] as const;

export const weaponText = derived([english, t], ([en, message]) => ({
  range: (m: number) => en ? `${m} m` : `${m} 米`,
  agent: (slot: string) => en ? `Agent ${slot}` : `${slot} 角色`,
  state: (slot: string) => en ? `Build ${slot}` : `${slot} 状态`,
  shots: (n: number) => en ? `${n} ${n === 1 ? 'shot' : 'shots'}` : `${n} 发`,
  details: (name: string) => en ? `${name} weapon stats` : `${name}武器详情`,
  builds: (m: number) => en ? `Builds at ${m} m` : `状态对照（${m} 米）`,
  hits: (name: string) => en ? `${name} damage, TTK and shots to kill at 10 m` : `${name} 10 米命中伤害、击杀时间和所需弹数`,
  atRange: (m: number, damage: number, value: string) => en
    ? `Rankings at ${m} m, ${damage} damage, ${value}`
    : `查看 ${m} 米排行，伤害 ${damage}，${value}`,
  count: (n: number) => en ? `${n} ${n === 1 ? 'result' : 'results'}` : `共 ${n} 条`,
  noBaseline: (m: number) => en ? `No data at ${m} m. Comparing with first place.` : `${m} 米无数据，暂与榜首比较`,
  back: (m: number) => en ? `Back to ${m} m` : `切回 ${m} 米`,
  show: (m: number) => en ? `View ${m} m` : `查看 ${m} 米数据`,
  result(value: number | undefined, metric: Metric) {
    if (value == null) return '—';
    if (metric === 'dps') return value + ' DPS';
    return value === 0 ? message('instant') : value + ' ms';
  },
  gap(value: number | null, metric: Metric) {
    if (value === null) return '—';
    if (value === 0) return message('compareEqual');
    const dps = metric === 'dps';
    const direction = dps ? (value > 0 ? 'higher' : 'lower') : (value < 0 ? 'faster' : 'slower');
    return `${message(direction)} ${Math.abs(value)} ${dps ? 'DPS' : 'ms'}`;
  }
}));

import { getAvatarAsset, type CharacterCandidate } from './avatars';
import { BIRTHDAY_MAP, getDaysUntilBirthday, type CharacterBirthday } from './birthdays';
import { getGameAsset } from './gameAssets';
import type { NavMediaAsset } from './media';
import type { NavItem } from './sidebar';
import { isFilterToolsGroup } from './toolboxes';

export const MONTH_NAMES_EN = 'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'.split(' ');

export function daysText(days: number): string {
  return `${days} day${days === 1 ? '' : 's'}`;
}

export function resolveBirthdayAvatar(avatarMap: Record<string, string>, name: string): string {
  return (
    avatarMap[name] ||
    avatarMap[`${name}·李`] ||
    avatarMap[`${name}·格罗夫`] ||
    avatarMap[`${name}·利里`] ||
    ''
  );
}

export function getCharacterBirthdayInfo(
  charName: string
): { birthday: CharacterBirthday; days: number; isToday: boolean } | null {
  const b = BIRTHDAY_MAP[charName] || BIRTHDAY_MAP[charName.split('·')[0]];
  if (!b) return null;
  const days = getDaysUntilBirthday(b);
  return { birthday: b, days, isToday: days === 0 };
}

export function handleModalTrap(e: KeyboardEvent): void {
  if (e.key !== 'Tab') return;
  const modalEl = e.currentTarget as HTMLElement | null;
  if (!modalEl) return;
  const focusables = modalEl.querySelectorAll<HTMLElement>(
    'button:not([disabled]), [href], input:not([disabled]), [tabindex]:not([tabindex="-1"])'
  );
  if (focusables.length === 0) return;
  const first = focusables[0];
  const last = focusables[focusables.length - 1];
  if (e.shiftKey) {
    if (document.activeElement === first) {
      e.preventDefault();
      last.focus();
    }
  } else if (document.activeElement === last) {
    e.preventDefault();
    first.focus();
  }
}

// 游戏内 4 大阵营主题配置（仅保留阵营识别色与状态色）
export const factionThemes: Record<string, { color: string; badge: string; icon: string; slogan: string }> = {
  '欧泊': { color: 'var(--faction-opal)', badge: '欧泊阵营', icon: 'lucide:shield', slogan: '维护治安的官方秩序防卫军' },
  '剪刀手': { color: 'var(--faction-scissors)', badge: '剪刀手阵营', icon: 'lucide:scissors', slogan: '追求平权的超弦同盟' },
  '乌尔比诺': { color: 'var(--faction-urbino)', badge: '乌尔比诺商会', icon: 'lucide:crown', slogan: '掌控巴布洛核心科技的商业财阀' },
  '晶源体': { color: 'var(--faction-crystalline)', badge: '晶源感染生物', icon: 'lucide:biohazard', slogan: '生化感染模式中的母体与变异体' }
};

// 专属主武器与使用者对应表（根据 Wiki 权威 SMW 数据）
export const PRIMARY_WEAPON_OWNERS: Record<string, string> = {
  '北极星': '星绘',
  '警探': '米雪儿·李',
  '卫冕': '奥黛丽·格罗夫',
  '夜镰': '玛拉',
  '审判官': '信',
  '幻霜': '伊薇特',
  '彩绘': '玛德蕾娜·利里',
  '影袭': '拉薇',
  '枫鸣': '千代',
  '校准仪': '蕾欧娜',
  '欺诈师': '加拉蒂亚·利里',
  '潮音': '汐',
  '独舞': '芙拉薇娅',
  '破晓': '令',
  '空境': '心夏',
  '绝对执行': '忧雾',
  '绽放': '珐格兰丝',
  '自由意志': '白墨',
  '谢幕曲': '香奈美',
  '逆焰': '明',
  '隼': '梅瑞狄斯',
  '雨晦': '诺诺',
  '鸣火': '艾卡',
  '齿锋': '绯莎',
  '静风': '通用',
  '伏闪': '通用'
};

export function getWeaponOwnerDisplay(weaponName: string): { name: string; avatarKey: string } | null {
  const full = PRIMARY_WEAPON_OWNERS[weaponName];
  if (!full) return null;
  if (full === '通用') return { name: full, avatarKey: '' };
  return { name: full.split('·')[0], avatarKey: full };
}

export function getGroupMedia(section: string, children: NavItem[], characters: CharacterCandidate[]): NavMediaAsset[] {
  if (section !== '武器' && section !== '地图') return [];

  const kind = section === '武器' ? 'weapons' : 'maps';
  const assets: NavMediaAsset[] = [];
  const ownerNames = new Set<string>();
  for (const child of children) {
    if (!child.url?.startsWith('https://wiki.biligame.com/klbq/') || child.children.length > 0) continue;
    assets.push(getGameAsset(kind, child.title));
    const owner = kind === 'weapons' ? getWeaponOwnerDisplay(child.title) : null;
    if (owner?.avatarKey) {
      ownerNames.add(owner.avatarKey);
      ownerNames.add(owner.name);
    }
  }
  assets.push(...characters.filter(item => ownerNames.has(item.title)).map(getAvatarAsset));
  return assets;
}

export function getSubgroupIcon(title: string): string {
  if (title === '弦溯战线模式') return 'lucide:compass';
  if (title.includes('步枪') || title.includes('狙击') || title.includes('枪')) return 'lucide:crosshair';
  if (title.includes('近战') || title.includes('刀')) return 'lucide:sword';
  if (title.includes('战术') || title.includes('道具') || title.includes('雷')) return 'lucide:bomb';
  if (title.includes('爆破')) return 'lucide:flame';
  if (title.includes('乱斗') || title.includes('冲突')) return 'lucide:swords';
  if (title.includes('团竞') || title.includes('推进')) return 'lucide:flag';
  if (title.includes('感染')) return 'lucide:biohazard';
  if (title.includes('争夺')) return 'lucide:target';
  if (title.includes('筛选') || title.includes('表')) return 'lucide:filter';
  if (title.includes('链接') || title.includes('官网')) return 'lucide:link-2';
  if (title.includes('宝箱') || title.includes('工具') || title.includes('模拟器')) return 'lucide:box';
  if (title.includes('移动端')) return 'lucide:smartphone';
  if (title.includes('培养') || title.includes('誓约') || title.includes('印迹')) return 'lucide:heart';
  if (title.includes('账号') || title.includes('好友') || title.includes('成就')) return 'lucide:user';
  if (title.includes('分享') || title.includes('卡组')) return 'lucide:share-2';
  if (title.includes('延伸') || title.includes('BGM') || title.includes('壁纸') || title.includes('表情')) return 'lucide:sparkles';
  if (title.includes('随笔') || title.includes('梗') || title.includes('Tips')) return 'lucide:book-open';
  if (title.includes('装饰') || title.includes('基板') || title.includes('勋章') || title.includes('外观')) return 'lucide:gem';
  if (title.includes('赛事') || title.includes('杯')) return 'lucide:trophy';
  return 'lucide:folder-git-2';
}

export const sectionThemes: Record<string, { icon: string; tag: string }> = {
  '首页': { icon: 'lucide:compass', tag: '门户与常用' },
  '角色': { icon: 'lucide:users', tag: '超弦体与阵营' },
  '武器': { icon: 'lucide:crosshair', tag: '枪械与战术' },
  '地图': { icon: 'lucide:map', tag: '对战场景' },
  '玩法': { icon: 'lucide:gamepad-2', tag: '模式与系统' },
  '其他': { icon: 'lucide:sparkles', tag: '社区与资料' }
};

export function getPortalSub(title: string): string {
  if (title === '首页') return '官方百科主站';
  if (title === '往期公告') return '版本维护更新';
  if (title === '往期活动') return '限时主题归档';
  if (title === '投稿作品') return '同人创作者馆';
  if (title === 'WIKI反馈版') return '勘误纠错反馈';
  return '官方直达';
}

export function getCollectionIcon(title: string): string {
  if (title === '猫娘的百宝箱') return 'lucide:box';
  if (title === '常用链接') return 'lucide:globe';
  if (isFilterToolsGroup(title)) return 'lucide:filter';
  return 'lucide:layers';
}

export function getCollectionDesc(title: string): string {
  if (title === '猫娘的百宝箱') return 'GuGuTalk、卡牌生成器、重构模拟等 8 款同人工具';
  if (title === '常用链接') return 'PC国服/国际服官网、移动端预约与官方B站';
  if (isFilterToolsGroup(title)) return '时装、武器外观、晶源感染卡牌与弦溯图鉴';
  return '分类快捷合集';
}

export interface QuickShortcut {
  title: string;
  desc: string;
  url: string;
  icon: string;
}

// 高频直达快捷条（已去重，不再与首页 3 张分类合集卡重复）
export const quickShortcuts: QuickShortcut[] = [
  {
    title: '角色时装投票',
    desc: '超弦体时装人气投票与排行榜',
    url: 'https://wiki.biligame.com/klbq/%E8%A7%92%E8%89%B2%E6%97%B6%E8%A3%85%E6%8A%95%E7%A5%A8',
    icon: 'lucide:heart-handshake'
  },
  {
    title: '主武器理论数据表',
    desc: '全武器伤害、射速与衰减倍率比对',
    url: 'https://wiki.biligame.com/klbq/%E4%B8%BB%E6%AD%A6%E5%99%A8%E7%90%86%E8%AE%BA%E6%95%B0%E6%8D%AE%E8%A1%A8',
    icon: 'lucide:file-bar-chart'
  },
  {
    title: '对战地图一览',
    desc: '爆破、乱斗、团竞等全模式作战场景',
    url: 'https://wiki.biligame.com/klbq/%E5%9C%B0%E5%9B%BE',
    icon: 'lucide:map-pin'
  },
  {
    title: '福利兑换码',
    desc: '官方最新晶核、基板与礼包兑换码',
    url: 'https://wiki.biligame.com/klbq/%E5%85%91%E6%8D%A2%E7%A0%81',
    icon: 'lucide:gift'
  },
  {
    title: '武器外观筛选',
    desc: '各枪械金色/紫色皮肤展示图鉴',
    url: 'https://wiki.biligame.com/klbq/%E6%AD%A6%E5%99%A8%E5%A4%96%E8%A7%82%E7%AD%9B%E9%80%89',
    icon: 'lucide:palette'
  }
];

export const quickSearchTags = [
  '角色时装投票',
  '星绘',
  '奥黛丽',
  '北极星',
  '主武器理论数据表',
  '爆破模式',
  '兑换码',
  '壁纸',
  '生化卡牌生成器'
];

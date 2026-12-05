import type { NavMediaAsset } from './media';

/** The caller supplies article leaves from the Wiki's weapon and map groups. */
export function getGameAsset(kind: 'weapons' | 'maps', title: string): NavMediaAsset {
  const files = kind === 'weapons' ? [`${title}-weapon.png`, `武器-${title}.png`]
    : [`地图-${title}.png`, `地图-${title}.jpg`, `${title}.png`];
  return { kind, title, files };
}

// 常见未配备图片词条的语义图标字典
export const ITEM_ICON_MAP: Record<string, string> = {
  // 首页
  '首页': 'lucide:home',
  '投稿作品': 'lucide:clapperboard',
  '往期活动': 'lucide:calendar-range',
  '往期公告': 'lucide:megaphone',
  'WIKI反馈版': 'lucide:message-square-warning',

  // 角色系统
  '角色筛选': 'lucide:filter',
  '角色时装投票': 'lucide:heart-handshake',
  '角色阵营': 'lucide:shield',
  '超弦体定位': 'lucide:crosshair',
  '超弦体设定': 'lucide:book-open',
  '角色平衡数据': 'lucide:chart-bar',
  '角色平衡数据变化趋势': 'lucide:trending-up',
  '宣传车': 'lucide:truck',
  '官博娘': 'lucide:tv-2',
  '卡璐酱': 'lucide:sparkles',

  // 武器直达
  '武器筛选': 'lucide:filter',
  '主武器理论数据表': 'lucide:file-bar-chart',

  // 地图直达
  '地图一览': 'lucide:map-pin',

  // 玩法与系统
  '战斗模式': 'lucide:swords',
  '弦化': 'lucide:fold-horizontal',
  '弦能增幅网络': 'lucide:network',
  '特别行动': 'lucide:shield-alert',
  '晶源战备': 'lucide:backpack',
  '赫尔墨斯': 'lucide:orbit',
  '赛事系统': 'lucide:trophy',
  '誓约': 'lucide:heart',
  '印迹': 'lucide:fingerprint',
  '超弦体天赋': 'lucide:sparkles',
  '超弦推进模式': 'lucide:flag',
  '载具外观': 'lucide:car',
  '头像框': 'lucide:circle-dot',
  '玩家等级': 'lucide:award',
  '好友': 'lucide:user-plus',
  '信用分': 'lucide:badge-check',
  '成就': 'lucide:medal',
  '晶源感染卡组分享': 'lucide:share-2',
  '自定义玩法共享': 'lucide:sliders',

  // 其他
  '剧情故事': 'lucide:book-marked',
  '游戏历史': 'lucide:history',
  '官方视频': 'lucide:video',
  'WIKI大事记': 'lucide:scroll',
  'BGM': 'lucide:music',
  '壁纸': 'lucide:image',
  '表情包': 'lucide:smile',
  '四格漫画': 'lucide:book-image',
  '联动': 'lucide:handshake',
  '相关周边': 'lucide:shopping-bag',
  '兑换码': 'lucide:gift',
  '喵言喵语': 'lucide:paw-print',
  '梗百科': 'lucide:laugh',
  '游戏Tips': 'lucide:lightbulb',
  '人气投票': 'lucide:flame',
  '基板': 'lucide:rectangle-horizontal',
  '封装': 'lucide:box',
  '勋章': 'lucide:medal',
  '喷漆': 'lucide:spray-can',
  '聊天气泡': 'lucide:message-square',
  '头套': 'lucide:smile',
  '超弦体动作': 'lucide:activity',
  '休息室手办': 'lucide:toy-brick',
  '房间外观': 'lucide:bed',
  '个性名片': 'lucide:id-card',
  '星弦杯': 'lucide:star',
  '高校赛': 'lucide:graduation-cap',
  '魔卡杯': 'lucide:trophy'
};

export function getItemIcon(title: string): string {
  if (ITEM_ICON_MAP[title]) return ITEM_ICON_MAP[title];
  for (const [key, icon] of Object.entries(ITEM_ICON_MAP)) {
    if (title.includes(key) || key.includes(title)) return icon;
  }
  return 'lucide:file-text';
}

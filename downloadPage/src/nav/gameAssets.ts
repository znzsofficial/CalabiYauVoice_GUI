import type { NavMediaAsset } from './media';

const WEAPON_NAMES = new Set([
  '北极星', '警探', '卫冕', '夜镰', '审判官', '幻霜', '彩绘', '影袭', '枫鸣', '校准仪',
  '欺诈师', '潮音', '独舞', '破晓', '空境', '绝对执行', '绽放', '自由意志', '谢幕曲',
  '逆焰', '隼', '雨晦', '鸣火', '齿锋', '静风',
  '忍锋', '战镰', '大剑',
  '小蜜蜂', '焚焰者', '雪鸮', '重焰',
  '破片手雷', '治疗雷', '风场雷', '减速雷', '闪光弹', '烟雾弹', '拦截者', '警报器', '雪球', '防弹屏障'
]);

const MAP_NAMES = new Set([
  '404基地', '88区', '风曳镇', '欧拉港口', '空间实验室', '柯西街区', '科斯迷特', '奥卡努斯', '莱布伦城',
  '2号仓库', '花明弓道馆', '鹿鹿潮玩区', '水下发电厂', '莱特园区', '码头小镇',
  '离境区', '亚克萨工厂', '簌雪东区', '泰芙绿洲', '厄瑞洞窟', '熔岩工厂',
  '洛希街区', '迦纳古城', '极地研究所', '欧拉夜港', '猩红废墟', '虚空残岸', '狄拉克矿区'
]);

export function getGameAsset(kind: 'weapons' | 'maps', title: string): NavMediaAsset | null {
  if (kind === 'weapons' && WEAPON_NAMES.has(title)) {
    return { kind, title, files: [`${title}-weapon.png`, `武器-${title}.png`] };
  }
  if (kind === 'maps' && MAP_NAMES.has(title)) {
    return { kind, title, files: [`地图-${title}.png`, `地图-${title}.jpg`, `${title}.png`] };
  }
  return null;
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

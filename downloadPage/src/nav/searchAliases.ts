import { names } from '../i18n/glossary';

/**
 * Wiki 导航与搜索别名 / 模糊近义词映射字典
 * 100% 权威对照 BWiki SMW 数据模型与官方原型代码表
 */

// 别名关键词 -> 目标词条或相关页面名称映射
export const SYNONYM_MAP: Record<string, string[]> = {
  // ── 核心检索词 ──
  '生化': ['晶源感染', '晶源感染模式', 'PC端晶源感染卡牌', '移动端晶源感染卡牌', '生化卡牌生成器', '晶源感染卡组分享', '晶源体'],
  '感染': ['晶源感染', '晶源感染模式', 'PC端晶源感染卡牌', '移动端晶源感染卡牌', '生化卡牌生成器', '晶源感染卡组分享'],
  '小绘': ['星绘'],
  '小灰': ['星绘'],
  '糖猫': ['米雪儿·李', '米雪儿'],
  '猫娘': ['米雪儿·李', '米雪儿', '猫娘的百宝箱'],
  '猫猫': ['米雪儿·李', '米雪儿'],
  '天赋': ['PC端晶源感染卡牌', '移动端晶源感染卡牌', '超弦体天赋'],
  '皮肤': ['角色时装筛选', '武器外观筛选', '角色时装投票', '载具外观', '房间外观'],
  '外观': ['角色时装筛选', '武器外观筛选', '角色时装投票', '载具外观', '房间外观'],
  '时装': ['角色时装筛选', '角色时装投票'],
  '衣服': ['角色时装筛选', '角色时装投票'],
  '服装': ['角色时装筛选', '角色时装投票'],
  '枪皮': ['武器外观筛选'],

  // ── 角色社区昵称 / 简称 ──
  '大小姐': ['奥黛丽·格罗夫', '奥黛丽'],
  '富婆': ['奥黛丽·格罗夫', '奥黛丽'],
  '画家': ['玛德蕾娜·利里', '玛德蕾娜'],
  '画妹': ['玛德蕾娜·利里', '玛德蕾娜'],
  '大画家': ['加拉蒂亚·利里', '加拉蒂亚'],
  '加拉': ['加拉蒂亚·利里', '加拉蒂亚'],
  '夏夏': ['心夏'],
  '奶妈': ['心夏', '星绘', '珐格兰丝'],
  '医生': ['心夏'],
  '妈妈': ['心夏'],
  '熊妹': ['伊薇特'],
  '小熊': ['伊薇特'],
  '蝴蝶': ['芙拉薇娅'],
  '毒雾': ['忧雾'],
  '蜗蜗': ['忧雾'],
  '蜗牛': ['忧雾'],
  '土木': ['蕾欧娜'],
  '狐狸': ['千代'],
  '牢明': ['明'],
  '透视': ['拉薇'],
  '沙猫': ['梅瑞狄斯'],
  '沙狗': ['梅瑞狄斯'],
  '令哥': ['令'],
  '光墙': ['令'],
  '问了吗': ['令'],
  '歌姬': ['香奈美'],
  '偶像': ['香奈美'],
  'JK': ['艾卡'],
  '香水': ['珐格兰丝'],
  '调香': ['珐格兰丝'],
  '灵魂': ['玛拉'],
  '魂魄': ['玛拉'],
  '大狗': ['诺诺'],
  '鲷鱼烧': ['绯莎'],
  '钢板': ['绯莎', '心夏'],
  '小狗': ['汐'],
  '狗妹': ['汐'],
  '母体': ['莉莉丝'],
  '女皇': ['莉莉丝'],
  '眼位': ['信'],
  '守望者': ['信'],

  // ── 角色专属枪械快速检索 (查某角色枪时直达对应武器) ──
  '星绘枪': ['北极星'],
  '米雪儿枪': ['警探'],
  '奥黛丽枪': ['卫冕'],
  '玛拉枪': ['夜镰'],
  '信枪': ['审判官'],
  '伊薇特枪': ['幻霜'],
  '玛德蕾娜枪': ['彩绘'],
  '拉薇枪': ['影袭'],
  '千代枪': ['枫鸣'],
  '蕾欧娜枪': ['校准仪'],
  '加拉蒂亚枪': ['欺诈师'],
  '加拉枪': ['欺诈师'],
  '汐枪': ['潮音'],
  '芙拉薇娅枪': ['独舞'],
  '令枪': ['破晓'],
  '心夏枪': ['空境'],
  '忧雾枪': ['绝对执行'],
  '珐格兰丝枪': ['绽放'],
  '白墨枪': ['自由意志'],
  '香奈美枪': ['谢幕曲'],
  '明枪': ['逆焰'],
  '梅瑞狄斯枪': ['隼'],
  '诺诺枪': ['雨晦'],
  '艾卡枪': ['鸣火'],
  '绯莎枪': ['齿锋'],

  // ── 武器真实原型代码 & 社区称呼（100% 对照官方配置表） ──
  // 1. 自动步枪
  'm4a1': ['警探', '绽放'],
  'm4': ['警探', '绽放'],
  'm4a1_fragrans': ['绽放'],
  'akm': ['逆焰', '欺诈师'],
  'ak': ['逆焰', '欺诈师'],
  'ak47': ['逆焰', '欺诈师'],
  'akm_galatea': ['欺诈师'],
  'aug': ['隼', '绝对执行'],
  'aug_yugiri': ['绝对执行'],
  'famas': ['北极星'],
  'scarh': ['齿锋'],
  'scar-h': ['齿锋'],
  'scar': ['齿锋'],
  'xm8': ['影袭'],

  // 2. 微型冲锋枪
  'vector': ['独舞'],
  '短剑': ['独舞'],
  '维克托': ['独舞'],
  'p90': ['雨晦'],
  'mp5a5': ['幻霜'],
  'mp5': ['幻霜', '夜镰'],
  'mp5a1': ['夜镰'],

  // 3. 狙击步枪 & 射手步枪
  'm200': ['空境'],
  '干预': ['空境'],
  'cheytac': ['空境'],
  'm82a1': ['谢幕曲'],
  'm82': ['谢幕曲'],
  '巴雷特': ['谢幕曲'],
  '大炮': ['谢幕曲'],
  '重狙': ['谢幕曲'],
  '大狙': ['谢幕曲', '空境', '狙击步枪'],
  'g3sg1': ['审判官'],
  'g3': ['审判官'],
  '连狙': ['审判官', '彩绘', '枫鸣', '破晓', '精确射手步枪'],
  'g28': ['彩绘'],
  'svd': ['破晓'],
  '德拉贡诺夫': ['破晓'],
  'hk417': ['枫鸣'],
  '417': ['枫鸣'],
  'crossbow': ['静风'],
  '十字弩': ['静风'],
  '弩': ['静风'],

  // 4. 轻机枪
  'mg42': ['卫冕'],
  '撕布机': ['卫冕'],
  '大菠萝': ['卫冕'],
  'ultimax100': ['校准仪'],
  'ultimax': ['校准仪'],
  '机枪': ['卫冕', '校准仪', '轻机枪'],

  // 5. 霰弹枪
  'super90': ['自由意志'],
  'm4super90': ['自由意志'],
  '伯奈利': ['自由意志'],
  'aa12': ['鸣火'],
  '连喷': ['鸣火'],
  'm1887': ['潮音'],
  '1887': ['潮音'],
  '杠杆喷': ['潮音'],
  '州长喷': ['潮音'],
  '喷子': ['自由意志', '鸣火', '潮音', '霰弹枪'],
  '散弹': ['自由意志', '鸣火', '潮音', '霰弹枪'],
  '霰弹': ['自由意志', '鸣火', '潮音', '霰弹枪'],

  // 6. 近战武器
  'katana': ['忍锋'],
  '武士刀': ['忍锋'],
  '太刀': ['忍锋'],
  'katanasickle': ['战镰'],
  '镰刀': ['战镰'],
  'katanagreatsword': ['大剑'],
  '大剑': ['大剑'],
  '近战': ['忍锋', '战镰', '大剑', '近战武器'],

  // 7. 副武器
  'microuzi': ['小蜜蜂'],
  'uzi': ['小蜜蜂'],
  '乌兹': ['小蜜蜂'],
  'flamepistol': ['焚焰者'],
  '喷火枪': ['焚焰者'],
  '火枪': ['焚焰者'],
  'deserteagle': ['雪鸮'],
  'desert eagle': ['雪鸮'],
  '沙鹰': ['雪鸮'],
  '沙漠之鹰': ['雪鸮'],
  'deagle': ['雪鸮'],
  'chiappa': ['重焰'],
  '犀牛': ['重焰'],
  '左轮': ['重焰'],
  '手枪': ['小蜜蜂', '雪鸮', '重焰', '焚焰者', '副武器'],

  // 8. 战术道具
  'grenade': ['破片手雷'],
  '手雷': ['破片手雷', '战术道具'],
  '手榴弹': ['破片手雷'],
  '炸弹': ['破片手雷', '爆破模式'],
  'grenadetreatment': ['治疗雷'],
  '治疗雷': ['治疗雷'],
  '奶雷': ['治疗雷'],
  '回血雷': ['治疗雷'],
  'grenadewindfield': ['风场雷'],
  '风场雷': ['风场雷'],
  '风雷': ['风场雷'],
  'grenadeslowdown': ['减速雷'],
  '减速雷': ['减速雷'],
  '减速': ['减速雷'],
  'grenadeflash': ['闪光弹'],
  '闪光弹': ['闪光弹'],
  '闪光': ['闪光弹'],
  '致盲': ['闪光弹'],
  '闪': ['闪光弹'],
  'grenadesmoke': ['烟雾弹'],
  '烟雾弹': ['烟雾弹'],
  '烟雾': ['烟雾弹'],
  '封烟': ['烟雾弹'],
  '烟': ['烟雾弹'],
  'grenadeinterceptor': ['拦截者'],
  '拦截者': ['拦截者'],
  'aps': ['拦截者'],
  '防空': ['拦截者'],
  'grenadealarm': ['警报器'],
  '警报器': ['警报器'],
  '报警器': ['警报器'],
  '警戒': ['警报器'],
  'grenadesnowball': ['雪球'],
  '雪球': ['雪球'],
  'grenadeshield': ['防弹屏障'],
  '防弹屏障': ['防弹屏障'],
  '盾': ['防弹屏障'],
  '防弹盾': ['防弹屏障'],
  '护盾': ['防弹屏障'],
  '冰墙': ['防弹屏障'],

  // ── 模式 / 系统 / 工具别名 ──
  '推车': ['极限推进模式'],
  '运载': ['极限推进模式'],
  '下包': ['爆破模式'],
  '拆包': ['爆破模式'],
  '占点': ['弦区争夺模式'],
  '夺旗': ['弦区争夺模式'],
  '军备': ['枪王乱斗模式'],
  '抽卡': ['意识重构模拟器'],
  '卡池': ['意识重构模拟器'],
  '重构': ['意识重构模拟器'],
  'cdkey': ['福利兑换码', '兑换码'],
  '礼包': ['福利兑换码', '兑换码'],
  '礼包码': ['福利兑换码', '兑换码'],
  '音乐': ['BGM'],
  '歌曲': ['BGM'],
  '原声': ['BGM'],
  'ost': ['BGM'],
  '插画': ['壁纸'],
  '背景': ['壁纸'],
  '画廊': ['壁纸'],
  '贴图': ['表情包', '贴纸生成器'],
  '名片': ['玩家卡拼接', '基板'],
  '好感': ['誓约'],
  '送礼': ['誓约'],
  '礼物': ['誓约', '功能道具图鉴PC端', '功能道具图鉴移动端'],
  '生日': ['角色', '角色筛选', '角色阵营', '星绘', '米雪儿·李', '奥黛丽·格罗夫', '心夏', '白墨'],
  '寿星': ['角色', '角色筛选', '角色阵营', '星绘', '米雪儿·李', '奥黛丽·格罗夫', '心夏', '白墨'],
  '比赛': ['星弦杯', '高校赛', '魔卡杯', '赛事系统'],
  '赛事': ['星弦杯', '高校赛', '魔卡杯', '赛事系统'],
  '胜率': ['平衡数据', '主武器理论数据表'],
  'kd': ['平衡数据']
};

/** 词条正向预设别名（当用户搜索别名时命中对应正向词条） */
export const TITLE_ALIASES: Record<string, string[]> = {
  // ── 角色（与武器严格对齐 Wiki） ──
  '星绘': ['小绘', '小灰', '星星', 'xh', 'famas', '北极星'],
  '米雪儿·李': ['米雪儿', '糖猫', '猫娘', '猫猫', '米姐', '猫', '警探', 'm4', 'm4a1'],
  '米雪儿': ['糖猫', '猫娘', '猫猫', '米姐', '猫', '警探', 'm4', 'm4a1'],
  '奥黛丽·格罗夫': ['奥黛丽', '大小姐', '富婆', 'adl', '卫冕', 'mg42', '撕布机', '大菠萝'],
  '奥黛丽': ['大小姐', '富婆', 'adl', '卫冕', 'mg42', '撕布机', '大菠萝'],
  '玛拉': ['灵魂', '魂魄', '钩子', '铁钩', '夜镰', 'mp5a1'],
  '信': ['眼位', '守望者', '审判官', 'g3sg1', 'g3'],
  '伊薇特': ['熊妹', '小熊', '伊维特', '幻霜', 'mp5', 'mp5a5'],
  '玛德蕾娜·利里': ['玛德蕾娜', '画家', '画妹', 'mdln', '彩绘', 'g28'],
  '玛德蕾娜': ['画家', '画妹', 'mdln', '彩绘', 'g28'],
  '拉薇': ['透视', '教官', '拉微', '影袭', 'xm8'],
  '千代': ['千代子', '小千代', '狐狸', '枫鸣', 'hk417', '417'],
  '蕾欧娜': ['狮子', '狮姐', '雷欧娜', '土木', '校准仪', 'ultimax100', 'ultimax'],
  '加拉蒂亚·利里': ['加拉蒂亚', '大画家', '姐姐', '加拉', '欺诈师', 'akm_galatea'],
  '加拉蒂亚': ['大画家', '姐姐', '加拉', '欺诈师', 'akm_galatea'],
  '汐': ['小狗', '狗妹', '汐汐', '潮音', 'm1887', '1887'],
  '芙拉薇娅': ['蝴蝶', '黑皮', '独舞', 'vector', '短剑', '维克托'],
  '令': ['令哥', '光墙', '问了吗', '破晓', 'svd', '德拉贡诺夫'],
  '心夏': ['夏夏', '医生', '小夏', '奶妈', '妈妈', '钢板', '空境', 'm200', 'cheytac', '干预'],
  '忧雾': ['毒雾', '蜗蜗', '蜗牛', '绝对执行', 'aug_yugiri'],
  '珐格兰丝': ['香水', '调香', '花姐', '绽放', 'm4a1_fragrans'],
  '白墨': ['墨哥', '复活', '自由意志', 'super90', 'm4super90', '伯奈利', '喷子'],
  '香奈美': ['偶像', '歌姬', '谢幕曲', 'm82a1', 'm82', '巴雷特', '大狙', '重狙', '大炮'],
  '明': ['电哥', '雷电', '小明', '牢明', '逆焰', 'akm', 'ak', 'ak47'],
  '梅瑞狄斯': ['沙猫', '沙狗', '流沙', '沙子', '隼', 'aug'],
  '诺诺': ['大狗', '小诺', '雨晦', 'p90'],
  '绯莎': ['狂暴', '大姐头', '鲷鱼烧', '钢板', '齿锋', 'scar', 'scarh', 'scar-h'],
  '艾卡': ['JK', '喷子', '火焰', '鸣火', 'aa12', '连喷'],
  '莉莉丝': ['母体', '女皇', '生化女皇'],

  // ── 武器（对照 Wiki 使用者与官方原型表） ──
  // 主武器
  '北极星': ['famas', '星绘枪', '星绘武器', '星绘'],
  '警探': ['m4a1', 'm4', '米雪儿枪', '米雪儿武器', '米雪儿'],
  '卫冕': ['mg42', '撕布机', '大菠萝', '奥黛丽枪', '奥黛丽武器', '奥黛丽'],
  '夜镰': ['mp5a1', '玛拉枪', '玛拉武器', '玛拉'],
  '审判官': ['g3sg1', 'g3', '信枪', '信武器', '信'],
  '幻霜': ['mp5a5', 'mp5', '伊薇特枪', '伊薇特武器', '伊薇特'],
  '彩绘': ['g28', '玛德蕾娜枪', '玛德蕾娜武器', '玛德蕾娜'],
  '影袭': ['xm8', '拉薇枪', '拉薇武器', '拉薇'],
  '枫鸣': ['hk417', '417', '千代枪', '千代武器', '千代'],
  '校准仪': ['ultimax100', 'ultimax', '轻机枪', '蕾欧娜枪', '蕾欧娜武器', '蕾欧娜'],
  '欺诈师': ['akm_galatea', '加拉蒂亚枪', '加拉蒂亚武器', '加拉蒂亚'],
  '潮音': ['m1887', '1887', '州长喷', '杠杆喷', '汐枪', '汐武器', '汐'],
  '独舞': ['vector', '短剑', '维克托', '芙拉薇娅枪', '芙拉薇娅武器', '芙拉薇娅'],
  '破晓': ['svd', '德拉贡诺夫', '令枪', '令武器', '令'],
  '空境': ['m200', 'cheytac', '干预', '心夏枪', '心夏武器', '心夏'],
  '绝对执行': ['aug_yugiri', '忧雾枪', '忧雾武器', '忧雾'],
  '绽放': ['m4a1_fragrans', '珐格兰丝枪', '珐格兰丝武器', '珐格兰丝'],
  '自由意志': ['super90', 'm4super90', '伯奈利', '白墨枪', '白墨武器', '白墨'],
  '谢幕曲': ['m82a1', 'm82', '巴雷特', '大炮', '重狙', '大狙', '香奈美枪', '香奈美武器', '香奈美'],
  '逆焰': ['akm', 'ak', 'ak47', '明枪', '明武器', '明'],
  '隼': ['aug', '梅瑞狄斯枪', '梅瑞狄斯武器', '梅瑞狄斯'],
  '雨晦': ['p90', '诺诺枪', '诺诺武器', '诺诺'],
  '鸣火': ['aa12', '连喷', '艾卡枪', '艾卡武器', '艾卡'],
  '齿锋': ['scarh', 'scar-h', 'scar', '绯莎枪', '绯莎武器', '绯莎'],
  '静风': ['crossbow', '十字弩', '弩', '连弩'],

  // 近战武器
  '忍锋': ['katana', '武士刀', '太刀'],
  '战镰': ['katanasickle', '镰刀'],
  '大剑': ['katanagreatsword', '重剑'],

  // 副武器
  '焚焰者': ['flamepistol', '喷火手枪', '喷火枪', '火枪'],
  '小蜜蜂': ['microuzi', 'uzi', '乌兹'],
  '重焰': ['chiappa', '犀牛', '左轮', '左轮手枪'],
  '雪鸮': ['deserteagle', 'desert eagle', '沙鹰', '沙漠之鹰', 'deagle'],

  // 战术道具
  '破片手雷': ['grenade', '手雷', '手榴弹', '炸弹'],
  '治疗雷': ['grenadetreatment', '奶雷', '回血雷'],
  '风场雷': ['grenadewindfield', '风雷'],
  '减速雷': ['grenadeslowdown', '减速'],
  '闪光弹': ['grenadeflash', '闪光', '闪', '致盲'],
  '烟雾弹': ['grenadesmoke', '烟雾', '烟', '封烟'],
  '拦截者': ['grenadeinterceptor', 'aps', '防空'],
  '警报器': ['grenadealarm', '报警器', '警戒'],
  '雪球': ['grenadesnowball'],
  '防弹屏障': ['grenadeshield', '盾', '防弹盾', '护盾', '冰墙'],

  // 模式与功能
  '晶源感染模式': ['生化', '生化模式', '感染', '生化感染'],
  'PC端晶源感染卡牌': ['天赋', '生化', '生化卡牌', 'pc卡牌', '感染卡牌', 'pc天赋'],
  '移动端晶源感染卡牌': ['天赋', '生化', '生化卡牌', '手游卡牌', '移动天赋'],
  '超弦体天赋': ['天赋', '手游天赋', '移动端天赋'],
  '角色时装筛选': ['皮肤', '时装', '角色皮肤', '外观', '衣服', '服装', '时装图鉴'],
  '武器外观筛选': ['皮肤', '枪皮', '武器皮肤', '武器外观', '外观', '枪皮图鉴'],
  '角色时装投票': ['皮肤', '时装投票', '皮肤投票', '投票', '人气投票'],
  '福利兑换码': ['礼包', 'cdkey', '兑换码', '礼包码', '兑换'],
  '兑换码': ['礼包', 'cdkey', '兑换码', '礼包码', '兑换'],
  'BGM': ['音乐', '原声', 'ost', '歌曲', 'bgm'],
  '壁纸': ['背景', '插画', '原画', '壁纸图'],
  '表情包': ['贴图', '表情', '动图', 'q版'],
  '意识重构模拟器': ['抽卡', '卡池', '抽卡模拟', '重构'],
  '猫娘的百宝箱': ['工具箱', '百宝箱', '生化卡牌', '贴纸生成器', '连连看', '玩家卡拼接', 'gugutalk']
};

// Keep Wiki titles as the targets, even when the query is an English name.
for (const [title, name] of names) {
  const aliases = TITLE_ALIASES[title] ??= [];
  aliases.push(name);
  if (name.includes(' ')) aliases.push(name.replaceAll(' ', ''));
}

export interface HighlightPart {
  text: string;
  hit: boolean;
}

export interface SearchAliasResolution {
  /** 用户输入的原始词 */
  from: string;
  /** 解释后的主词条（用于执行 wiki 搜索） */
  primary: string;
  /** 其余可一键搜索的相关词条 */
  alternates: string[];
}

const PREF_ALIAS_SEARCH_KEY = 'calabiyau.search.alias.enabled';

/** 别名联想总开关（持久化；缺省开启） */
export function isAliasSearchEnabled(): boolean {
  try { return localStorage.getItem(PREF_ALIAS_SEARCH_KEY) !== 'false'; }
  catch { return true; }
}

export function setAliasSearchEnabled(enabled: boolean): void {
  try { localStorage.setItem(PREF_ALIAS_SEARCH_KEY, enabled ? 'true' : 'false'); }
  catch { /* The current page still uses the selected setting. */ }
}

/**
 * 查询词 → 别名解释（供全文搜索使用）。
 * 仅做整词精确匹配，避免劫持正常的部分匹配搜索；
 * 覆盖同义词表（生化→晶源感染…）与词条别名反向表（糖猫→米雪儿·李…）。
 */
const canonicalNames = new Set(
  Object.values(SYNONYM_MAP).flat().map(value => value.toLowerCase())
);

const aliasLookupMap = new Map<string, { primary: string; alternates: string[] }>();
for (const [key, targets] of Object.entries(SYNONYM_MAP)) {
  const lowered = key.toLowerCase();
  if (targets.length > 0 && !aliasLookupMap.has(lowered)) {
    aliasLookupMap.set(lowered, { primary: targets[0], alternates: targets.slice(1) });
  }
}
for (const [title, aliases] of Object.entries(TITLE_ALIASES)) {
  for (const alias of aliases) {
    const lowered = alias.toLowerCase();
    // 若别名本身是另一个词条的正式名称（如 星绘/警探），不能当别名劫持——
    // 用户搜的就是那个词条，全文搜索自己能找到
    if (!canonicalNames.has(lowered) && !aliasLookupMap.has(lowered)) {
      aliasLookupMap.set(lowered, {
        primary: title,
        alternates: aliases.filter(a => a.toLowerCase() !== lowered),
      });
    }
  }
}

const normalizedTitleAliases = new Map<string, string[]>(
  Object.entries(TITLE_ALIASES).map(([title, aliases]) => [title, aliases.map(a => a.toLowerCase())]),
);
const normalizedSynonyms: Array<{ key: string; targets: string[] }> = Object.entries(SYNONYM_MAP).map(
  ([key, targets]) => ({ key: key.toLowerCase(), targets: targets.map(t => t.toLowerCase()) }),
);

const canonicalEntries: Array<{ canonical: string; lower: string; order: number }> = [];
const aliasEntries: Array<{ canonical: string; alias: string; aliasLower: string; order: number }> = [];
{
  const seenCanonical = new Set<string>();
  let order = 0;
  const addCanonical = (name: string) => {
    if (seenCanonical.has(name)) return;
    seenCanonical.add(name);
    canonicalEntries.push({ canonical: name, lower: name.toLowerCase(), order: order++ });
  };
  for (const title of Object.keys(TITLE_ALIASES)) addCanonical(title);
  for (const targets of Object.values(SYNONYM_MAP)) {
    for (const target of targets) addCanonical(target);
  }

  let aliasOrder = 0;
  const seenPairs = new Set<string>();
  const addAlias = (canonical: string, alias: string) => {
    const aliasLower = alias.toLowerCase();
    if (aliasLower === canonical.toLowerCase()) return;
    const pairKey = `${canonical}\0${aliasLower}`;
    if (seenPairs.has(pairKey)) return;
    seenPairs.add(pairKey);
    aliasEntries.push({ canonical, alias, aliasLower, order: aliasOrder++ });
  };
  for (const [key, targets] of Object.entries(SYNONYM_MAP)) {
    for (const target of targets) addAlias(target, key);
  }
  for (const [title, aliases] of Object.entries(TITLE_ALIASES)) {
    for (const alias of aliases) addAlias(title, alias);
  }
}

export function resolveSearchAlias(rawQuery: string): SearchAliasResolution | null {
  const trimmed = rawQuery.trim();
  const q = trimmed.toLowerCase();
  if (!q || q.length < 2) return null;
  const hit = aliasLookupMap.get(q);
  if (!hit) return null;
  return { from: trimmed, primary: hit.primary, alternates: [...hit.alternates] };
}

/**
 * 本地别名与正式词条联想：按精确/前缀/子串匹配别名与正式词条，
 * 大小写不敏感，按 canonical 去重，精确和前缀命中优先。
 */
export function searchLocalAliases(
  query: string,
  limit = 6,
): Array<{ canonical: string; matchedAlias: string }> {
  const q = query.trim().toLowerCase();
  if (!q || limit <= 0) return [];

  const bestByCanonical = new Map<string, { canonical: string; matchedAlias: string; rank: number; order: number }>();
  const record = (canonical: string, matchedAlias: string, rank: number, order: number) => {
    const prev = bestByCanonical.get(canonical);
    if (!prev || rank < prev.rank || (rank === prev.rank && order < prev.order)) {
      bestByCanonical.set(canonical, { canonical, matchedAlias, rank, order });
    }
  };

  for (const item of canonicalEntries) {
    if (item.lower === q) record(item.canonical, item.canonical, 0, item.order);
    else if (item.lower.startsWith(q)) record(item.canonical, item.canonical, 2, item.order);
    else if (item.lower.includes(q)) record(item.canonical, item.canonical, 4, item.order);
  }

  for (const item of aliasEntries) {
    if (item.aliasLower === q) record(item.canonical, item.alias, 1, item.order);
    else if (item.aliasLower.startsWith(q)) record(item.canonical, item.alias, 3, item.order);
    else if (item.aliasLower.includes(q)) record(item.canonical, item.alias, 5, item.order);
  }

  return [...bestByCanonical.values()]
    .sort((a, b) => a.rank - b.rank || a.order - b.order)
    .slice(0, limit)
    .map(({ canonical, matchedAlias }) => ({ canonical, matchedAlias }));
}

/** 把查询在标题中的直接命中拆成可渲染片段；别名命中但标题不含查询时原样返回 */
export function highlightNavTitle(title: string, rawQuery: string): HighlightPart[] {
  const q = rawQuery.trim();
  if (!q) return [{ text: title, hit: false }];

  const lowerTitle = title.toLowerCase();
  const lowerQ = q.toLowerCase();
  const parts: HighlightPart[] = [];
  let from = 0;
  while (from < title.length) {
    const idx = lowerTitle.indexOf(lowerQ, from);
    if (idx === -1) {
      parts.push({ text: title.slice(from), hit: false });
      break;
    }
    if (idx > from) {
      parts.push({ text: title.slice(from, idx), hit: false });
    }
    parts.push({ text: title.slice(idx, idx + q.length), hit: true });
    from = idx + Math.max(q.length, 1);
  }
  return parts.length > 0 ? parts : [{ text: title, hit: false }];
}

/**
 * 核心匹配函数：判断词条标题与用户输入查询是否匹配
 * 支持：正向包含、同义词展开、双向别名索引匹配
 */
export function matchNavTitle(title: string, rawQuery: string): boolean {
  const q = rawQuery.trim().toLowerCase();
  if (!q) return true;

  const lowerTitle = title.toLowerCase();

  // Avoid broad one-character ASCII matches like "m" matching every M-prefixed weapon,
  // but permit CJK characters which carry whole-word semantics like "枪", "猫", "图", "令"
  if (q.length === 1) {
    if (/^[a-z0-9]$/i.test(q)) {
      return lowerTitle === q;
    }
    if (lowerTitle.includes(q)) return true;
  }

  // 1. 直观包含匹配
  if (lowerTitle.includes(q)) return true;

  // 2. 别名反向查找：词条自身的已知别名是否命中查询
  const aliases = normalizedTitleAliases.get(title) || normalizedTitleAliases.get(title.split('·')[0]);
  if (aliases && aliases.some(a => a.includes(q) || q.includes(a))) {
    return true;
  }

  // 3. 同义词查询展开：用户输入的词是否在同义词表中映射到了该词条
  for (const { key, targets } of normalizedSynonyms) {
    if (q === key || q.includes(key) || key.includes(q)) {
      if (targets.some(target => lowerTitle.includes(target) || target.includes(lowerTitle))) {
        return true;
      }
    }
  }

  return false;
}

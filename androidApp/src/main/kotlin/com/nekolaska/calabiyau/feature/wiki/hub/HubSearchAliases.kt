package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.core.i18n.gameTerms

/** Offline search hints, never a source of routes. Keep short nicknames exact to avoid noisy matches. */
internal object HubSearchAliases {
    // Player aliases follow downloadPage/src/nav/searchAliases.ts. The first tokens are pinyin initials.
    private val characters = mapOf(
        "星绘" to "xh 小绘 小灰 星星",
        "米雪儿" to "mxe mxel 糖猫 猫娘 猫猫 米姐 猫",
        "奥黛丽" to "adl adlglf 大小姐 富婆",
        "玛拉" to "ml 灵魂 魂魄 钩子 铁钩",
        "信" to "眼位 守望者",
        "伊薇特" to "ywt 熊妹 小熊 伊维特",
        "玛德蕾娜" to "mdln mdlnll 画家 画妹",
        "拉薇" to "lw 透视 教官 拉微",
        "千代" to "qd 千代子 小千代 狐狸",
        "蕾欧娜" to "lon 狮子 狮姐 雷欧娜 土木",
        "加拉蒂亚" to "jldy jldyll 大画家 姐姐 加拉",
        "汐" to "小狗 狗妹 汐汐",
        "芙拉薇娅" to "flwy 蝴蝶 黑皮",
        "令" to "令哥 光墙 问了吗",
        "心夏" to "xx 夏夏 医生 小夏 奶妈 妈妈 钢板",
        "忧雾" to "yw 毒雾 蜗蜗 蜗牛",
        "珐格兰丝" to "fgls 香水 调香 花姐",
        "白墨" to "bm 墨哥 复活 喷子",
        "香奈美" to "xnm 偶像 歌姬",
        "明" to "电哥 雷电 小明 牢明",
        "梅瑞狄斯" to "mrds 沙猫 沙狗 流沙 沙子",
        "诺诺" to "nn 大狗 小诺",
        "绯莎" to "fs 狂暴 大姐头 鲷鱼烧 钢板",
        "艾卡" to "ak jk 喷子 火焰",
        "莉莉丝" to "lls 母体 女皇 生化女皇"
    )

    private val weapons = mapOf(
        "北极星" to "bjx famas", "警探" to "jt m4a1 m4", "卫冕" to "wm mg42 撕布机 大菠萝",
        "夜镰" to "yl mp5a1", "审判官" to "spg g3sg1 g3", "幻霜" to "hs mp5a5 mp5",
        "彩绘" to "ch g28", "影袭" to "yx xm8", "枫鸣" to "fm hk417 417",
        "校准仪" to "jzy ultimax100 ultimax", "欺诈师" to "qzs akmgalatea",
        "潮音" to "cy m1887 1887 州长喷 杠杆喷", "独舞" to "dw vector 短剑 维克托",
        "破晓" to "px svd 德拉贡诺夫", "空境" to "kj m200 cheytac 干预",
        "绝对执行" to "jdzx augyugiri", "绽放" to "zf m4a1fragrans",
        "自由意志" to "zyyz super90 m4super90 伯奈利", "谢幕曲" to "xmq m82a1 m82 巴雷特 大炮 重狙 大狙",
        "逆焰" to "ny akm ak ak47", "隼" to "aug", "雨晦" to "yh p90", "鸣火" to "mh aa12 连喷",
        "齿锋" to "cf scarh scar", "静风" to "jf crossbow 十字弩 弩 连弩",
        "忍锋" to "rf katana 武士刀 太刀", "战镰" to "zl katanasickle 镰刀", "大剑" to "dj katanagreatsword 重剑",
        "焚焰者" to "fyz flamepistol 喷火手枪 喷火枪 火枪", "小蜜蜂" to "xmf microuzi uzi 乌兹",
        "重焰" to "zy chiappa 犀牛 左轮 左轮手枪", "雪鸮" to "xx deserteagle 沙鹰 沙漠之鹰 deagle",
        "破片手雷" to "ppsl grenade 手雷 手榴弹 炸弹", "治疗雷" to "zll grenadetreatment 奶雷 回血雷",
        "风场雷" to "fcl grenadewindfield 风雷", "减速雷" to "jsl grenadeslowdown 减速",
        "闪光弹" to "sgd grenadeflash 闪光 致盲", "烟雾弹" to "ywd grenadesmoke 烟雾 封烟",
        "拦截者" to "ljz grenadeinterceptor aps 防空", "警报器" to "jbq grenadealarm 报警器 警戒",
        "雪球" to "xq grenadesnowball", "防弹屏障" to "fdpz grenadeshield 防弹盾 护盾 冰墙"
    )

    private val maps = mapOf(
        "维里昂裂隙" to "wlalx 维里昂", "欧拉港口" to "olgk", "88区" to "88q",
        "404基地" to "404jd", "空间实验室" to "kjsys", "柯西街区" to "kxjq",
        "风曳镇" to "fyz", "离岛区" to "ldq", "极点" to "jd", "科斯玛能源中心" to "ksmnyzx",
        "阿玛纳生态园" to "amnsty", "零区" to "lq", "运载轨道" to "yzgd", "香槟镇" to "xbz",
        "黑塔" to "ht", "卡丘训练场" to "kqxlc"
    )

    fun forTitle(kind: SearchEntryKind, title: String): Set<String> {
        val words = when (kind) {
            SearchEntryKind.Character -> characters[title.substringBefore('·')]
            SearchEntryKind.Weapon -> weapons[title]
            SearchEntryKind.Map -> maps[title]
            else -> null
        }
        val aliases = words?.split(' ')?.toSet().orEmpty()
        if (kind !in setOf(SearchEntryKind.Character, SearchEntryKind.Weapon, SearchEntryKind.Map)) return aliases
        val english = gameTerms.english(title) ?: return aliases
        return aliases + normalizeSearchText(english)
    }
}

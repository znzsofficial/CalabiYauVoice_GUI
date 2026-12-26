package com.nekolaska.calabiyau.feature.character.components

import com.nekolaska.calabiyau.feature.character.list.CharacterIndex

// 2026-12-26 Wiki character templates and File:<name>头像.png. Images are still loaded on demand.
private data class SelectorDetails(val position: String, val avatarPath: String)
private val bundledDetails = mapOf(
    "令" to SelectorDetails("控场", "1/14/eqwt5hnh4lwfof08mcuzo67r2979a66.png"),
    "伊薇特" to SelectorDetails("控场", "4/42/j71nx9i25shxr65jnoxxh24x4y0t0b5.png"),
    "信" to SelectorDetails("守护", "e/e6/s4r4y425r5vn5fbq0sw4i1d7l8d6ft4.png"),
    "加拉蒂亚·利里" to SelectorDetails("先锋", "8/8f/2xobrcsqsmf35yi94lt7ix50m3tu76i.png"),
    "千代" to SelectorDetails("决斗", "5/52/igsqgyro1n6ab6luk64lv4zj2yk7rwr.png"),
    "奥黛丽·格罗夫" to SelectorDetails("守护", "2/2d/hmkcsrcvp79ctofkwv92iint9iupvnk.png"),
    "心夏" to SelectorDetails("支援", "4/44/jvg14awbm8ip4fmf4nlkdr7f9nd88xs.png"),
    "忧雾" to SelectorDetails("控场", "7/7e/mlxxmgdoh7lgfedoq9xw2p8ex1p3ksr.png"),
    "拉薇" to SelectorDetails("先锋", "f/f3/1zor7pqxy3rn3uggyenorigvf37q4hr.png"),
    "明" to SelectorDetails("决斗", "1/11/88ba41q1irr2wpoh96dakhf175vmuuq.png"),
    "星绘" to SelectorDetails("支援", "f/f2/9rwg399wannhzh80knjj5tmwffnjg0m.png"),
    "梅瑞狄斯" to SelectorDetails("控场", "d/dd/20gac3391nb2prx6r69yrdkfatxapdu.png"),
    "汐" to SelectorDetails("决斗", "2/2e/2ti5xm227cj8xt5oy60awrv8ot6askx.png"),
    "玛德蕾娜·利里" to SelectorDetails("控场", "d/d6/hfq5r7kv7blidsu49fieu0b3wqbpjwu.png"),
    "玛拉" to SelectorDetails("决斗", "e/e7/gs4p0jqeei6dgxn6a3xcogywnest6gv.png"),
    "珐格兰丝" to SelectorDetails("支援", "2/2a/s7uzltd131q57yryp0x6a6dnaqquf24.png"),
    "白墨" to SelectorDetails("决斗", "d/d1/px8wh6qtz21h2brodfpkk6kp7dw5u1q.png"),
    "米雪儿·李" to SelectorDetails("守护", "1/1b/tgwx7q9203dafj6rsypza3flbultqf7.png"),
    "绯莎" to SelectorDetails("决斗", "f/f4/rtraite3bno62mzfatae961ke36hc5b.png"),
    "艾卡" to SelectorDetails("决斗", "9/92/j9snx5dgcw3wh8otfx8cqrwefluouum.png"),
    "芙拉薇娅" to SelectorDetails("决斗", "c/c5/8bp7psa0s66d19ceyczzv78b26ydaqp.png"),
    "莉莉丝" to SelectorDetails("晶源体", "1/1d/ten5w6kaavg85t400szqq7ll2odgg21.png"),
    "蕾欧娜" to SelectorDetails("守护", "3/38/mjk5un92714vlaegklmdwowye45ly3z.png"),
    "诺诺" to SelectorDetails("先锋", "4/40/9acjnv2oq4nogdupj5zx0olf98xty2t.png"),
    "香奈美" to SelectorDetails("先锋", "1/1d/ffln5mqrwtvr0dj0wq54guvs10jsfdo.png"),
)

internal fun initialSelectorOptions(names: List<String>, index: CharacterIndex = CharacterIndex.bundled) = names.map { name ->
    val official = index.selectorName(name)
    val card = index.byName[official] ?: CharacterIndex.bundled.byName[official] ?: return@map CharacterSelectorOption(name)
    val details = bundledDetails[official]
    CharacterSelectorOption(
        name = name,
        faction = card.faction,
        avatarUrl = details?.let { "https://patchwiki.biligame.com/images/klbq/${it.avatarPath}" } ?: card.info.imageUrl.takeIf(String::isNotBlank),
        positionName = details?.position ?: if (card.faction == "晶源体") "晶源体" else ""
    )
}

internal data class SelectorRequests(val avatars: List<String>, val positions: List<String>)

internal fun selectorRequests(names: List<String>, index: CharacterIndex, forceRefresh: Boolean): SelectorRequests {
    val official = names.map(index::selectorName).distinct()
    if (forceRefresh) return SelectorRequests(official, official)
    val missing = official.filter { it !in bundledDetails && CharacterIndex.bundled.byName[it]?.faction != "晶源体" }
    return SelectorRequests(missing, missing.filter { index.byName[it]?.faction != "晶源体" })
}

internal fun List<CharacterSelectorOption>.withSelectorDetails(
    avatars: Map<String, String> = emptyMap(),
    positions: Map<String, String> = emptyMap(),
    index: CharacterIndex = CharacterIndex.bundled
) = map { option ->
    val official = index.selectorName(option.name)
    option.copy(
        avatarUrl = (avatars[official] ?: avatars[option.name])?.takeIf { it.isNotBlank() } ?: option.avatarUrl,
        positionName = (positions[option.name] ?: positions[official])?.takeIf { it.isNotBlank() } ?: option.positionName
    )
}

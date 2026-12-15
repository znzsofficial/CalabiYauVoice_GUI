package com.nekolaska.calabiyau.feature.character.list

import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.CharacterInfo
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import util.wikiPathEncode

/** 2026-12-12 公开阵营模板和初始立绘索引。仅供展示，不参与缓存时间或在线完整性判断。 */
internal object BundledCharacters {
    private const val ROOT = "https://patchwiki.biligame.com/images/klbq/"

    private fun card(name: String, image: String, portrait: String) =
        CharacterInfo(name, "https://wiki.biligame.com/klbq/${name.wikiPathEncode()}", ROOT + image, ROOT + portrait)

    val factions = listOf(
        FactionData("欧泊", listOf(
            card("米雪儿·李", "b/ba/bemo8zoznqjt6cyr4h6honohrkzhiq2.png", "b/b9/e9glc6xvnbs2zayhk0etd6hcx7xoa7f.png"),
            card("信", "4/4b/9ste58kki62u5gwrvb7o1m19ueoddra.png", "c/ce/hzne4xefot7hen6mqjhpi05s1kl1t4e.png"),
            card("心夏", "e/e6/lpmatvi807w8o453kxl2f607cj3ave8.png", "f/ff/6niym74t13syhh8p30wel5uu25kdm2x.png"),
            card("伊薇特", "9/99/gey8athcefjv1uxqnulfcsbbro7cb5m.png", "e/eb/95xhhowpgnq6ljbnpjrg4b6gafojjqx.png"),
            card("芙拉薇娅", "1/15/oz7xpdj7hv77eu205axjiokhumpyu1i.png", "5/55/4hx8rglgh67xh31bz8cx8qwzkal9997.png"),
            card("忧雾", "4/49/nlg0o934clf4b4nn2vis6l4qclkpwt6.png", "4/49/a8em10uro1ob5q2cbl7fx0h9fafat9k.png"),
            card("蕾欧娜", "a/ad/bp41z658rfepqb7k3dna44hc2pgc0hw.png", "9/9e/r3cqvyoui3qwtptpel7a0fz85jkh5v8.png"),
            card("千代", "b/b0/1za5oqk3ycfd22mg1zvt2xrx9o6yxq4.png", "a/a4/7v10dmee1qfs5ke7o7nrdcqsblguz4t.png")
        )),
        FactionData("剪刀手", listOf(
            card("明", "2/26/eze9ku5qirw47adlr4o299vzrj1b3m6.png", "5/55/1hmqz3kojmm8w0gm078fiacvno0dg59.png"),
            card("拉薇", "4/4c/lxtufoltfjsd06hk88cppjbv8417xi8.png", "d/d1/f8gaky90dj1x8v033oj3lckj8m0iupc.png"),
            card("梅瑞狄斯", "e/ea/ewjuxrkya4umirrs80hak2fw4ochtoy.png", "b/b5/8kla5bq9p1rf6e7z4b27og3vwge9hww.png"),
            card("香奈美", "9/92/9t2ne4l6xgg7nkrogowfwgyz8mn28qp.png", "0/0e/k624mjrr2qmg72bplmoa73o203onshg.png"),
            card("令", "e/e9/r75pvgkjfwpe0z1wvxlpcey6sommns0.png", "2/2a/g8uhidjyirb4jc6tdlu297d5f9hotzr.png"),
            card("艾卡", "b/b5/fpq9abyt6zyhdf4wm6ucgf99ivmy3v2.png", "b/b5/rnd6snpj3nc8uectdyp7b2witm80h2q.png"),
            card("珐格兰丝", "6/65/2vnwk6ilm40pmdjf4ujs99q6bf4vh5s.png", "5/54/tddyoawbom9olqv44ox1sm5vm9s1vky.png"),
            card("玛拉", "1/17/7oqgg4lfpmjr28zkoc91mo7fthfbgmc.png", "6/69/axnu38pm3b67cnuwnj0q1ronh94ck6b.png"),
            card("诺诺", "f/ff/6svranr9h0vsoj2znkmv6hc4mtt653t.png", "9/96/f1xw1lxf3nod25x97mewvoa6f7j26ro.png")
        )),
        FactionData("乌尔比诺", listOf(
            card("星绘", "d/dd/k4c8sijjkxy01r5pluzrzgqhwuodm12.png", "0/04/jopjj6kjva8b46fwmmk2uju8e0odnxh.png"),
            card("奥黛丽·格罗夫", "8/84/4uu2g9seszlwiuxwf9brlutl2o0pa4n.png", "9/97/es01spueuf0ad4hwr0drbefn2ugrswd.png"),
            card("白墨", "0/0f/3nkak19lzmu5ch5ykzlrbasg472qyab.png", "0/0e/ouqnhxot75ovmz56fffegkkxze99l05.png"),
            card("玛德蕾娜·利里", "7/77/1rj0i1l2yxe126glv7b1u27j4wi00je.png", "5/59/iz9ao7a8lal90mhhkquf79xwja4t99p.png"),
            card("绯莎", "6/6f/2g4vvnpfhjudzoswwh061ywc0d1xpx1.png", "4/4a/1zz9eug0fhmajbmtiwx7gx3d30nbato.png"),
            card("加拉蒂亚·利里", "0/01/jg3hszicui6ppfq8681yhp4cjjce1yr.png", "1/1d/pfkl2hjp3it4f8bidjzy50fntrp4unu.png"),
            card("汐", "c/cb/o1nud1bjo9ia8ptnssi5epf6hyctbbk.png", "7/73/0q0vl4p88qmrbq1q55k6wa9o19qc7oz.png")
        )),
        FactionData("晶源体", listOf(
            card("爆裂魔怪", "9/9e/0w04w87nz8yt2kwgjms9rhj6mbr3umn.png", "9/9e/0w04w87nz8yt2kwgjms9rhj6mbr3umn.png"),
            card("刺镰魔怪", "9/9f/dk34eoeduf182t31fb1hjfzkl8wae2l.png", "9/9f/dk34eoeduf182t31fb1hjfzkl8wae2l.png"),
            card("冥荆皇女", "0/03/dkghcjotslqb5vf80l6favhtjib9tio.png", "0/03/dkghcjotslqb5vf80l6favhtjib9tio.png"),
            card("血荆皇女", "7/7a/cafu21bxfws8pzbkdogzsgis1vbetg0.png", "7/7a/cafu21bxfws8pzbkdogzsgis1vbetg0.png"),
            card("莉莉丝", "e/e2/045emhtxbixvk1arwh5ytiqw4490o9u.png", "e/e2/045emhtxbixvk1arwh5ytiqw4490o9u.png")
        ))
    ).map { it.copy(isBundled = true) }

    private val portraits = factions.flatMap { it.characters }.associate { it.name to it.portraitUrl }

    /** Resolve artwork by identity without adding anyone absent from the incoming roster. */
    fun withPortraits(group: FactionData, previous: FactionData? = null): FactionData {
        val saved = previous?.characters?.associate { it.name to it.portraitUrl }
        return group.copy(characters = group.characters.map { card ->
            val url = card.portraitUrl ?: saved?.get(card.name) ?: portraits[card.name]
            if (url == card.portraitUrl) card else card.copy(portraitUrl = url)
        })
    }
}

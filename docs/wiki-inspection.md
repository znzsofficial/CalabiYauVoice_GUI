# Wiki 站长更新巡检

本页保存人工巡检的时间边界、快照与修订差异。日常解析回归使用[本地样本](live-wiki-tests.md#本地完整快照入口)。下次从[续查顺序](#续查顺序)开始。

## 12 月 26 日增量

站长贡献和公开日志核至北京时间 2026-12-26 12:22:34，共 27 条贡献、19 条日志（10 次创建、9 次上传，与贡献重叠）。全站核至 12:22:35，`rcid` 122309–122335 连续，均为站长。核对了 13 个非文件页的 16 次修订，含新活动页正文。

- [角色时装筛选 123464](https://wiki.biligame.com/klbq/index.php?diff=123464) 新增品质 8「臻藏」。实页按卡片节点计 630 张时装（2 张臻藏）、681 张武器外观（9 张臻藏）；两页均有「追猎暗影的黑星」来源。不要把样式表中的属性选择器计为卡片。
- [追猎暗影的黑星](https://wiki.biligame.com/klbq/index.php?oldid=123452) 说明蓝焰皇后、命运回音通过迷途档案章节领取；同步启用两条外观数据、更新 5 类获取途径并上传 9 张图片。首页推荐、活动音乐条目和欢迎光临卡邦尼页有更新。
- [功能道具模块](https://wiki.biligame.com/klbq/index.php?oldid=122696&diff=123463) 移除 6 条三天体验卡定义。PC、移动端实页分别有 413、45 张道具卡。以上四份图鉴为渲染正文检查，未在设备上遍历。
- `D:\CalabiYauVoice-verify-1212\wiki-contrib-1226-5a64888e\` 保存贡献、日志、修订、图鉴和补查正文。此前 HTTP 567 的四页已补齐，按以下顺序保存 `retry-1.json` 至 `retry-4.json`；另存三个有后续编辑的原修订 `old-<修订号>.json`。
- [追猎暗影的黑星](https://wiki.biligame.com/klbq/index.php?oldid=123452)（123452、124200）均有迷途档案、蓝焰皇后、命运回音和活动音乐条目；[欢迎光临卡邦尼！](https://wiki.biligame.com/klbq/index.php?oldid=123443)（123443、124189）均有狂欢券和对应音乐条目。[首页/header](https://wiki.biligame.com/klbq/index.php?oldid=123444)（123444）显示黑星与传说臻选 III，计时截止日期分别为 2027-02-23、03-23。[BGM](https://wiki.biligame.com/klbq/index.php?oldid=123441)（123441、123510）均列出两首活动音乐。仅核对渲染文字和链接，未下载音频。此次只补缺页，不推进全站巡检断点。

## 12 月 25 日增量与生化卡牌实页复核

从上次断点起，站长贡献、公开日志核至北京时间 2026-12-25 12:56:10，全站最近更改核至 12:56:17，均无新增。最后一条仍为 `rcid` 122308，修订 `123437`。

直接读取 PC 筛选页（修订 `121500`）的渲染 HTML，296 个节点中有一个无名预留位，触发旧版整页拒收。与 `MediaWiki:ZombieCardList.json` 核对后，按[生化卡牌规则](wiki-cards.md)修正。整页回放验证 PC 295 张、移动端 75 张，分享位 72 不参与选卡。未确定空节点首次出现的时间。后续巡检涉及模板、模块或用户报告的页面时，即使子页没有新修订，也应核对客户端读取的实际渲染结果。

快照：`D:\CalabiYauVoice-verify-1212\wiki-contrib-1225-d_ddr59h\`。将 `WIKI_BIO_DEC25_DIR` 指向该目录，可用 `BioTabLoaderTest.december25CatalogReplay` 回放 `pc.json`、`mobile.json` 和 `index.json`。

## 12 月 24 日增量

自 12 月 23 日 19:24:41 起，站长贡献和公开日志核至北京时间 2026-12-24 23:27:01，共 51 条贡献、23 条日志（15 次创建、8 次上传，与贡献有重叠）。全站最近更改核至 23:27:08，`rcid` 122256 至 122308 连续，共 53 条。另两条为其他编辑者上传的 BGM。已核对 32 个非文件页的 43 次修订所涉及的区间首尾源码。

- [晶源感染 `123424`](https://wiki.biligame.com/klbq/index.php?diff=123424)仅改「部分卡牌数值」，补充触发概率、倍率及手雷等说明。模式摘要、获胜条件、模式设定和 `BioCardParsers` 读取的「卡牌刷新概率表」均未变，PC 和移动端卡牌筛选子页无修订。
- 星轨共振新增「黑翼所向」「幽萤所系」两池。角色 2 件、武器 4 件的获取记录均能在对应 `SkinData` 唯一匹配，包括[武器获取模块 `123409`](https://wiki.biligame.com/klbq/index.php?diff=123409)将 `15203106` 更正为 `15201106`。`SkinCatalogMarkup` 按逗号拆分来源，保留池名中的连字符。贴纸、名片和徽章获取模块也更新了来源值。
- [剧情故事 `123421`](https://wiki.biligame.com/klbq/index.php?diff=123421)在活动剧情首位新增「追猎暗影的黑星」，与相邻条目同用 `NavChara` 和 `game-story-box`，符合 `StoryParsers` 的目录读取方式。[正文 `123415`](https://wiki.biligame.com/klbq/index.php?oldid=123415)含 7 个页签。剧情导航、壁纸和两位角色画廊同步更新。
- 其他变化包括晶源战备换期、传说臻选 III、首页推荐和站点脚本样式。弦溯战线两个掉落模板及三个反向查询组件的推送均已撤销，末版源码逐页与推送前一致。站长最后一条贡献为[升变掉落反向查询 `123437`](https://wiki.biligame.com/klbq/index.php?diff=123437)。

仅离线比对源码和客户端解析规则，未发现需要适配的结构变化。未验证渲染 HTML、站点脚本运行效果、媒体内容或客户端运行结果。快照：`D:\CalabiYauVoice-verify-1212\wiki-contrib-1224-rvjvmu1r\`，使用 `new0.json`、`recent0.json`、`src0.json`、`src45.json` 和 `net-diff.txt`。

## 12 月 23 日增量

自 12 月 21 日 17:47:03 至北京时间 2026-12-23 19:24:41，站长新增 12 条贡献、14 条公开日志（8 次创建、6 次上传，与贡献有重叠）。全站 15 条最近更改（`rcid` 122241 至 122255），已逐条比对 8 个非文件页的 9 次修订。

- 站长补录 [12 月 17 日](https://wiki.biligame.com/klbq/index.php?oldid=123375)和 [12 月 22 日](https://wiki.biligame.com/klbq/index.php?oldid=123374)不停机更新公告、4 张公告图及法棍特卖修复历史。新增白墨和宣传车生日贺图，更新壁纸、白墨画廊与宣传车页。最后一条贡献为 12 月 22 日 00:05:51 [宣传车 `123381`](https://wiki.biligame.com/klbq/index.php?diff=123381)。
- 另一编辑者对赫尔墨斯的奖池编辑已撤销，正文与原版一致。[独舞 `123384`](https://wiki.biligame.com/klbq/index.php?diff=123384)将强化后弹匣容量从 40 改为 42，基础仍为 35。`Parts4组1属性变化` 仍匹配 Android 武器详情解析规则。未核实游戏内数值，未运行客户端。

快照：`D:\CalabiYauVoice-verify-1212\wiki-contrib-1223-w3kle57w\`，原响应为 `new0.json`、`recent0.json`、`sources.json`。

## 12 月 21 日增量与断点补查

**贡献、公开日志、全站最近更改与非文件页区间差异已核至北京时间 2026-12-21 17:47:03。** 最新修订 [123369](https://wiki.biligame.com/klbq/index.php?diff=123369)。自 12 月 20 日 19:34:45 起，站长有 26 条贡献、46 条公开日志（22 次创建、22 次上传、2 次覆盖）。全站 30 条最近更改，`rcid` 从 122211 到 122240。日志与贡献有重叠。

- [生化卡牌上线日期](https://wiki.biligame.com/klbq/index.php?diff=123350)新增逆境重生、强者共鸣、罚站猛攻、沉默增幅、蛰伏、孤注一掷，均为 2026 年 12 月 15 日。站长同时上传 6 张卡图。[版本公告](https://wiki.biligame.com/klbq/index.php?diff=123351)仅移除一张图片的高度限制。
- 其余图片是拉薇「星谕终辉」及 4 种变体、玛德蕾娜「鳞结轻语」、香奈美「鎏瓶斟音」的正背面，以及谢幕曲、影袭、彩绘、小蜜蜂的外观。香奈美两张图片由其他编辑者首传，站长覆盖更新。
- 12 月 18 日剩余 59 页的 117 份缺失源码已补齐。逐页对照父修订与末次修订，归一化 CSS 自定义属性名后内容一致，包含品质变量改为数字后缀。未发现两端依赖旧变量。12 月 20 日记录的[兑换码](https://wiki.biligame.com/klbq/index.php?diff=123331)沿用录入卡片模板。
- [拉薇台词](https://wiki.biligame.com/klbq/index.php?oldid=123079&diff=123330)将中文「受击」字幕清空，文件名未变。17:48:16 复查分类，246 个文件逐名匹配上传记录。共享与网页解析器离线回放均得到 82 组、246 个文件，顺序一致，仅该条中文字幕为空。此前按分类下载缺少一个文件的问题已由上游修复。

本轮未发现需要客户端适配的结构变化。未逐张比对图片像素或试听音频。快照在 `D:\CalabiYauVoice-verify-1212\wiki-contrib-1221-7518fc51\`，包含 `new0.json`、`recent.json`、`templates0.json` 至 `templates2.json`、`diff.txt`、`category.json` 和两端台词回放结果。

## 12 月 20 日增量

从上次断点查至北京时间 2026-12-20 19:34:45，站长新增 13 条贡献和 12 条日志，全站 14 条最近更改。当天站长 10 条贡献包含头套数据和获得方式模块移除默认项、炸弹头套，以及两套房间外观的 6 张图片。12 月 19 日的修订 `123328` 已为下文中文「受击」补上分类，尚未重数全分类。该时段另有拉薇台词和兑换码修订，未比对这两页的全部差异。证据见 `D:\CalabiYauVoice-verify-1212\wiki-contrib-1220-43209c05\`。此前未比对的 59 页仍保留，完整核查时间不变。

## 12 月 19 日巡检进度

当时以北京时间 2026-12-17 13:38:54（`122700`）为基线。贡献、公开日志和全站最近更改已查至 12 月 19 日 12:09:12，区间为 `(2026-12-17T05:38:54Z, 2026-12-19T04:09:12Z]`。12 月 18 日 23:16:38 之后至本次截止，三项均无新增。

站长有 376 条公开编辑、372 个不同页面，另有 6 条公开日志。最新修订为 12 月 18 日 17:28:36 [BalanceTrend `123327`](https://wiki.biligame.com/klbq/index.php?diff=123327)。全站按 `rcid` 去重后共 628 条（`121569` 至 `122196` 连续），其中其他编辑者有 246 条音频上传日志和 4 条正文编辑。站长的非文件页已比对 67/126 页，加上其他编辑者的 2 页，共 69/128 页。区间内未见多人交叉编辑同一非文件页。

### 本机证据

本机快照在 `D:\CalabiYauVoice-verify-1212\`。`wiki-contrib-1218-0fzpy812\` 保留 `interval0.json` 至 `interval4.json`；`wiki-contrib-1219-21qehn53\` 补齐 `interval5.json`、`interval6.json` 和 `new0.json`，另有 `category0.json`、`voice.json`、`native-result.txt`、`web-lines.json`、`source0.json`、`source48.json`、`source96.json`、`page-diffs.txt` 和 `pending-pages.json`。两处 `STOP` 均记录 567。保留原响应，恢复后另存新增结果。

### 已确认的变化

**拉薇「星谕终辉」**：[立绘 `122701`](https://wiki.biligame.com/klbq/index.php?oldid=122701)已归入「拉薇」和「角色立绘」。[语音分类 `123080`](https://wiki.biligame.com/klbq/分类:拉薇星谕终辉语音)挂在「拉薇语音」下，12 月 19 日 12:08:43 实查 245 个文件（中 81、日 82、英 82），与 246 个上传文件逐名核对：

- [中文「受击」文件](https://wiki.biligame.com/klbq/文件:Lawine_BPCHAT_108_red02_a_CN.mp3) `Lawine BPCHAT 108 red02 a CN.mp3`（上传日志 `391051`，修订 `122878`）有音频地址和 49,153 字节的文件记录，未归入任何分类。同编号日、英文件均已归类。[按分类下载](../shared/src/commonMain/kotlin/data/WikiEngineCore.kt)会漏掉这条中文文件。待上游补充 `[[分类:拉薇星谕终辉语音]]` 后，再对照 246 个文件名复查。未修改 Wiki。
- [语音台词 `115786 → 123079`](https://wiki.biligame.com/klbq/index.php?oldid=115786&diff=123079)新增「星谕终辉时装」章节。用同一份 `parsetree` 离线回放[共享解析器](../shared/src/commonMain/kotlin/data/NativeVoiceParser.kt)和[网页解析器](../downloadPage/src/search/voice/voiceParser.ts)，均读出 82 组、246 个不同文件名，与上传清单一致，两端顺序一致，三语字幕均非空。「受击」含中文文件名。本次核对了分类成员、文件元数据与台词解析，未逐条播放或下载音频。

**页面与模板**：61 页的差异仅涉及样式变量名及相关注释，包括武器详细数据 `122767`、角色技能 `122775`、弦溯掉落卡／池 `122743`／`122744` 和两个平衡趋势组件 `123326`／`123327`。原生趋势沿用[官网数据](data-export.md#平衡数据)。`Common.css` 与 `ChangeTheme.css` 调整全站主题和暗色规则，[提示模板 `122710`](https://wiki.biligame.com/klbq/index.php?diff=122710)移除内嵌样式，沿用 `.klbq-hint`。已核对的客户端源码未发现对旧样式变量的直接依赖。

[首页/header `122183 → 122830`](https://wiki.biligame.com/klbq/index.php?oldid=122183&diff=122830)移除「弦海星歌签到」，将「蜜蕾烛谣」换为「星谕终辉」奖池，截止 2027 年 1 月 26 日 05:59。其他编辑者更新了两条角色外观修复记录，移除历史页的载弹量暗改说明；[独舞 `122706`](https://wiki.biligame.com/klbq/index.php?diff=122706)把强化弹量从 40 改为 42，[`122707`](https://wiki.biligame.com/klbq/index.php?diff=122707)随即恢复，最终源码与区间前相同（基础 35，强化 40）。

## 续查顺序

站长贡献、公开日志从 `2026-12-26T04:22:34Z` 接续，全站最近更改从 `2026-12-26T04:22:35Z` 接续（已核至 `rcid` 122335），排除已核对的边界记录。

## 上次完整核查记录

12 月 15 日 15:12:38 至 12 月 17 日 13:38:54，站长有 160 条公开编辑，涉及 127 页（含文件）。核对全站 182 条最近更改及 46 个非文件页的区间差异后，未发现 Android 需要适配的结构变化。其他编辑者将独舞的强化载弹量从 42 改为 40，基础值仍为 35。[主武器理论数据表](data-export.md)的修订 `122528` 仍沿用 9 月 16 日的表格。本轮未做全站真机验证。

## 巡检方法

站长的 Wiki 用户名是 `5205017`。先看[个人贡献](https://wiki.biligame.com/klbq/Special:Contributions/5205017)，再查[该账号的公开日志](https://wiki.biligame.com/klbq/api.php?action=query&list=logevents&leuser=5205017&lelimit=50&format=json)核对上传、移动和删除。判断 Android 是否受影响时，另看[全站最近更改](https://wiki.biligame.com/klbq/Special:RecentChanges)，其他编辑者也会改动客户端读取的页面。

1. **确定范围**。从上次核查的北京时间和最后修订号接续。用[贡献 API](https://wiki.biligame.com/klbq/api.php?action=query&format=json&curtimestamp=1&list=usercontribs&ucuser=5205017&uclimit=100&ucprop=ids%7Ctitle%7Ctimestamp%7Ccomment)从新到旧查询，追加 `ucend` 指定上次核查时间（UTC）。以返回的 `curtimestamp` 记录本次截止时间。若响应含 `continue` 对象，将其中所有键值带入下一次请求，直到覆盖目标区间。按 `revid` 去重，日志单独统计。
2. **核对实际差异**。按页面汇总，比较区间内首条修订的 `parentid` 与末条的 `revid`，例如[壁纸页前后差异](https://wiki.biligame.com/klbq/index.php?oldid=120263&diff=122228)。新建页直接看正文。多人交叉编辑时逐条核对父修订，避免把其他人的改动算给站长。
3. **判断客户端影响**。对照 Android 实际读取的 wikitext、渲染 HTML 或接口字段。样式变化重点看选择器和交互是否受影响；模板、字段或数据来源变化时，优先用[本地快照](live-wiki-tests.md#本地完整快照入口)和对应解析器回放。记录已核对的范围和未验证项，区分贡献列表查全、源码比对和客户端验证。

连续请求至少间隔 6.5 秒。遇 HTTP 403／429／567 停止请求，记录已查到的修订和剩余范围，不能据此判定没有更新。

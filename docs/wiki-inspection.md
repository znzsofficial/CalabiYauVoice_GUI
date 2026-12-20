# Wiki 站长更新巡检

本页保存人工巡检的时间边界、快照与待比对修订。日常解析回归使用[本地样本](live-wiki-tests.md#本地完整快照入口)。本次因 HTTP 567 暂停，恢复时从[续查顺序](#续查顺序)开始。

## 12 月 20 日增量

从上次断点查至北京时间 2026-12-20 19:34:45，站长新增 13 条贡献和 12 条日志，全站 14 条最近更改。当天站长 10 条贡献包含头套数据和获得方式模块移除默认项、炸弹头套，以及两套房间外观的 6 张图片。12 月 19 日的修订 `123328` 已为下文中文「受击」补上分类，尚未重数全分类。该时段另有拉薇台词和兑换码修订，未比对这两页的全部差异。证据见 `D:\CalabiYauVoice-verify-1212\wiki-contrib-1220-43209c05\`。此前未比对的 59 页仍保留，完整核查时间不变。

## 12 月 19 日巡检进度

**最近完整核查仍截至北京时间 2026-12-17 13:38:54（`122700`）。** 贡献、公开日志和全站最近更改已查至 12 月 19 日 12:09:12，区间为 `(2026-12-17T05:38:54Z, 2026-12-19T04:09:12Z]`。12 月 18 日 23:16:38 之后至本次截止，三项均无新增。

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

1. 第四批源码 `source144` 返回 HTTP 567，已停止请求。已保存 144 份修订源码。恢复后按 `pending-pages.json` 补 117 个缺失修订，合并已存源码再比对剩余 59 页（21 个模板、30 个 Widget、7 个 MediaWiki 页、1 个用户页）。`模板:武器筛选/format` 只缺父修订 `120637`。编辑摘要均提到变量迁移，仍需确认正文。优先看武器筛选、超弦体、活动、稀有度和首页模板。
2. 新增贡献、公开日志和全站记录从 `2026-12-20T11:34:45Z` 接续。对照 246 个文件名复查分类，补看拉薇台词和兑换码。补齐正文差异后再更新完整核查时间及项目待办。

## 上次完整核查记录

12 月 15 日 15:12:38 至 12 月 17 日 13:38:54，站长有 160 条公开编辑，涉及 127 页（含文件）。核对全站 182 条最近更改及 46 个非文件页的区间差异后，未发现 Android 需要适配的结构变化。其他编辑者将独舞的强化载弹量从 42 改为 40，基础值仍为 35。[主武器理论数据表](data-export.md)的修订 `122528` 仍沿用 9 月 16 日的表格。本轮未做全站真机验证。

## 巡检方法

站长的 Wiki 用户名是 `5205017`。先看[个人贡献](https://wiki.biligame.com/klbq/Special:Contributions/5205017)，再查[该账号的公开日志](https://wiki.biligame.com/klbq/api.php?action=query&list=logevents&leuser=5205017&lelimit=50&format=json)核对上传、移动和删除。判断 Android 是否受影响时，另看[全站最近更改](https://wiki.biligame.com/klbq/Special:RecentChanges)，其他编辑者也会改动客户端读取的页面。

1. **确定范围**。从上次核查的北京时间和最后修订号接续。用[贡献 API](https://wiki.biligame.com/klbq/api.php?action=query&format=json&curtimestamp=1&list=usercontribs&ucuser=5205017&uclimit=100&ucprop=ids%7Ctitle%7Ctimestamp%7Ccomment)从新到旧查询，追加 `ucend` 指定上次核查时间（UTC）。以返回的 `curtimestamp` 记录本次截止时间。若响应含 `continue` 对象，将其中所有键值带入下一次请求，直到覆盖目标区间。按 `revid` 去重，日志单独统计。
2. **核对实际差异**。按页面汇总，比较区间内首条修订的 `parentid` 与末条的 `revid`，例如[壁纸页前后差异](https://wiki.biligame.com/klbq/index.php?oldid=120263&diff=122228)。新建页直接看正文。多人交叉编辑时逐条核对父修订，避免把其他人的改动算给站长。
3. **判断客户端影响**。对照 Android 实际读取的 wikitext、渲染 HTML 或接口字段。样式变化重点看选择器和交互是否受影响；模板、字段或数据来源变化时，优先用[本地快照](live-wiki-tests.md#本地完整快照入口)和对应解析器回放。记录已核对的范围和未验证项，区分贡献列表查全、源码比对和客户端验证。

连续请求至少间隔 6.5 秒。遇 HTTP 403／429／567 停止请求，记录已查到的修订和剩余范围，不能据此判定没有更新。

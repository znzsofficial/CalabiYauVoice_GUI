# Wiki 实际 HTML 联网测试

## 选择验证方式

优先使用跟踪fixture和已有本地快照。只有明确需要核验当前上游时才启用联网测试；下面的强制重跑命令是**主动抓取**入口，不是普通发布步骤。当前验证结果以[发布记录](README.md#发布记录)为准，设备行为见[设备验收](device-acceptance.md)。

- `WikiGoldenFixtureTest` 使用随仓库提交的精简 API JSON（公告 ask、活动与武器 parse），新检出即可离线运行。
- `WikiRealPageGoldenTest` 读取 `androidApp/src/test/resources/fixtures/pages/` 中的本地整页样本；该目录不入库，缺文件时不验证对应页面。上游结构变动时，按原查询重抓（正文页用 `action=parse&page=<页名>&prop=text`），核对新页面中的具体字段，再更新样本和断言。

### 本地完整快照入口

这些环境变量只指定已有文件/目录，不自动抓取；未配置时对应的可选审计跳过，其余跟踪fixture仍可运行。文件格式与目录命名须遵照对应专题，不能混用完整网页、parse JSON及wikitext。

| 环境变量 | 资料范围 | 格式与说明 |
| --- | --- | --- |
| `BEGINNER_GUIDE_AUDIT_FILE` | 新人指南 | 完整parse HTML；[专题](beginner-guide.md) |
| `MECHANICS_AUDIT_DIR` | 弦化、定位、增幅网络 | `stringify.html`、`roles.html`、`augmentation.html`；[专题](native-mechanics-pages.md) |
| `PC_GAME_SETTINGS_AUDIT_FILE` / `PC_GAME_SETTINGS_API_AUDIT_FILE` | PC设置 | 旧网页与实际parse JSON两种审计；[专题](pc-game-settings.md) |
| `DECORATION_SOURCE_AUDIT_DIR` / `PLAYER_DECORATION_AUDIT_DIR` | 装饰Lua/HTML及名片手办 | [主源与文件说明](player-decoration-catalogs.md) |
| `CHARACTER_SETTINGS_AUDIT_FILE` | 超弦体补充设定 | [设定审计](character-detail-presentation.md) |
| `WIKI_LIST_AUDIT_DIR` | 角色、武器、地图列表 | [列表审计](wiki-list-resilience.md) |
| `EXTRACTION_AUDIT_DIR`、`EXTRACTION_DROPS_AUDIT_FILE`、`EXTRACTION_CONTAINERS_AUDIT_DIR`、`EXTRACTION_UPDATED_AUDIT_DIR` | 多代弦溯结构 | 各自对应不同上游结构，不相互替代；[专题](extraction-mode-implementation.md) |
| `EXTRACTION_SPLIT_AUDIT_DIR` | 11 月 21 日晚的弦溯物资、配件、装备和工坊 | 新旧物资入口与配件 Q8 使用迁页快照；同批 `guns`、`armor`、`workshop` 捕获供新栏目的离线验证。工坊保留完整 `.json`（含 HTML 与 wikitext）和 `.html`；不要覆盖白天的基线。 |
| `EXTRACTION_NOV24_CATALOG_DIR` | 11 月 24 日简写装备价值与新版来源说明 | 解析接口返回的正文分别存为 `guns.html`、`armor.html`、`loot.html`、`attachments.html`；由 `November24CatalogAuditTest` 离线核对，与 11 月 21 日快照共存。 |
| `EXTRACTION_NOV26_CATALOG_DIR` | 11 月 26 日弦溯物资材料标签 | 同时设置前一行的 11 月 24 日目录；`ExtractionMaterialTagsTest` 读取两个目录各自的 `loot.html`，按 ID 对照材料标签并核对「精致＋能量」及贵重物品。 |
| `WIKI_ACTIVITY_NOV24_AUDIT_DIR` | 「欢迎光临卡邦尼！」活动、奖励获取途径和三份武器增幅资料 | `November24ActivityAuditTest` 对照首页卡片、活动列表、详情、聊天气泡和喷漆；`WeaponDefaultAugmentTest` 核对影袭／雨晦／破晓的同名 `.html` 与 `.txt` 快照。 |
| `WIKI_ARCHIVED_ACTIVITY_DIR` | 2023–2026 往期活动 | `ArchivedActivityAuditTest` 用 `activity.html` 原生列表逐一匹配目录内 `item-*.json`（含 `parse.title`、`text.*`、`wikitext.*` 的原始响应），通过生产详情 API 重放首开、缓存读回，核对一级章节与原文章节锚点。样本不是固定的线上活动白名单。 |
| `EXTRACTION_RATES_NOV24_DIR` | 弦溯单件抽中率 | 名称索引、全部八个分片及容器表快照，供 `ExtractionDropRatesNovember24Test` 对照全部名称／品质、百分数与阶段标签。 |
| `WIKI_MAP_MODE_AUDIT_DIR` | 维里昂地图和模式阅读 | `ExtractionFieldGuideTest` 对照修订 120739／120758／120781／120798 的点位、测试页、原文与渲染表格。 |
| `WIKI_MODE_NOV27_AUDIT_FILE` | 弦溯模式拆章后的完整响应 | 修订 121029 的 `action=parse&prop=wikitext\|text` JSON。`ExtractionModePublicationTest` 离线验证五章、表格记录、缓存重读与缺行回退。 |
| `WIKI_DEC02_AUDIT_DIR` | 移动端战斗模式、角色趋势、S4 段位勋章 | `mobile-modes.json`、`qiuqiu-battle.json`、`hero-trend-article.json` 为双视图 parse 响应；`revision-texts.json` 是按修订号索引的 wikitext，`balance-settings.json` 是官网元数据，`contrib.json` 是贡献列表；`mobile-badges.html`、`pc-badges.html` 为勋章正文。 |
| `WIKI_CHAOYIN_AUDIT_DIR` | 潮音移动端散射控制 | `chaoyin-121619.json` 为新修订的双视图 parse 响应，`revision-texts.json` 含父修订 `117804` 的 wikitext；[武器专题](weapon-parsing-audit.md#2026-12-03移动端散射控制)。 |
| `WIKI_DEC04_SPLIT_DIR` / `WIKI_STAGE_RECHECK_DIR` | 三个难度的弦溯掉落图鉴、全表和单件率 | 前者含 `base/elevated/danger` 对应的 `*-drops.json`、`*-table.json`，以及三份 `base/rise/peak-rates.json`（每份含索引及八片）；后者是较早的两份阶段图鉴和三张全表，用来核对概率异常与新结构兼容。见[掉落专题](extraction-mode-implementation.md#android-开发版适配)。 |
| `WIKI_TALENT_NOV28_AUDIT_FILE` | 超弦体天赋新版卡片 | 修订 121200 的 `parse.text.*` HTML。`StringerParsersTest` 核对四组共 24 张卡、逐级数值顺序以及缺卡或缺数值时拒收。 |
| `WIKI_PUSH_CARD_AUDIT_DIR` | 超弦推进图库与渲染用数据 | `push.html`（渲染正文）和 `data-current.lua`（数据模块修订 98002）。`StringerParsersTest` 对照快照中 127 张卡的名称、分类和品质；生产读取不固定卡数。 |
| `WEAPON_AUDIT_DIR` / `MAP_BIO_AUDIT_DIR` | 武器、地图、生化 | [武器](weapon-parsing-audit.md)、[地图与卡池](rift-bio-pool-followup.md) |
| `WIKI_WEAPON_MODES_AUDIT_DIR` | 12 月 6 日武器分模式与改装预览 | `revisions.json`、`122104.wiki` 至 `122133.wiki`，另有 `primary.json`、`fushan.json`、`secondary.json`、`bee.json` 四份渲染响应；`WeaponExtractionProfileTest` 按[当时正式页](weapon-parsing-audit.md#12-月-6-日下午正式武器页已接入弦溯数据)核对。 |
| `WIKI_NOV21_AUDIT_DIR` | 11 月 21 日弦溯、指南、伏闪 | 弦溯读 `drops.html`、`table.html`、`loot.html`、`attachments.html`；指南读 `beginner.html`、`review-1121/120474.html`、`review-1121/historical-120474.json`；伏闪优先读 `fushan-current.json`，也可用 `fushan.html` 与 `120510.txt`。 |

**2026-11-21 白天（[2.2.3](releases/2.2.3.md)）：** 使用新版完整页面及旧快照，Android 武器详情 43 项、新人指南与容器表 34 项、其余弦溯专项 80 项通过，三组筛选不重叠，均无跳过。Debug 编译通过，Lint 0 错误，5 个既有警告（4 UseKtx、1 ModifierParameter）。此处验证的是源码对真实页面的解析和缓存行为。

同日二审修复后，重跑新人指南与全部弦溯专项：**122 项通过，0 失败、0 跳过**；Debug 编译和 Lint 通过，仍为上述 5 个警告。覆盖 120474 旧缓存、等价文章链接、逐个删除共用池、来源卡数量和池规模矛盾、同区来源搜索与排序说明、容器件数空白与明确未知的区别。该批与前一批有重叠，不累加计数。

**同日晚间（[2.2.4](releases/2.2.4.md)）：** `EXTRACTION_SPLIT_AUDIT_DIR` 的迁页回归核对物资新页、配件 Q8、旧缓存及错页拒收。两个版本的快照和结果分别保留。

## 站长更新巡检

站长的 Wiki 用户名是 `5205017`。先看[个人贡献](https://wiki.biligame.com/klbq/Special:Contributions/5205017)，再查[该账号的公开日志](https://wiki.biligame.com/klbq/api.php?action=query&list=logevents&leuser=5205017&lelimit=50&format=json)核对上传、移动和删除。判断 Android 是否受影响时，另看[全站最近更改](https://wiki.biligame.com/klbq/Special:RecentChanges)，其他编辑者也会改动客户端读取的页面。

1. **确定范围**。从上次核查的北京时间和最后修订号接续。用[贡献 API](https://wiki.biligame.com/klbq/api.php?action=query&format=json&curtimestamp=1&list=usercontribs&ucuser=5205017&uclimit=100&ucprop=ids%7Ctitle%7Ctimestamp%7Ccomment)从新到旧查询，追加 `ucend` 指定上次核查时间（UTC）。以返回的 `curtimestamp` 记录本次截止时间。若响应含 `continue` 对象，将其中所有键值带入下一次请求，直到覆盖目标区间。按 `revid` 去重，日志单独统计。
2. **核对实际差异**。按页面汇总，比较区间内首条修订的 `parentid` 与末条的 `revid`，例如[壁纸页前后差异](https://wiki.biligame.com/klbq/index.php?oldid=120263&diff=122228)。新建页直接看正文。多人交叉编辑时逐条核对父修订，避免把其他人的改动算给站长。
3. **判断客户端影响**。对照 Android 实际读取的 wikitext、渲染 HTML 或接口字段。样式变化重点看选择器和交互是否受影响；模板、字段或数据来源变化时，优先用[本地快照](#本地完整快照入口)和对应解析器回放。记录已核对的范围和未验证项，区分贡献列表查全、源码比对和客户端验证。

连续请求至少间隔 6.5 秒。遇 HTTP 403／429／567 停止请求，记录已查到的修订和剩余范围，不能据此判定没有更新。

### 12 月 19 日巡检进度

**最近完整核查仍截至北京时间 2026-12-17 13:38:54（`122700`）。** 贡献、公开日志和全站最近更改已查至 12 月 19 日 12:09:12，区间为 `(2026-12-17T05:38:54Z, 2026-12-19T04:09:12Z]`。12 月 18 日 23:16:38 之后至本次截止，三项均无新增。[本地快照与回放结果](handoffs/2.6.0-opencode.md#发布后的开发进度)。

站长有 376 条公开编辑、372 个不同页面，另有 6 条公开日志。最新修订为 12 月 18 日 17:28:36 [BalanceTrend `123327`](https://wiki.biligame.com/klbq/index.php?diff=123327)。全站按 `rcid` 去重后共 628 条（`121569` 至 `122196` 连续），其中其他编辑者有 246 条音频上传日志和 4 条正文编辑。站长的非文件页已比对 67/126 页，加上其他编辑者的 2 页，共 69/128 页。区间内未见多人交叉编辑同一非文件页。

**拉薇「星谕终辉」**：[立绘 `122701`](https://wiki.biligame.com/klbq/index.php?oldid=122701)已归入「拉薇」和「角色立绘」。[语音分类 `123080`](https://wiki.biligame.com/klbq/分类:拉薇星谕终辉语音)挂在「拉薇语音」下，12 月 19 日 12:08:43 实查 245 个文件（中 81、日 82、英 82），与 246 个上传文件逐名核对：

- [中文「受击」文件](https://wiki.biligame.com/klbq/文件:Lawine_BPCHAT_108_red02_a_CN.mp3) `Lawine BPCHAT 108 red02 a CN.mp3`（上传日志 `391051`，修订 `122878`）有音频地址和 49,153 字节的文件记录，未归入任何分类。同编号日、英文件均已归类。[按分类下载](../shared/src/commonMain/kotlin/data/WikiEngineCore.kt)会漏掉这条中文文件。建议在 Wiki 文件页补 `[[分类:拉薇星谕终辉语音]]`，再对照 246 个文件名复查。
- [语音台词 `115786 → 123079`](https://wiki.biligame.com/klbq/index.php?oldid=115786&diff=123079)新增「星谕终辉时装」章节。用同一份 `parsetree` 离线回放[共享解析器](../shared/src/commonMain/kotlin/data/NativeVoiceParser.kt)和[网页解析器](../downloadPage/src/search/voice/voiceParser.ts)，均读出 82 组、246 个不同文件名，与上传清单一致，两端顺序一致，三语字幕均非空。「受击」含中文文件名。本次核对了分类成员、文件元数据与台词解析，未逐条播放或下载音频。

**页面与模板**：61 页的差异仅涉及样式变量名及相关注释，包括武器详细数据 `122767`、角色技能 `122775`、弦溯掉落卡／池 `122743`／`122744` 和两个平衡趋势组件 `123326`／`123327`。原生趋势沿用[官网数据](character-detail-presentation.md)。`Common.css` 与 `ChangeTheme.css` 调整全站主题和暗色规则，[提示模板 `122710`](https://wiki.biligame.com/klbq/index.php?diff=122710)移除内嵌样式，沿用 `.klbq-hint`。已核对的客户端源码未发现对旧样式变量的直接依赖。

[首页/header `122183 → 122830`](https://wiki.biligame.com/klbq/index.php?oldid=122183&diff=122830)移除「弦海星歌签到」，将「蜜蕾烛谣」换为「星谕终辉」奖池，截止 2027 年 1 月 26 日 05:59。其他编辑者更新了两条角色外观修复记录，移除历史页的载弹量暗改说明；[独舞 `122706`](https://wiki.biligame.com/klbq/index.php?diff=122706)把强化弹量从 40 改为 42，[`122707`](https://wiki.biligame.com/klbq/index.php?diff=122707)随即恢复，最终源码与区间前相同（基础 35，强化 40）。

### 续查顺序

1. 第四批源码 `source144` 返回 HTTP 567，已停止请求。已保存 144 份修订源码。恢复后按 `pending-pages.json` 补 117 个缺失修订，合并已存源码再比对剩余 59 页（21 个模板、30 个 Widget、7 个 MediaWiki 页、1 个用户页）。`模板:武器筛选/format` 只缺父修订 `120637`。编辑摘要均提到变量迁移，仍需确认正文。优先看武器筛选、超弦体、活动、稀有度和首页模板。
2. 新增贡献、公开日志和全站记录从 `2026-12-19T04:09:12Z` 接续。复查中文「受击」分类。若需统计本次截止前七天，另补 `(2026-12-12T04:09:12Z, 2026-12-17T05:38:54Z]` 的贡献和日志。补齐正文差异后再更新完整核查时间及项目待办。

### 上次完整核查记录

12 月 15 日 15:12:38 至 12 月 17 日 13:38:54，站长有 160 条公开编辑，涉及 127 页（含文件）。核对全站 182 条最近更改及 46 个非文件页的区间差异后，未发现 Android 需要适配的结构变化。其他编辑者将独舞的强化载弹量从 42 改为 40，基础值仍为 35。[主武器理论数据表](data-export.md)的修订 `122528` 仍沿用 9 月 16 日的表格。本轮未做全站真机验证。

## 怎样判断每日 CI 是否真的联网

[`Wiki live smoke`](../.github/workflows/wiki-live-smoke.yml) 的计划时间是北京时间 **05:30**（UTC 21:30），实际启动可能延后。先看该次运行的提交，再看 `Wiki 实时检查` 摘要中的联网用例数、活动详情和防具页名及字节数。`LIVE_WIKI_TEST=1` 只是开关：在[11 月 24 日修复前的定时运行](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/45333014925)中，测试任务显示 `FROM-CACHE`，不能用那次绿灯证明当天的上游兼容性。

发版准备期间，这个工作流已在 GitHub Actions 手动停用；工作流文件和本地抓取命令仍保留。停用前的[最后一轮检查](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/48527910151)在 `bf5dce1` 上通过全部 9 项联网探针，已关闭 [#6](https://github.com/znzsofficial/CalabiYauVoice_GUI/issues/6)。

`e194a3e` 改为仅对测试任务使用 `--rerun`。同一提交的[修复后手动运行](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/45395494362)实际执行了该任务，9 项联网用例通过；摘要记录活动详情 105,990 字节、防具图鉴 94,932 字节。字节数用于辨认当次响应，不是后续断言的固定大小。

汇总按名称校验全部九项；缺项、同名重复或跳过都不能将运行标为通过。活动详情和防具的样本还要包含页名与探针要求的正文视图。

- **失败且仅出现 HTTP 403／429／567**：停止继续请求，记作上游限制访问，不自动开解析问题。没有实抓结论，不反复重试。
- **用例断言失败**：从 Actions 的测试报告定位页名和字段；如有本次保存的原始响应，先回放再改解析器。已有同类开放 issue 时不重复建单。修复入主线后，以完整联网检查通过且原失败探针实际执行为准，在 issue 补上原因和成功运行链接后关闭。工作流遇到仍开放的同类 issue 会跳过新建。
- **构建失败、必需用例缺失或跳过、缺少实抓证据**：先看 Gradle 日志和[汇总脚本](../scripts/report_wiki_smoke.py)，不能据此判断 Wiki 是否改版。另一个 [Android regex compatibility](../.github/workflows/android-regex.yml) 工作流在相关代码变更时检查 ICU 语法，不联网，也不代替此任务。

12 月 6 日的[定时失败](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/47598599534)发生在防具解析：新增价格说明使旧解析器找不到相邻的总数声明。原失败快照和修订 `121888` 已在[弦溯适配](extraction-mode-implementation.md#2026-12-06参考价和掉落品质标签改版)中回放。[12 月 7 日定时检查](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/47737623204)实际执行 9 项联网探针并通过，防具图鉴响应为 89,684 字节；已[说明原因并关闭 #5](https://github.com/znzsofficial/CalabiYauVoice_GUI/issues/5#issuecomment-7476320608)。

12 月 10 日的[定时失败](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/48518798830)停在「誓约」网页 HTTP 500，未完成后续探针。复查时网页和 parse API 均返回 200，当前正文仍为 9 月 22 日修订 `115984`。站长自 12 月 9 日 13:07 至 12 月 10 日 18:36（北京时间）没有新增公开编辑或日志。同期「最近更改」唯一一条是「赫尔墨斯」的奖池开放时间更新（`122223`，据编辑摘要）；Android 直接打开 Wiki 原页。誓约探针改用 Android 实际读取的 parse API，同时核对页名、誓约等级与好感礼物；本地复测 9 项联网探针全部通过。

## 主动联网抓取

在项目根目录运行（PowerShell）：

```powershell
$env:LIVE_WIKI_TEST = '1'
.\gradlew.bat :androidApp:testDebugUnitTest --rerun --fail-fast --tests 'com.nekolaska.calabiyau.feature.wiki.LiveWikiSnapshotTest'
Remove-Item Env:LIVE_WIKI_TEST
```

`--rerun` 只重跑选定的测试任务，编译和依赖仍可使用缓存。未启用环境变量时联网用例会跳过；平时的离线测试无需设置它。

普通网页探针检查 13 页的 HTTP 状态、内容类型和 MediaWiki 内容标记。其中 Tips、历史还会调用现有 parser 检查结果非空；其余 11 页仅检查可达性和文档结构。同一用例还用 parse API 验证誓约正文。活动列表、装备和道具等走各自的 parse API。启用联网检查时不回退到旧快照。

实抓 HTML 和 API 响应位于 `androidApp/build/live-wiki/`（新探针为 `activity-detail.json` 和 `extraction-armor.json`）；测试报告位于 `androidApp/build/reports/tests/testDebugUnitTest/`。

这是公开 HTML 到 parser 的联网冒烟测试，不覆盖全部 Wiki 页面、登录接口或 Android UI。`parsesLocalLiveSnapshotsWhenPresent` 读取同一 `build/live-wiki/` 目录的本地快照做离线断言（抓取路径已与读取路径统一，抓完即可复跑）。

## 回归处理

- 2026-10-13：旧合并道具页已下线（404），改为 `功能道具图鉴PC端` / `功能道具图鉴移动端`。
  `fetchesAndParsesPcItemCatalogWhenEnabled` / `fetchesAndParsesMobileItemCatalogWhenEnabled`
  使用与生产 source 相同的页名独立验证两端（一端失败不跳过另一端），
  锁定 PC「理想币」/移动端「排位币」的分类、简介、原图 URL，并校验卡片数量下限。
  新快照为 `build/live-wiki/items_pc.html`、`items_mobile.html`；不再读取旧 `items.html`。
  `fixtures/items/` 的两个跟踪样本覆盖现行卡片解析，不再以旧合并页的表格作为回归基线。
  移动端仅收录独有道具，共有道具仍在 PC 图鉴。`ItemCatalogPlatform` 管理两端的页名和缓存键，内存与磁盘均按平台隔离；不再请求合并页或读取旧 `item_catalog` 缓存。旧快捷入口和保存的 `WikiRoute.Items` 仍打开 PC，移动端使用独立的 `MobileItems`。
  生产读取通过 `readArticle(prop = "text")` 先核对标题和目录，再提交缓存。已识别但缺名称的条目使整页拒收；缺图、简介或未知品质仍允许。错平台及残页应保留上次完整目录。

- `fetchesAndParsesWeaponSkinModuleWhenEnabled`：2026-09-18 联网验证发现武器外观 Lua 模块的输出从
  `|- class="divsort" data-param*` 表格行改为 `div.klbq-skin-card[data-param*]` 卡片结构，
  parser 已兼容新结构。已删除根据解析结果自动跳过的临时豁免；启用联网测试后，解析为空必须失败。
  抓取的现场数据保存在 `androidApp/build/live-wiki/weapon_skins.json`，可直接用于修复后的离线回归。

页面列表与模板渲染检查：

- 普通网页：游戏Tips、游戏历史、成就、BGM、联动、印迹、喵言喵语、梗百科、玩家等级、剧情故事、投稿作品、好友、战斗模式。誓约使用 `action=parse&prop=text`，正文快照仍为 `oath.html`。
- 活动：从列表解析出的第一个原生详情入口取得同一修订的源码与 HTML，运行 `ActivityDetailParser`（含奖励表完整性校验），不写死活动名和奖励档数。防具：用 `EquipmentRemoteSource.decode` 校验图鉴的数量、品质、精确价值等字段，并确认有可对比的品质档；不下载图片。
- 道具页：功能道具图鉴PC端、功能道具图鉴移动端，使用 `action=parse&page=...&prop=text`，分别跑生产 parser。
- Lua 模板：`{{#invoke:武器|武器外观筛选}}` 经 `action=parse` 渲染后交给 `parseWeaponSkinHtml`；
  另有 `{{#invoke:角色|角色时装筛选}}`（时装筛选）与 `{{游戏地图|一般爆破}}`（地图列表卡片）两个模板的联网解析校验。
- 端到端（`fetchesAndParsesAnnouncementsAndWeaponsWhenEnabled`）：公告 ask 新属性查询、
  静风/北极星/大剑/小蜜蜂四类武器详情 wikitext+HTML 解析，全部跑真实 parser 并按武器锁定关键结果
  （静风多使用者、北极星移动端距离行、大剑 3D 轻击与弦化重击、小蜜蜂上肢列）。北极星同一响应还校验详细性能分组、快速换弹单位、来源提示及公式的「推测」标记，不锁定数值或卡片数。大剑新版模板与旧表格另有[离线回归](weapon-parsing-audit.md#2026-11-30近战伤害移入武器模板)。
- 角色详情：`CharacterDetailLiveAuditTest` 读取 `build/char-audit/` 下的抓取
  （action=parse&page=<角色名>&prop=wikitext|text，超弦体×2 + 晶源体×1）跑完整 parser
  （`CharacterDetailApi.parseCharacterWikitext`，internal 供测试），
  断言技能/数值组/增幅模式（爆破+极限推进+弦区争夺克隆）/故事条目/声优拆分/定位等。此审计和 `parsesLocalLiveSnapshotsWhenPresent` 都只读本地，缺少相应捕获时跳过。
- 限流：每次请求后保留 6.5 秒间隔；遇 HTTP 403／429／567 停止继续请求，该次结果保留失败。仅因拒绝访问或限流而失败时，Actions 摘要说明「未完成兼容性检查」，不自动开解析回归 issue；测试断言等失败仍保留报告并按原规则告警。

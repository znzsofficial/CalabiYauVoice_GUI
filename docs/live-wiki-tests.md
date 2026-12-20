# Wiki 离线快照与联网测试

## 选择验证方式

优先用仓库样本和已有完整捕获。检查上游修订、贡献和日志见[站长更新巡检](wiki-inspection.md)。仅在需要核实现站时[主动联网](#主动联网抓取)。设备行为见[验收清单](device-acceptance.md)，版本结果见[发布记录](README.md#发布记录)。

- `WikiGoldenFixtureTest` 使用随仓库提交的精简 API JSON（公告 ask、活动与武器 parse），新检出即可离线运行。
- `WikiRealPageGoldenTest` 读取 `androidApp/src/test/resources/fixtures/pages/` 中的本地整页样本；该目录不入库，缺文件时跳过相应用例。上游结构变动时，按原查询重抓（正文页用 `action=parse&page=<页名>&prop=text`），核对新页面中的具体字段，再更新样本和断言。
- `CatalogPublicationTest` 还从 `androidApp/build/live-wiki/` 读取已保存的 HTML，验证[七类目录](wiki-reading.md#图鉴与表格)的实际发布结果。`BioTabLoaderTest` 可回放 `fixtures/pages/deck_share.html`。读取整页 HTML 时不推断已取得同修订源码。

### 本地完整快照入口

以下变量只指向已有文件或目录。未设置时相应的可选审计跳过；显式配置后需满足测试要求的文件结构。完整网页、parse JSON、正文 HTML 和 wikitext 分开保留。

复核前先检查已有的离线采集目录。本机历史快照也可能位于 `%TEMP%/opencode`，按文件名和修订号核对用途。武器整页审计会写入 `parsed-audit.json`，请将 `WEAPON_AUDIT_DIR` 指向工作副本，保留原始样本和上次结果。

| 环境变量 | 资料范围 | 格式与说明 |
| --- | --- | --- |
| `BEGINNER_GUIDE_AUDIT_FILE` | 新人指南 | 完整parse HTML；[专题](beginner-guide.md) |
| `MECHANICS_AUDIT_DIR` | 弦化、定位、增幅网络 | `stringify.html`、`roles.html`、`augmentation.html`；[专题](native-mechanics-pages.md) |
| `PC_GAME_SETTINGS_AUDIT_FILE` / `PC_GAME_SETTINGS_API_AUDIT_FILE` | PC设置 | 旧网页与实际parse JSON两种审计；[专题](pc-game-settings.md) |
| `DECORATION_SOURCE_AUDIT_DIR` / `PLAYER_DECORATION_AUDIT_DIR` / `DECORATION_NOV30_AUDIT_DIR` | 装饰Lua/HTML及名片手办 | [主源与文件说明](player-decoration-catalogs.md) |
| `CHARACTER_SETTINGS_AUDIT_FILE` | 超弦体补充设定 | [设定审计](character-detail-presentation.md) |
| `WIKI_LIST_AUDIT_DIR` | 角色、武器、地图列表 | [列表审计](wiki-list-resilience.md) |
| `WIKI_FACTION_AUDIT_FILE` | 11 月 12 日完整阵营页 | `factions-latest.html` 原始渲染页，检查 29 个角色与立绘。不要使用单个阵营模板的 JSON。 |
| `EXTRACTION_AUDIT_DIR`、`EXTRACTION_DROPS_AUDIT_FILE`、`EXTRACTION_CONTAINERS_AUDIT_DIR`、`EXTRACTION_UPDATED_AUDIT_DIR` | 多代弦溯结构 | 各自对应不同上游结构，不相互替代；[专题](extraction-mode-implementation.md) |
| `EXTRACTION_SPLIT_AUDIT_DIR` | 11 月 21 日晚的弦溯物资、配件、装备和工坊 | 新旧物资入口与配件 Q8 使用迁页快照；同批 `guns`、`armor`、`workshop` 捕获供新栏目的离线验证。工坊保留完整 `.json`（含 HTML 与 wikitext）和 `.html`；不要覆盖白天的基线。 |
| `EXTRACTION_NOV24_CATALOG_DIR` | 11 月 24 日简写装备价值与新版来源说明 | 解析接口返回的正文分别存为 `guns.html`、`armor.html`、`loot.html`、`attachments.html`；由 `November24CatalogAuditTest` 离线核对，与 11 月 21 日快照共存。 |
| `EXTRACTION_NOV26_CATALOG_DIR` | 11 月 26 日弦溯物资材料标签 | 同时设置前一行的 11 月 24 日目录；`ExtractionMaterialTagsTest` 读取两个目录各自的 `loot.html`，按 ID 对照材料标签并核对「精致＋能量」及贵重物品。 |
| `WIKI_ACTIVITY_NOV24_AUDIT_DIR` | 「欢迎光临卡邦尼！」活动、奖励获取途径和三份武器增幅资料 | `November24ActivityAuditTest` 对照首页卡片、活动列表、详情、聊天气泡和喷漆；`WeaponDefaultAugmentTest` 核对影袭／雨晦／破晓的同名 `.html` 与 `.txt` 快照。 |
| `WIKI_ARCHIVED_ACTIVITY_DIR` | 2023–2026 往期活动 | `ArchivedActivityAuditTest` 用 `activity.html` 原生列表逐一匹配目录内 `item-*.json`（含 `parse.title`、`text.*`、`wikitext.*` 的原始响应），通过生产详情 API 重放首开、缓存读回，核对一级章节与原文章节锚点。样本不是固定的线上活动白名单。 |
| `WIKI_MAP_MODE_AUDIT_DIR` | 维里昂地图和模式阅读 | `ExtractionFieldGuideTest` 对照修订 120739／120758／120781／120798 的点位、测试页、原文与渲染表格。 |
| `WIKI_MODE_NOV27_AUDIT_FILE` | 弦溯模式拆章后的完整响应 | 修订 121029 的 `action=parse&prop=wikitext\|text` JSON。`ExtractionModePublicationTest` 离线验证五章、表格记录、缓存重读与缺行回退。 |
| `WIKI_DEC02_AUDIT_DIR` | 移动端战斗模式、角色趋势、S4 段位勋章 | `mobile-modes.json`、`qiuqiu-battle.json`、`hero-trend-article.json` 为双视图 parse 响应；`revision-texts.json` 是按修订号索引的 wikitext，`balance-settings.json` 是官网元数据，`contrib.json` 是贡献列表；`mobile-badges.html`、`pc-badges.html` 为勋章正文。 |
| `WIKI_CHAOYIN_AUDIT_DIR` | 潮音移动端散射控制 | `chaoyin-121619.json` 为新修订的双视图 parse 响应，`revision-texts.json` 含父修订 `117804` 的 wikitext；[武器专题](weapon-parsing-audit.md#2026-12-03移动端散射控制)。 |
| `WIKI_DEC04_SPLIT_DIR` / `WIKI_STAGE_RECHECK_DIR` | 三个难度的弦溯掉落图鉴、全表和单件率 | 前者含 `base/elevated/danger` 对应的 `*-drops.json`、`*-table.json`，以及三份 `base/rise/peak-rates.json`（每份含索引及八片）；后者是较早的两份阶段图鉴和三张全表，用来核对概率异常与新结构兼容。见[掉落专题](extraction-mode-implementation.md#android-分难度适配)。 |
| `WIKI_TALENT_NOV28_AUDIT_FILE` | 超弦体天赋新版卡片 | 修订 121200 的 `parse.text.*` HTML。`StringerParsersTest` 核对四组共 24 张卡、逐级数值顺序以及缺卡或缺数值时拒收。 |
| `WIKI_PUSH_CARD_AUDIT_DIR` | 超弦推进图库与渲染用数据 | `push.html`（渲染正文）和 `data-current.lua`（数据模块修订 98002）。`StringerParsersTest` 对照快照中 127 张卡的名称、分类和品质；生产读取不固定卡数。 |
| `WEAPON_AUDIT_DIR` / `MAP_BIO_AUDIT_DIR` | 武器、地图、生化 | [武器](weapon-parsing-audit.md)、[地图](wiki-list-resilience.md#离线回放)及[卡牌](wiki-cards.md) |
| `WIKI_WEAPON_MODES_AUDIT_DIR` | 12 月 6 日武器分模式与改装预览 | `revisions.json`、`122104.wiki` 至 `122133.wiki`，另有 `primary.json`、`fushan.json`、`secondary.json`、`bee.json` 四份渲染响应；`WeaponExtractionProfileTest` 按[当时正式页](weapon-parsing-audit.md#12-月-6-日下午正式武器页已接入弦溯数据)核对。 |
| `WIKI_NOV21_AUDIT_DIR` | 11 月 21 日弦溯、指南、伏闪 | 弦溯读 `drops.html`、`table.html`、`loot.html`、`attachments.html`；指南读 `beginner.html`、`review-1121/120474.html`、`review-1121/historical-120474.json`；伏闪优先读 `fushan-current.json`，也可用 `fushan.html` 与 `120510.txt`。 |

11 月 21 日白天和晚间的弦溯迁页样本分别保留，验证结果见 [2.2.3](releases/2.2.3.md) 和 [2.2.4](releases/2.2.4.md)。

## 怎样判断每日 CI 是否真的联网

[`Wiki live smoke`](../.github/workflows/wiki-live-smoke.yml) 的计划时间是北京时间 **05:30**（UTC 21:30），实际启动可能延后。先看该次运行的提交，再看 `Wiki 实时检查` 摘要中的联网用例数、活动详情和防具页名及字节数。`LIVE_WIKI_TEST=1` 只是开关：在[11 月 24 日修复前的定时运行](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/45333014925)中，测试任务显示 `FROM-CACHE`，不能用那次绿灯证明当天的上游兼容性。

发版准备期间，这个工作流已在 GitHub Actions 手动停用；工作流文件和本地抓取命令仍保留。停用前的[最后一轮检查](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/48527910151)在 `bf5dce1` 上通过全部 9 项联网探针，已关闭 [#6](https://github.com/znzsofficial/CalabiYauVoice_GUI/issues/6)。

汇总按名称校验全部九项；缺项、同名重复或跳过都不能将运行标为通过。活动详情和防具的样本还要包含页名与探针要求的正文视图。

- **失败且仅出现 HTTP 403／429／567**：停止继续请求，记作上游限制访问，不自动开解析问题。没有实抓结论，不反复重试。
- **用例断言失败**：从 Actions 的测试报告定位页名和字段；如有本次保存的原始响应，先回放再改解析器。已有同类开放 issue 时不重复建单。修复入主线后，以完整联网检查通过且原失败探针实际执行为准，在 issue 补上原因和成功运行链接后关闭。工作流遇到仍开放的同类 issue 会跳过新建。
- **构建失败、必需用例缺失或跳过、缺少实抓证据**：先看 Gradle 日志和[汇总脚本](../scripts/report_wiki_smoke.py)，不能据此判断 Wiki 是否改版。另一个 [Android regex compatibility](../.github/workflows/android-regex.yml) 工作流在相关代码变更时检查 ICU 语法，不联网，也不代替此任务。

历史判例：[11 月 24 日 CI 交接](handoffs/2026-11-24-2.3.1.md)记录修正任务缓存后的实际请求。[12 月 6 日防具解析失败](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/47598599534)由[价格说明变化](extraction-mode-implementation.md#2026-12-06参考价和掉落品质标签改版)引起，[12 月 7 日](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/47737623204)九项实抓通过。[12 月 10 日誓约页面 HTTP 500](https://github.com/znzsofficial/CalabiYauVoice_GUI/actions/runs/48518798830) 后，探针改为应用实际使用的 parse API，核对页名、誓约等级和好感礼物。

## 主动联网抓取

在项目根目录运行（PowerShell）：

```powershell
$env:LIVE_WIKI_TEST = '1'
.\gradlew.bat :androidApp:testDebugUnitTest --rerun --fail-fast --tests 'com.nekolaska.calabiyau.feature.wiki.LiveWikiSnapshotTest'
Remove-Item Env:LIVE_WIKI_TEST
```

`--rerun` 只重跑选定的测试任务，编译和依赖仍可使用缓存。未启用环境变量时联网用例会跳过；平时的离线测试无需设置它。

每次请求后至少间隔 6.5 秒。遇 HTTP 403／429／567 停止并保留失败。联网用例不回退到旧快照；检查只覆盖下列公开内容。

实抓 HTML 和 API 响应位于 `androidApp/build/live-wiki/`（新探针为 `activity-detail.json` 和 `extraction-armor.json`）；测试报告位于 `androidApp/build/reports/tests/testDebugUnitTest/`。

### 探针范围

- 普通网页：游戏Tips、游戏历史、成就、BGM、联动、印迹、喵言喵语、梗百科、玩家等级、剧情故事、投稿作品、好友、战斗模式。其中 Tips 和历史还核对解析结果，其余检查可达性和文档结构。誓约使用 `action=parse&prop=text`，正文快照仍为 `oath.html`。
- 活动：从列表解析出的第一个原生详情入口取得同一修订的源码与 HTML，运行 `ActivityDetailParser`（含奖励表完整性校验），不写死活动名和奖励档数。防具：用 `EquipmentRemoteSource.decode` 校验图鉴的数量、品质、精确价值等字段，并确认有可对比的品质档；不下载图片。
- 道具页：功能道具图鉴PC端、功能道具图鉴移动端，使用 `action=parse&page=...&prop=text`，分别跑生产解析器，核对 PC「理想币」与移动端「排位币」的分类、简介及原图。正文保存为 `items_pc.html`、`items_mobile.html`，不用旧合并页 `items.html`。`WikiRealPageGoldenTest` 仅读取 `fixtures/pages/`，回放时可复用 `build/live-wiki/` 的同名正文，保留已有样本。
- Lua 模板：`{{#invoke:武器|武器外观筛选}}` 经 `action=parse` 渲染后交给 `parseWeaponSkinHtml`。保留 `div.klbq-skin-card[data-param*]` 回归；
  另有 `{{#invoke:角色|角色时装筛选}}`（时装筛选）与 `{{游戏地图|一般爆破}}`（地图列表卡片）两个模板的联网解析校验。
- 端到端（`fetchesAndParsesAnnouncementsAndWeaponsWhenEnabled`）：公告 ask 新属性查询、
  静风/北极星/大剑/小蜜蜂四类武器详情 wikitext+HTML 解析，全部跑真实 parser 并按武器锁定关键结果
  （静风多使用者、北极星移动端距离行、大剑 3D 轻击与弦化重击、小蜜蜂上肢列）。北极星同一响应还校验详细性能分组、快速换弹单位、来源提示及公式的「推测」标记，不锁定数值或卡片数。大剑新版模板与旧表格另有[离线回归](weapon-parsing-audit.md#2026-11-30近战伤害移入武器模板)。

本地读回：`parsesLocalLiveSnapshotsWhenPresent` 直接检查 `build/live-wiki/`。`CharacterDetailLiveAuditTest` 另读 `build/char-audit/` 的三份双视图响应（超弦体两名、晶源体一名），验证技能、数值组、模式增幅、故事、声优和定位。两项缺对应文件时跳过。

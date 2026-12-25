# 超弦推进卡牌、天赋与生化卡组

入口分别在 [`feature/wiki/stringer`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/stringer/) 和 [`feature/wiki/bio`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/bio/)。共用[正文校验](android-wiki-feature-guide.md#source)与[图鉴键](android-wiki-ui-architecture.md#图鉴键与分区状态)。各玩法自己的品质、分类和卡牌身份分别维护。

## 超弦推进卡牌

只读「卡牌」及其子节内的图库。新响应与 Wiki 渲染所用 `模块:超弦推进卡牌/Data` 逐组核对卡名、分类、品质和条数；漏卡、残页或模块不可用时保留上次完整副本。旧 HTML 可以离线读取，不能用写死的总数代替模块核对。

`StringerPushCardScreen` 使用 168dp 自适应懒网格，简介、搜索、筛选和空结果跨列。分类、角色、品质、排序与搜索都在本地完成，筛选可恢复。详情使用公共整体滚动弹层。

## 超弦体天赋

[修订 121200](https://wiki.biligame.com/klbq/index.php?oldid=121200) 把天赋表换成卡片。读取机能、生存、续航、输出四组，保留名称、图标、解锁等级、等级上限与原顺序的逐级效果。新版每组至少六张且卡名唯一，逐级数值数量必须匹配上限。增卡可直接接收，合法删减需重新核对基线；缺图可读文字。

旧表格和旧缓存键继续可用。网络与只读缓存均通过 `StringerTalentParsers.isComplete`，只有旧磁盘副本可缺标题。`TalentPage` 以 `sections.isEmpty()` 判断首屏。`StringerParsersTest` 的推进卡与天赋整页样本见[本地快照](live-wiki-tests.md#本地完整快照入口)。

## 生化卡牌与卡组

`BioCardScreen` 持有编辑会话，`BioTabLoad` 协调当前页签，`BioTabLoader` 按页签加载依赖。每个页签独立保存 `BioQuery`、加载状态和缓存，结果携带 `loadedTab`；骨架和错误期间仍可换页签。`BioCatalog` 在过滤前分配行键并生成筛选摘要，`BioLabels` 只翻译结构化标签。

| 页签 | 请求及发布条件 | 依赖失败时 |
| --- | --- | --- |
| PC | PC 目录中每张已识别卡都要有名称。刷新概率表独立校验行结构及同名记录是否冲突 | 可先看卡牌；缺概率的结果下次允许重查 |
| 移动端 | 只请求移动端目录，逐卡核对移动端名称字段 | 平台不符或卡名缺失时保留原目录 |
| 卡组 | 分享正文、正式索引和已验证的 PC 卡表。每份卡组要有标题和可读卡牌；旧版仅分享码的卡组也可识别 | 编辑器依赖失败时仍能浏览，错误留在编辑器，暂停发布；重进或刷新可重试 |

PC 目录校验与展示共用占位判断：[12 月 25 日实页](wiki-inspection.md)中的超弦体角色卡 `20251009` 对应正式索引无名位 72，仅在名称与效果节点存在且均无文字、上线日期为空时跳过。补名后正常展示，不重排分享位。仅剩占位、其他卡缺名或出现模板错误时，旧目录及其时间保留。分享码可为空，有效卡牌列表仍可读。`BioTabLoaderTest` 经过实际校验与缓存选择逻辑，另可回放 `fixtures/pages/deck_share.html`。

### 正式索引与缺码

- `MediaWiki:ZombieCardList.json` 是分享位的依据。写盘前检查页名、两方阵营、卡牌 ID 和阵营内分享位的范围与唯一性。正式表漏索引会拒收；无名保留位参与冲突检查，不参加选卡，也不从 PC 目录补回。
- `completeFromPcCatalog` 只用已有 PC 图鉴补齐缺失的非天赋卡，要求明确 ID、阵营和 2–4 品质。卡面按 ID 优先，同阵营同名兜底；从文件名或 `alt` 提取 ID 后再解析原图。仅补入的卡用 `index=-1`，禁止推算分享位、跨阵营复用或跳过未索引卡生成部分码。
- 导入与静态展示共用 `000B|阵营|十六进制位图` 校验，兼容缺失的 Base64 填充及 `**` 后缀。显式生成脚本只有在全部 ID 和索引可确认时才重建分享码。无有效码时不显示复制入口。保持现有最低 Android 版本兼容。
- 「盗取」的 `cardid=20351047`，Lua 键 `80219`。2026-11-02 的分享表缺该卡；[修订 119471](https://wiki.biligame.com/klbq/index.php?oldid=119471) 已提供 `index=221`。刷新后优先使用正式记录，生产代码不写死该数值。`BioDeckPoolCompletionTest` 保留缺码与补齐两组样本，`BioShareIndexLiveAuditTest` 回放 `WIKI_LIST_AUDIT_DIR/deck-cards.json`。

### 编辑与提交

`BioDeckSession` 持有草稿和当次回执；重建只恢复草稿与展示状态。`BioDeckEditorState` 负责阵营、默认卡、上限、稀有度、导入和完整提交内容。卡表未到或暂缺当前阵营时保留原选择，明确换阵营才清除。导入成功后才替换草稿。`BioDeckCardSelectorSheet` 复用公共选择弹层，保留默认卡限制和缺码提示。

未登录、无名称、ID 失效、索引歧义或品质不足时禁止提交。含缺码卡的草稿只有玩家明确勾选「仅发布完整卡牌列表，不生成分享码」后才允许发布，`allowMissingShareCode` 默认关闭。提交全部选卡，分享码参数留空，不生成 Widget 或调试字段。

`BioDeckSubmissionState` 同时只接受一次写入。按[账号会话](android-webview-auth.md#cookie-会话边界)核验身份，提交前后废止旧列表的内存和在途发布权，结果未知或取消也执行清理。回执只刷新仍在查看的卡组页，不自动重发。真实发布和游戏导入有单独的验收条件。

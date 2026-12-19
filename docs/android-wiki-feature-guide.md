# Android Wiki 分层与正文校验

适用于 [`feature/wiki`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/) 的原生阅读页。新增页面先找[同类专题](README.md#wiki-功能专题)。请求调度和磁盘写入见[网络与缓存](android-wiki-network.md)，显示与交互见[公共 UI](android-wiki-ui-architecture.md)。

## 页面结构

```text
feature/wiki/<feature>/
├── <Feature>Screen.kt
├── api/
│   └── <Feature>Api.kt
├── model/
│   └── <Feature>Models.kt
├── parser/
│   └── <Feature>Parsers.kt
└── source/
    └── <Feature>RemoteSource.kt
```

`model` 放不可变数据和页面常量。带来源、说明或分区的资料用页面模型，如 `AchievementPage`。筛选、弹层和定位目标属于页面状态。小页面可合并文件，保持读取、解析、展示的职责清晰。

## source

Source 管理请求、磁盘键和发布前校验。键按内容身份隔离；旧副本无法安全重读时才升级键或迁移。普通文章优先走 [WikiParseSource](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/wiki/WikiParseSource.kt)：

| 场景 | 使用入口 | 校验要求 |
| --- | --- | --- |
| 单篇资料页 | [ReadableWikiArticle 与 WikiArticleApi](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/ReadableWikiArticle.kt) | 解析器用 `ParsedWikiPage(value, readable, complete)` 分别报告能否阅读、能否替换副本 |
| 需要同一修订的源码和 HTML | `readArticle`，需要展示部分内容时用 `readArticleWithCompleteness` | `WikiArticleRequest` 默认要 `wikitext` 和 `text` 两份视图。单视图文章明确指定 `prop` |
| 必须保留原始 HTML | `readHtml` | 只请求 `text`，必须提供 `acceptHtml`。刷新、回退和仅读盘执行同一正文校验 |
| 模板渲染、`action=ask`、`allmessages`、投票等 | 功能专用 Source | 按接口实际身份、字段和分页检查；不能套用单篇文章的页名判断 |

网络结果必须是无 MediaWiki 错误的有效响应，`parse.title` 与当前页名一致，所需视图为非空字符串。磁盘旧格式可由对应解析器识别单视图；只有维护者确认过的旧页名或缺标题格式才加入 `legacyDiskTitles`，如弦溯「物品图鉴」迁为「物资图鉴」。已提供但类型错误的标题或视图始终拒收。

### 怎样判断能否替换缓存

以本次修订的条目身份、章节和表格声明为准。核对缺失的行、重复冲突、错页和模板错误，保留可选图片、说明缺失时仍有效的条目。上游合法删项可以生成更短的新目录；没有总数或源码声明时，结构检查无法证明上游没有整段删除。少数依赖数量基线的页面须按本页专题重新取证。

1. 正文完整：网络结果可写盘，使用解析后的模型继续组装。缓存副本保持原时间。
2. 正文残缺或传输失败：优先返回通过同一校验的完整旧副本，携带本次 `fallbackKind`，不更新旧时间。
3. 没有可用副本：允许部分阅读的页面可返回 `isPartial=true`，保持可重试，禁止写入磁盘、内存和 Hub 完整快照。不能阅读时报告解析失败；传输异常保留原分类。取消始终向上传递。

回归用 [ArticlePublicationFixture](../androidApp/src/test/kotlin/com/nekolaska/calabiyau/core/wiki/ArticlePublicationFixture.kt) 替换网络和文件，复用生产选择逻辑。覆盖错页、坏正文、有／无缓存、旧副本年龄、合法删项和恢复后的再次读取。实例见[图鉴与表格](wiki-reading.md#图鉴与表格)、[卡牌](wiki-cards.md)和[分难度掉落](extraction-mode-implementation.md#掉落数据与缓存)。

## parser

解析器只处理传入的正文，返回模型和完整性诊断。图片、模块等外部依赖交给 API 或 Source。列表解析失败应保留页名和结构诊断。

- 图鉴说明和效果用 `HtmlText.detail` 读取值节点，保留块边界、行内文字和连续 `<br>` 产生的空行。Lua 等含字面换行的字段用 `preserveTextLines = true`；名称、筛选键、表头用紧凑文本。
- 标题层级用 `htmlHeadingLevel()`；保留行内边界的空白合并用 `collapseWikiWhitespace()`；`withoutWikiComments()` 排除注释及末尾未闭合注释。模式表用 `readWikiTableDeclaration` 按行读取 `{|`、`|-`、`|}`。活动表的特殊规则见[活动详情](wiki-reading.md#活动详情)。
- 固定正则在所属解析器内复用，动态字面名称使用 `Regex.escape`。不要缓存任意用户输入生成的正则。`find`、`matchEntire` 和捕获组由调用处决定。用[离线 ICU 检查](../scripts/check_android_icu_regex.py)检查可提取的字面量，动态表达式另看夹具。`ActivityDetailAndroidTest` 覆盖设备运行时。
- 画廊兼容 `a.image`、`li.gallerybox`、`resp-tabs`、普通页签及混排。按文件名、页面、分区内名称等稳定键去重。跳过装饰图，分别提取 `caption`、`description`、`obtainMethod` 和可选 `directImageUrl`。
- 对照 `data-src`、`srcset`、`src` 及协议相对和站内相对路径。`/thumb/` 地址不能直接当原图；只在明确了解 BWiki 路径格式时还原，否则按文件名补查。

## api

API 负责 IO、依赖组合、图片地址、内存与错误分类。复用 `CachedWikiApi` 或 `KeyedCachedWikiApi`，按[缓存规则](android-wiki-network.md#缓存与网络)回传 `isOffline`、`cacheAgeMs`、`isPartial` 和 `fallbackKind`。明确未收录用 `NOT_FOUND`，正文或结构拒收用 `PARSE`，网络不可用、超时、冷却等保留对应错误类型。

所有 `imageinfo` 查询带 `redirects=1`。单文件按返回页读取，批量使用 `fetchBatchImageUrls`，沿标准化和重定向结果映回原始请求名，例如 `武器-大剑.png` → `武器外观图鉴 15701001.png`。次级依赖单独缓存，`cacheOnly` 不为缺项发请求。允许先显示正文的页面可独立补图，失败时保留正文。

## Screen

普通页面使用 `rememberLoadState` 和 `ApiResourceContent`。预读走 `cacheOnly = true`，随后验证传 `allowMemoryCache = false`，确保网络有机会更新。包装模型应明确 `isDataEmpty`。加载、失败和部分可读状态见[加载与重试](android-wiki-ui-architecture.md#加载与重试)。

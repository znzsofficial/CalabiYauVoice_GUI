# Android / Windows：请求与搜索优化交接

网页已上线：[按文件名批量下载](../releases/2026-12-04-web-search.md)（`7af9d94`）、[联网提速和冷却恢复](../releases/2026-12-05-web-network.md)（`608a421`、`15fb90e`）。原生开发版的查询、缓存与解析由 `shared` 实现，Android 和 Windows 各用自己的界面与现有文件队列。

本轮原生与网页复审针对加载中切页、冷却后重查、部分成功及试听归属。网页本地修订见[单独交接](2026-12-05-web-search.md)；原生构建随 [2.3.5](../releases/2.3.5.md) 暂停发布。

## 第一批：按文件名查找与下载

**玩家路径**：打开资源下载，选「按文件名」，粘贴逗号或换行分隔的完整文件名，核对命中清单后用现有流程保存。分隔符本身属于文件名时支持英文双引号；接受 `File:` / `文件:` 前缀。普通关键词搜索继续保留现有前缀与全文两条路径，不把任一条失败当成空结果。

- [`WikiExactFileLookup.kt`](../../shared/src/commonMain/kotlin/data/WikiExactFileLookup.kt) 用 `action=query&prop=imageinfo` 查 File 命名空间，每批至多 50 个标题、6,000 个编码后的标题字符。保留输入顺序，处理规范化、重定向和分页；无效输入不会挡住合法文件名，普通词条不算文件命中。后续页或批次失败时保留已经确认的行。同一清单重查只对未查完的项沿用上次命中和勾选，并在结果中标明；已确认缺失的项立即更新。一次分页内只采用同一新旧状态的结果页。
- Android 从 [`SearchViewModel`](../../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/download/SearchViewModel.kt) 接现有下载任务；Windows 从 [`MainViewModel`](../../desktopApp/src/main/kotlin/viewmodel/MainViewModel.kt) 直接落盘。按输入名区分指向同一 URL 的别名，沿用[目录冲突、取消恢复和完整性检查](../resource-download-implementation.md)。
- 分类仍在选定角色后展开，复用原生家族种子和循环去重；同一个分支的成功响应可以短时复用。Android 角色和立绘搜索先显示名称，头像随后补载。普通文件搜索保留前缀和全文两条路径，跳过重复文件元数据请求；任一路失败仍显示为失败。

## 请求策略：公共元数据与文件传输分开

- [`PublicWikiMetadata.kt`](../../shared/src/commonMain/kotlin/data/PublicWikiMetadata.kt) 对同一 URL 的成功响应保留 60 秒，并合并在途请求。仍用 [`Call.awaitResponseText()`](../../shared/src/commonMain/kotlin/util/OkHttpDsl.kt) 保留响应头及正文取消：一个调用方退出只撤销自己的等待，最后一个调用方离开才取消网络。换词、换分类和关闭窗口均撤销旧请求的发布权。
- 正常时最多 4 个互不相同的元数据请求并行。`429`、`567`、Wiki `403`、明确的拦截页及 JSON 限流触发应用内冷却，遵守 `Retry-After` 的秒数或 HTTP 日期。排队的请求发出前会再检查，冷却结束只由一个请求探测；探测失败时短暂等待再试。查询的行和分页标记通过校验后才进入短缓存。冷却内强刷未完成时，同 URL 的旧响应失去新鲜资格；精确结果可以标明沿用，分类选择、立绘和台词索引只登记已核实的新结果。
- 原生直接读取公开 Wiki，使用独立无 Cookie 客户端，不继承网页的跨用户冷却。文件流仍用原生有界队列，`404`／`410` 只让该文件失败；登录、写入和官网平衡数据各用原来的请求边界。网页代理的 `wiki_upstream_busy` 短退避仍由[原站契约](../user-system-backend.md#8-部署与运维)维护。

## 第二批：平衡数据与角色字幕

- [平衡数据缓存](../../shared/src/commonMain/kotlin/data/BalanceRequestCache.kt) 按模式、地图、段位集合、主赛季与对比赛季区分结果；两季方向不同则是两次查询。两端复用一分钟内已校验的结果，手动刷新直查。设置加载失败时标明沿用上次的有效选项。Android 收到新主表但对比失败时保留新主表，有同条件旧对比时标明沿用；再次进入会重查，失败时仍可看上次最新主表。排名与趋势同步单赛季结果，缺数据断线，重试只补失败赛季。
- Android 从资源下载打开「角色台词」，Windows 从「浏览 → 角色台词」进入。共享 [`NativeVoiceRepository`](../../shared/src/commonMain/kotlin/data/NativeVoiceRepository.kt) 缓存解析后的章节；全文搜索会补查超过一天的台词，核实缺页只短时复用。站点 `/api/voice/cached` 按 10 个一组读取，整个预取限 2.5 秒；未命中时直查 Wiki，只有缺页或收到无法确认内容的正文才核实页面 ID。遇到限流或上游服务不可用，停止继续遍历并保留已得到的结果。重复台词按章节和原位置定位；仅点击试听时查音频，按台词中的字面文件名查询；导出 TXT 只用文本。

## 验收夹具

```text
香奈美语音-绝招BGM.mp3,香奈美语音-角色选择BGM.mp3,香奈美红皮选择角色音乐.mp3,香奈美红皮终极技能音乐.mp3,香奈美角色曲.mp3,香奈美角色曲伴奏.mp3
```

- `WikiExactFileLookupTest` 验证六个文件一批命中、输入顺序及分页错误。`PublicWikiMetadataTest` 用固定响应核对同键并发、取消、缓存与冷却。`WikiEngineCoreDownloadTest` 覆盖同 URL 别名、大小写碰撞、缺失项续跑及文件完整性。
- 本轮回归新增即时缓存命中后再次查找、冷却期间强刷与坏分页重试、部分落盘后的分类继续、取消合并保留源文件、迟到试听失效，以及新主表和旧对比各自的回退。命令和结果见 [2.3.5 发版前证据](../releases/2.3.5.md#发版前证据)。
- 首轮实现的固定夹具覆盖部分刷新、文件名碰撞、读取限额、冷却恢复、台词缺页回查、排名和趋势共用单赛季结果；计数见 [2.3.5 发版准备](../releases/2.3.5.md#发版前证据)。`NativeVoiceAndroidTest` 已编译，尚未在 Android 设备上运行。
- 固定响应另核对台词缓存有命中、缺项及被拒绝时的行为。本机匿名访问生产台词缓存接口一次返回 `403`，未重试；直连回退由固定响应验证。两端实际界面、系统保存与音频设备操作见[设备验收清单](../device-acceptance.md#当前开发版原生资源搜索与台词待验)。

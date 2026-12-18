# Android 当前架构

本文描述模块和状态归属；历版验证与产物见[发布记录](releases/README.md)，首次修复见[架构修复记录](android-architecture-fixes.md)，生产调用路径及故障回归见[二次复审](android-architecture-round-two.md)，设备待验场景见[验收清单](device-acceptance.md)。

## 模块边界

- `androidApp`：Android入口、Compose界面、Wiki解析/缓存、WebView、文件与素材工具。
- `shared`：JVM/Android共享的Wiki查询/下载、DTO、请求工具及媒体算法。没有Compose UI依赖；部分代码使用Java IO，并非iOS/JS实现。
- `desktopApp`：桌面UI、平台媒体适配、窗口与分发，调用shared公共业务。
- `downloadPage`：独立Svelte站点与Pages Worker，不属于Gradle子模块。根构建任务只是编排其构建/发布。
- `webApp`：归档原型，默认不参与Gradle构建。

依赖版本统一在 `gradle/libs.versions.toml`；网页依赖由 `downloadPage/package.json` 与锁文件维护。Android 客户端采用 `compileSdk` 37.2（Backdrop 2.0.2、Capsule 2.1.4 的最低编译平台），本地和 CI 需要 `platforms;android-37.2`。共享模块仍使用 37.0；客户端最低系统版本 25、目标版本 37。正式客户端使用 AndroidX Material 3，归档 `webApp` 的多平台 Material 3 版本另计。

`core/usage` 只接收固定类别的计数，使用独立客户端异步上传。主界面记录前台活跃，业务页面只报告结果；统计与 Wiki 身份、Cookie 和操作内容分离。数据保留及管理页见[使用统计](app-usage.md)。

### 崩溃恢复页

主进程崩溃后由 `CrashHandler` 在本机保存记录，独立报告进程按记录 ID 打开 [`CrashReportActivity`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/CrashReportActivity.kt) 的深色全屏恢复页。页面标题下依次是「发送崩溃报告」「复制崩溃日志」，并排的「反馈问题」「重新启动」，以及可选取、可滚动的完整日志。「反馈问题」复制日志并打开 GitHub，由用户决定是否提交；「重新启动」结束当前待处理报告并打开应用。

有可发送的诊断时才显示发送入口。第一次点击仅打开可滚动的内容预览；确认后才发送。成功后按钮显示「报告已发送」；失败原因留在预览内，操作显示「重试发送」，沿用同一报告编号。旧格式日志和设置里的手动测试崩溃没有发送入口。上报字段及服务器保留规则见[崩溃报告](user-system-backend.md#崩溃报告)。

## 导航与状态所有权

`MainActivity → core/navigation/MainScreen → WikiHubScreen / 下载 / 工具 / 设置 / 留言板`。

- `MainScreen` 持有抽屉、转场和页面保存域。[MainNavigationState](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/navigation/MainNavigationState.kt) 决定目的地、快捷方式去重、返回点和覆盖层；[MainDestinationPage](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/navigation/MainDestinationPage.kt) 分发页面并校验本次访问。访问身份与文件选择回调只活在本次宿主中，文件选择先消费再交付。
- Hub 由 [HubNavigation](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/hub/HubNavigation.kt) 维护访问栈和预测返回。每次入栈分配独立访问编号，重复打开同一路由也能分别恢复筛选与滚动。出栈时释放被移除页面的保存状态。旧版只记录路由的历史仍可恢复。
- `WikiHubScreen` 管理转场和页面保存域，`HubDestinations` 分发页面，`HubBrowseState` 持有列表与页签。首页搜索将静态入口、动态索引、匹配规则和加载生命周期分给 `HubSearchCatalog`、`HubSearchIndex`、`HubSearchMatching`、`HubSearchSession`。聚焦空搜索框不会请求武器列表。
- 首页保留当前访问的搜索词、角色与地图预览的筛选及位置。`HomeQuickEntries` 提供六槽配置，`HomeCharacterPreview` 和 `HomePortraitPrefetch` 分别负责展示和预取；地图预览与 `MapDirectory` 复用 `HubMapModePicker`。见[首页与设置导航](android-navigation-followup.md)。
- 简单只读页使用 `LoadState`；投票、卡组、留言等复杂业务使用独立状态类；下载由ViewModel和StateFlow承接。没有“所有页面必须改成ViewModel”的要求。
- 完整导航可通过 `WikiNativeLinks` 分流到明确匹配的原生页面；原文按钮、未知/带锚点/编辑/旧版本链接继续网页。

## Wiki 数据链路

`Screen → API → Source → OfflineCache → WikiEngine`，纯 `Parser` 将HTML/wikitext转成model。

- Screen负责展示和本地选择；API负责IO、组合依赖、错误分类和内存缓存；Source负责请求及磁盘载荷；Parser不联网。
- 图鉴条目介绍由解析器保留原文换行和段间空行。详情弹窗只负责展开与显示；名称、分类和搜索标识继续用紧凑文本。见[解析约定](android-wiki-feature-guide.md#parser)。
- `CachedWikiApi` / `KeyedCachedWikiApi` 使用版本票据：清理或新请求使旧发布失效，离线成功不成为永久内存命中。
- `OfflineCache`保留好磁盘副本，校验失败/网络失败可回退。通用JSON envelope校验不能代替业务完整性校验；各图鉴/阅读页自行审核完整结构。
- `ReadSingleFlight`合并相同读请求。旧owner取消时仍活跃的读者有界接管；当前读者自身取消必须透传。
- `LoadState`将有效网络结果置于磁盘预取之上，包括成功空结果；异常/上游取消可重试，finally只收尾当前请求。
- 角色详情、剧情故事、游戏历史、游戏 Tips、喵言喵语、BGM、联动、新人指南和三篇机制页显式接入 `RetryWikiReadOnReconnect`。只有当前 Hub 页面可交互、窗口聚焦且宿主在前台时才监听网络。系统快捷设置等短暂失焦期间，同一页面保留已确认的断网记录；切换页面或被 Wiki 浏览器覆盖时清除。确认恢复联网后，等当前读取结束，再对断网时读取的副本、网络失败或超时补读一次。`fallbackKind` 只随本次读取传递，不写进磁盘；遇到限流、条目不存在或解析失败，即使用了缓存也不自动重试。提交操作不接入。
- `WikiParseSource.readArticle` 读取正文遇到传输错误时仍先查已验证的持久副本；没有可用副本才把原异常传给调用方。联网正文不能用短缓存重置磁盘副本的年龄。
- `WikiEngine.safeGet`是suspend，底层 `awaitGetString`的取消绑定覆盖body消费和关闭。只对GET/HEAD自动重试，不重放业务写请求。
- Android 启动时由各 API 在首次使用时注册缓存清理回调。系统启动画面退场后才安排 WebView 预热、旧安装包和过期资料清理。首页负责自动选择壁纸，设置页负责手动更换。
- Android 的匿名 Wiki API 读取共用[请求间隔与冷却策略](android-core-file-manager.md#公共-wiki-请求与-567)。角色立绘、画廊和玩家装饰通过 `readSupplemental` 补查图片地址，两个并发名额中至多占一个。主动读取相同地址时可提升已排队的任务。联网验证绕过短缓存，限流或失败时保留有效磁盘副本及其年龄。
- 投票与卡组写入绑定发起时的账号会话，每次新请求前核验会话和任务状态；取消不代表已发送请求在服务器端回滚。
- Hub跨页面快照只接收完整在线结果，绑定清理代数和请求序号。搜索复用当前快照，不维护另一份永久索引；离线/部分结果重入后仍有验证机会。

## 文件与媒体

- 资源下载是固定请求快照、目录锁、长度/SHA-256验证和临时文件发布。Android清单位于内部filesDir，Desktop保留目录sidecar。
- 即使目标文件尚未写出，清单记录的名称也属于原资源。系统 APK 更新通过版本及 URL 查找 DownloadManager 中的同一任务，弹窗重新进入后先核对任务状态。
- 下载搜索首次进入才初始化；进程死亡后可明确恢复原任务，不保证后台持续执行或字节级续传。
- 素材工具按编辑会话、预览、处理和[文件发布](android-core-file-manager.md#素材工具输出)分工。首页只持有默认目录和最近一次导出结果。每个工具页持有独立的 [任务入口](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ToolJobDsl.kt)，在点击时接收一次操作，忙碌期间不排队重放。`launchToolTask` 用于导入、编辑和切换历史；`launchToolJob` 只负责导出。`withToolIo` 把取消传到同步读写和编解码循环，预览单独随输入取消。
- 图片：[ImageEditSession](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageEditSession.kt) 管理各操作独立的选图、顺序和参数。取消选择保留原稿；重选同名素材也是新的一批，旧任务只能清理自己提交的那一批。页面重建只恢复轻量选项。预览和导出共用[裁剪和九宫格坐标换算](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageCropGeometry.kt)，九宫格只在图片实际显示范围内画线，不能整除的像素按整数边界分配；[ImageExporter](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageExport.kt) 接收点击时的参数、顺序和裁剪快照。
- 音频：[AudioToolsController](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioToolsController.kt) 协调导入、[编辑操作](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioProcessing.kt)和导出。[历史控制器](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioHistoryController.kt)在新副本回读成功后才改变当前版本、裁掉重做分支；解码失败保留原编辑内容。[播放与频谱](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioPreviewController.kt)只接收当前版本最近一次重绘，退出时仅停止本页持有的播放。
- 文件管理仍受canonical根目录和lstat约束；工具输出事务与资源下载完整性清单是两种职责，不互相替代。

## WebView 与账号

- 登录入口是Wiki网页右上角的**通知按钮**。Cookie回写必须匹配原请求票据和当前会话，退出登录废止在途写入。
- `WikiNavigationPolicy`统一检查主文档入口；弹窗、文件选择、崩溃恢复由对应owner管理。
- 主窗口与弹窗同步宿主RESUMED状态；不调用影响所有WebView的全局pauseTimers。不能据此宣称JavaScript在后台完全停止。
- 留言板身份轮询限于STARTED，草稿和待确认发送按身份隔离；不可为简化文案改变重试身份。

## 原生覆盖边界

角色/武器/地图详情、装饰、PC设置、新人指南、弦化/定位/增幅网络等已有原生实现。[弦溯战线专题](extraction-mode-implementation.md)的单件抽中率按物品读取索引与分片，候选容器继续读完整池表；地图与玩法资料在原生页阅读，互动地图打开 Wiki 组件。[活动详情](android-wiki-ui-architecture.md#活动详情)原生展示可验证的规则、奖励与剧情；网页音乐、交互章节和外站活动保留原入口。

特别行动、赫尔墨斯、赛事系统仍是网页入口；视频交给外部播放入口。登录、编辑、投稿表单不因原生阅读页新增而被替代。具体名单和历史证据见[导航覆盖](wiki-navigation-coverage.md)。

## 验证和后续演进

已有纯解析、请求时序、缓存清理、输出失败、WebView owner及路由单测；完整Wiki捕获通过环境变量接入离线审计，未配置可选捕获时允许跳过。测试数量/跳过数以各次发布记录为准。

设备项集中在[验收清单](device-acceptance.md)。仅在测量证明收益时考虑复用同次解析结果、提取更多导出服务或拆分Gradle模块；现有完整性、取消、身份和导航保护必须保留。

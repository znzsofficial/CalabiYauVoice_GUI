# Android 当前架构

按模块和状态归属找代码。单页规则见[功能索引](README.md#wiki-功能专题)，构建与生产边界见[协作指南](../AGENTS.md)。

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

`MainActivity → core/navigation/MainScreen → WikiHubScreen / 下载 / 工具 / 设置 / 社区`。

- `MainScreen` 持有抽屉、转场和页面保存域。[MainNavigationState](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/navigation/MainNavigationState.kt) 决定目的地、快捷方式去重、返回点和覆盖层；[MainDestinationPage](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/navigation/MainDestinationPage.kt) 分发页面并校验本次访问。访问身份与文件选择回调只活在本次宿主中，文件选择先消费再交付。
- Hub 由 [HubNavigation](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/hub/HubNavigation.kt) 维护访问栈和预测返回。每次入栈分配独立访问编号，重复打开同一路由也能分别恢复筛选与滚动。出栈时释放被移除页面的保存状态。旧版只记录路由的历史仍可恢复。
- `WikiHubScreen` 管理转场和页面保存域，`HubDestinations` 分发页面，`HubBrowseState` 持有列表与页签。首页搜索将静态入口、动态索引、匹配规则和加载生命周期分给 `HubSearchCatalog`、`HubSearchIndex`、`HubSearchMatching`、`HubSearchSession`。
- 首页和设置的导航、保存、预取与返回条件见[导航与页面状态](android-navigation-followup.md)，预测返回和手势交接见[转场](hub-transition-stability.md)。
- 简单只读页使用 `LoadState`。投票、卡组、平衡数据、留言等有独立状态类；下载任务由 ViewModel 和 StateFlow 承接。页面只保留可恢复的选择与输入，网络和文件任务归各业务入口管理。

## Wiki 数据链路

`Screen → API → Source → OfflineCache → WikiEngine`。页面的纯解析器将 HTML 或 wikitext 转成模型。按遇到的问题定位：

| 问题 | 维护位置 |
| --- | --- |
| 错页、残页、缓存能否替换、图片链接 | [正文与解析](android-wiki-feature-guide.md#source)；[角色、武器、地图名单](wiki-list-resilience.md) |
| 超时、567、离线回退、清理后旧数据重新出现 | [请求与缓存](android-wiki-network.md) |
| 加载、重试、筛选、弹层、预览与保存 | [公共 UI 与状态](android-wiki-ui-architecture.md) |
| 资料名称、搜索和错误翻译 | [双语维护](i18n.md) |

系统启动画面退出后再预热 WebView、清理旧安装包和过期资料。首页选择自动壁纸，设置页的手动选择优先。下载、搜索和立绘的 ViewModel 在首次进入对应页面时取得，下载页和历史页共用同一 Activity 的下载状态。

## 文件与媒体

- [资源下载](resource-download-implementation.md)维护跨端目录锁、文件归属、长度及指纹校验，Android 另保存可恢复的请求。
- [文件管理](android-core-file-manager.md#文件管理)持有目录、选择与确认快照；[图片、音频和字幕](android-core-file-manager.md#文件与字幕操作)按编辑会话管理输入和导出。
- [应用更新](android-core-file-manager.md#更新提醒与安装)由 Activity 协调版本提醒和系统下载，使用独立的安装记录。

## WebView 与账号

侧栏登录、普通浏览和弹窗的宿主边界见 [WebView 与身份](android-webview-auth.md)。原生写入绑定发起时的账号与任务，页面退出后不得自动重放。侧栏和社区在 STARTED 期间订阅会话变化，草稿与待确认发送按身份隔离，见[客户端契约](user-system-backend.md#客户端契约要点)。

从 2.7.1 起，侧栏「社区」直接请求社区帖子。当前源码入口是 [MessageBoardScreen](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/community/MessageBoardScreen.kt)。导航层只负责打开、返回和登录跳转。社区的状态、组件、预览和测试归入 `feature/community`。

`BoardIdentity` 处理账号切换，`BoardPages` 管理公共分页和讨论。后台返回时先撤销私有数据和旧操作权限，重新核验同一会话后才恢复 `CommunityHistory` 的分页游标、行号和偏移。失败、退出或换人时清除定位。排查草稿、身份过期或深页返回时，先看[社区状态边界](user-system-backend.md#社区扩展默认关闭)和[本地复现步骤](../scripts/community/README.md)。

## 原生覆盖边界

完整导航按 [WikiNativeLinks](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/hub/WikiNativeLinks.kt) 分流。支持列表及例外见[原生分流](native-mechanics-pages.md#完整导航的原生分流)。特别行动、赫尔墨斯和赛事系统保留网页入口，视频交给外部播放器。原文、登录、编辑和投稿按各自入口处理。

## 验证和后续演进

按改动选择纯解析、请求时序、缓存清理、输出失败、WebView 或路由用例。整页样本见[快照索引](live-wiki-tests.md)，设备专属场景归[验收清单](device-acceptance.md)。有测量结果支持时再考虑扩大解析复用范围或拆分构建模块。

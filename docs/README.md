# 项目文档

## 从这里开始

- **安装或从源码运行**：[Android 下载站](https://wiki.nekolaska.vip/) · [中文构建说明](../README_ZH_CN.md#-构建与运行) · [English build instructions](../README.md#-build-and-run)。Windows 从源码运行。
- **接续开发**：[根协作指南](../AGENTS.md)列出命令与仓库边界。[OpenCode 开发交接](handoffs/2.6.0-opencode.md)记录 2.6.0 发布基线、源码入口和按需验证方法。
- **核对 Wiki 更新**：[站长更新巡检](live-wiki-tests.md#站长更新巡检)记录最近完整核查时间、未完成区间和续查步骤。[开发交接](handoffs/2.6.0-opencode.md#发布后的开发进度)列出本地快照与验收证据。
- **验证与发版**：[设备验收](device-acceptance.md)查看已确认反馈和需要条件的补验，[Wiki 快照测试](live-wiki-tests.md)定位数据问题，[发布清单](release-version-checklist.md)指导上线。

## 架构与基础设施

- [2.6.0 英文支持与维护](i18n-2.6.0.md)收录国际服官方术语来源、两端语言切换、双语搜索与兼容性验证方案。
- [Android 当前架构](android-architecture.md) · [视觉与组件设计规范](android-ui-design-guide.md)：找模块入口与界面约定。
- [Wiki 分层与缓存](android-wiki-feature-guide.md) · [公共 UI 与状态](android-wiki-ui-architecture.md)：页面解析、缓存、弹层与状态。
- [Android 导航与页面状态](android-navigation-followup.md)：[已读资料搜索](android-navigation-followup.md#首页已读资料搜索)、[收藏与最近浏览](android-navigation-followup.md#收藏与最近浏览)、[阅读进度](android-navigation-followup.md#本机阅读进度)、Hub 快照和图片预取。
- [Hub 转场](hub-transition-stability.md)：共享元素、预测返回和迟到回调保护。
- [缓存、网络与文件管理](android-core-file-manager.md)：[常用离线资料](android-core-file-manager.md#缓存与网络)、取消、清理代数、文件路径边界和安装包清理。
- [资源下载](resource-download-implementation.md)：按需搜索、任务恢复、完整性清单及原子下载。
- [WebView 与登录](android-webview-auth.md)：Cookie 票据、导航规则、宿主生命周期、弹窗和文件选择。
- [桌面端指南](desktop-implementation-guide.md)：Windows 窗口、媒体处理及分发。
- [下载站与网页工具](../downloadPage/README.md) · [网页端视觉与交互设计规范](web-ui-design-guide.md)：搜索、台词、Wiki 导航、视觉规范与请求调度。
- [用户系统后端](user-system-backend.md)：账号、留言/通知、崩溃报告、管理 API 和 D1 迁移。
- [Android 匿名使用统计](app-usage.md)涵盖历史总数、近 30 天趋势、留存、按版本比较 Wiki 567 与缓存回退、45 天明细归档和 D1 容量。

## Wiki 功能专题

### 指南与玩法

- [新人入坑指南](beginner-guide.md)：玩法入门、版本与下载、装备及设置建议、常见问题。
- [PC 游戏设置](pc-game-settings.md)：设置、推荐和参考表的语义边界。
- [弦化、角色定位与增幅网络](native-mechanics-pages.md)：三页原生阅读和完整导航分流。
- [移动端战斗模式](native-mechanics-pages.md#移动端战斗模式)：排位赛季时间、段位奖励入口及丘丘大作战。
- [弦溯战线](extraction-mode-implementation.md)：专题入口、单件抽中率与候选容器、弦溯装备、工坊及玩法资料。
- [裂隙与生化卡池](rift-bio-pool-followup.md)：地图、双卡表、正式分享索引。

### 图鉴与资料

- [活动与往期奖励](android-wiki-ui-architecture.md#活动详情)：原生阅读、奖励目录、原文章节及旧版活动缓存。
- [角色详情](character-detail-presentation.md)：技能、设定、关系和呈现规则。
- [武器解析](weapon-parsing-audit.md)：详情数据来源、图片文件名回退、伏闪时间轴及模式增幅。
- [武器与平衡数据导出](data-export.md)涵盖 CSV 字段、排行口径、原图校验和静态数据更新。
- [玩家装饰](player-decoration-catalogs.md)：Lua 双表/HTML 主源、获取方式、缺图和预览。
- [列表健壮性](wiki-list-resilience.md)：角色、武器和地图的身份与完整性；通用 HTML 解析与图片查询另见 [Wiki 开发指南](android-wiki-feature-guide.md)。

## 发布记录

当前 Android 版本为 [2.6.0（79）](releases/2.6.0.md)，于 2026-12-18 发布。Android 和网页支持[中英文界面与双语搜索](i18n-2.6.0.md)，Android 改进了 [Wiki 登录](android-webview-auth.md)和角色技能详情。发布记录包含 APK 指纹、部署与验证结果。历史变更见[历版发布记录](releases/README.md)，客户端下载地址和 APK 归档以 [`latest.json`](../downloadPage/downloads/latest.json) 为准。

## 历史审查与交接

<details>
<summary>查看旧方案、交接与回归证据</summary>

- [架构审查](android-architecture-fixes.md) · [二次复审](android-architecture-round-two.md) · [导航覆盖审计](wiki-navigation-coverage.md)
- [UI 实施记录与旧计划](android-ui-refactor-plan.md) · [工具视觉回退](tools-mesh-tab-surfaces.md)
- [Android／Windows 请求与搜索交接](handoffs/2026-12-05-native-request-search.md) · [网页搜索与联网交接](handoffs/2026-12-05-web-search.md) · [其他交接](handoffs/) · [旧会话快照](session-handoff.md)

</details>

## 归档与维护口径

- **现行规则**：每条详细规则只在负责该行为的专题维护。跨模块引用时链接到该处，不复制字段清单和例外条件。根协作指南只在模块入口、通用命令或跨模块规则变化时更新。
- **验证证据**：修订号、快照和测试结果归入各版本记录；设备页只保留已确认反馈与当前必要的补验。旧路径在改到对应功能时按需查阅。
- **历史资料**：交接与旧计划用于追溯；[`webApp/`](../webApp/README.md) 是归档原型，生产网页在 `downloadPage/`。

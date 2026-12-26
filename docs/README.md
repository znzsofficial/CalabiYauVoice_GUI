# 项目文档

## 从这里开始

- **安装或从源码运行**：[Android 下载站](https://wiki.nekolaska.vip/) · [中文构建说明](../README_ZH_CN.md#-构建与运行) · [English build instructions](../README.md#-build-and-run)。Windows 从源码运行。
- **接续开发**：[2.9.1 发布后交接](handoffs/2.9.1.md) · [OpenCode 接手提示词](handoffs/2.9.1.md#opencode-接手提示词) · [社区隔离验收](../scripts/community/README.md) · [协作指南与命令](../AGENTS.md)
- **核查 Wiki**：[先回放本地样本](live-wiki-tests.md#本地完整快照入口) · [联网测试与 CI](live-wiki-tests.md#怎样判断每日-ci-是否真的联网) · [站长巡检进度与断点](wiki-inspection.md)
- **验证与发版**：[设备反馈及按条件补验](device-acceptance.md) · [版本发布清单](release-version-checklist.md) · [当前版本](#发布记录)

## 架构与基础设施

| 要处理的问题 | 维护入口 |
| --- | --- |
| 模块、界面规范与语言 | [Android 架构](android-architecture.md) · [Android 视觉规范](android-ui-design-guide.md) · [双端中英文与术语](i18n.md) |
| Wiki 读错页、残页覆盖缓存 | [分层与正文校验](android-wiki-feature-guide.md) · [加载、弹层和图片保存](android-wiki-ui-architecture.md) |
| 网络失败、567、清理和重连 | [原生请求与离线资料](android-wiki-network.md) · [本机诊断](android-wiki-network.md#诊断) |
| 首页与返回 | [导航和搜索](android-navigation-followup.md) · [收藏与最近浏览](android-navigation-followup.md#收藏与最近浏览) · [阅读进度](android-navigation-followup.md#本机阅读进度) · [Hub 转场](hub-transition-stability.md) |
| 资源与本机文件 | [搜索、试听、下载与恢复](resource-download-implementation.md) · [文件管理和素材工具](android-core-file-manager.md) · [应用更新](android-core-file-manager.md#更新提醒与安装) |
| 登录、内置浏览器与账号写入 | [WebView 与 Cookie](android-webview-auth.md) · [Wiki 投票](android-webview-auth.md#wiki-写入与投票) |
| 社区与旧版留言板 | [入口与客户端职责](user-system-backend.md#社区扩展默认关闭) · [举报与审核](user-system-backend.md#社区治理) · [隔离联调与旧版对照](../scripts/community/README.md) · [开关与回退](worker-operations.md#部署与运维) |
| 桌面端与网页 | [Windows 客户端](desktop-implementation-guide.md) · [下载站与网页工具](../downloadPage/README.md) · [网页视觉规范](web-ui-design-guide.md) |
| 服务端、管理与数据 | [账号、留言、通知和崩溃报告](user-system-backend.md) · [Worker、D1 迁移与代理](worker-operations.md) · [匿名使用统计](app-usage.md) |

## Wiki 功能专题

### 指南与玩法

- [新人入坑指南](beginner-guide.md)：玩法入门、版本与下载、装备及设置建议、常见问题。
- [PC 游戏设置](pc-game-settings.md)：设置、推荐和参考表的语义边界。
- [弦化、角色定位与增幅网络](native-mechanics-pages.md)：三页原生阅读和完整导航分流。
- [移动端战斗模式](native-mechanics-pages.md#移动端战斗模式)：排位赛季时间、段位奖励入口及丘丘大作战。
- [弦溯战线](extraction-mode-implementation.md)：专题入口、单件抽中率与候选容器、弦溯装备、工坊及玩法资料。
- [超弦推进、天赋和生化卡组](wiki-cards.md)：页签加载、卡牌校验、正式分享索引与草稿提交。

### 图鉴与资料

- [活动与往期奖励](wiki-reading.md#活动详情) · [剧情与游戏历史](wiki-reading.md#剧情故事与游戏历史) · [BGM 与短句](wiki-reading.md#bgm-与短句) · [成就、印迹等图鉴](wiki-reading.md#图鉴与表格)
- [角色详情](character-detail-presentation.md)：技能、设定、关系和呈现规则。
- [武器解析](weapon-parsing-audit.md)：详情数据来源、图片文件名回退、伏闪时间轴及模式增幅。
- [主武器排行](data-export.md#主武器理论排行) · [平衡排名与趋势](data-export.md#平衡数据) · [CSV 字段和保存](data-export.md#csv-预览和保存) · [武器数据更新](data-export.md#武器数据维护)
- [玩家装饰](player-decoration-catalogs.md)：Lua 双表/HTML 主源、获取方式、缺图和预览。
- [角色、武器和地图名单](wiki-list-resilience.md)：分组、补图、分页与[维里昂裂隙](wiki-list-resilience.md#维里昂裂隙)。

## 发布记录

已发布的 Android 正式版为 [2.9.1（84）](releases/2.9.1.md)，发布于 2026-12-26。APK 指纹、部署和验证结果见[历版发布记录](releases/README.md)，下载地址及归档以 [`latest.json`](../downloadPage/downloads/latest.json) 为准。

## 历史审查与交接

<details>
<summary>查看旧方案、交接与回归证据</summary>

- [2.8.0 发布后交接](handoffs/2.8.0.md) · [2.6.0 后的开发交接](handoffs/2.6.0-opencode.md) · [社区首次联合验收](handoffs/2.6.0-opencode.md#community-acceptance) · [社区上线观察](handoffs/2.6.0-opencode.md#release-review)
- [两轮架构审查](archive/android-architecture-reviews.md) · [导航覆盖审计](archive/wiki-navigation-coverage.md) · [2.2 系列 UI 实施记录](archive/android-ui-2.2.md) · [工具视觉回退](tools-mesh-tab-surfaces.md)
- [原生请求与搜索夹具](handoffs/2026-12-05-native-request-search.md) · [网页搜索复审](handoffs/2026-12-05-web-search.md) · [按日期查交接](handoffs/)
- [2.1 系列原始会话快照](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/22e5d056371615d0a60eab4619528df904df9c8c/docs/session-handoff.md)与[整理前的专题文档](https://github.com/znzsofficial/CalabiYauVoice_GUI/tree/22e5d056371615d0a60eab4619528df904df9c8c/docs)可从 2.6.0 发布提交 `22e5d05` 追溯。

</details>

## 归档与维护口径

- **现行规则**：每条详细规则只在负责该行为的专题维护。跨模块引用时链接到该处，不复制字段清单和例外条件。根协作指南只在模块入口、通用命令或跨模块规则变化时更新。
- **验证证据**：交接页记未发布提交与验收范围，发布记录保存正式制品和上线结果。设备页区分模拟器、真机反馈和按条件补验；巡检断点只更新巡检页。
- **历史资料**：交接与旧计划用于追溯；[`webApp/`](../webApp/README.md) 是归档原型，生产网页在 `downloadPage/`。

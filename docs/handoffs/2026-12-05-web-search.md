# 网站搜索与联网优化交接 · 2026-12-05

正式入口为 [搜索](https://wiki.nekolaska.vip/search/) 和 [Wiki 导航](https://wiki.nekolaska.vip/nav/)。`56a7fca` [独立上线](../releases/2026-12-05-web-network.md#搜索与请求可靠性修复)后，`a34badc` [补发了搜索入口和导航图片](../releases/2026-12-05-web-network.md#搜索入口与导航补图)。[Android / Windows](2026-12-05-native-request-search.md) 的修订随 [2.3.5](../releases/2.3.5.md) 交付。

## 发布与验证基线

- [12 月 1 日导览](../releases/2026-12-01-web-search.md)（`6db07b9`）：聚光灯可以跳过、重播；手机提示框按可见区域居中，横屏和缩放避让目标。
- [12 月 4 日素材搜索](../releases/2026-12-04-web-search.md)（`7af9d94`）：入口拍平，加入按文件名下载，普通搜索先显示标题。正式站用香奈美六首 MP3 验证一次查齐，ZIP 的文件名、大小和 CRC 均通过；测试清单见[原生交接](2026-12-05-native-request-search.md#验收夹具)。
- [12 月 5 日联网提速和恢复修复](../releases/2026-12-05-web-network.md)（`608a421`、`15fb90e`）：当时部署至 [Pages `42f96517`](https://42f96517.calabiyauwiki.pages.dev)。生产已应用 `0014` 崩溃报告迁移；之后的修复没有新迁移。此次网站独立部署沿用 [2.3.4（71）](../releases/2.3.4.md) APK。
- `15fb90e` 本地通过类型检查和构建、搜索 88 项、导航 11 项、Worker 72 项。本地浏览器夹具另外核对：角色列表不先查 Wiki，首次开角色一次查询、刷新后复用台词、TXT 导出零音频请求；分类首屏一次查询；关闭壁纸没有壁纸请求；返回同一平衡筛选不额外查询。主站核对的是新版资源、台词缓存、崩溃接口的错误响应与 APK 下载，不把本地夹具当作线上耗时实测。Worker 收到取消信号后的释放已用本地夹具验证，未在生产主动触发 567 或真实连接中断。

## 接续时从哪里读

- **搜索界面与导览**：从 [`SearchApp.svelte`](../../downloadPage/src/search/SearchApp.svelte)、[`searchExperience.ts`](../../downloadPage/src/search/searchExperience.ts)、[`SearchTour.svelte`](../../downloadPage/src/search/SearchTour.svelte) 入手。语音字幕保持首位与默认入口，旧 `?q=` 链接继续进入 Wiki 搜索。四个任务直接出现在首屏，分类、排序等作为次要操作。操作教学集中在可跳过的导览；常规界面使用功能名和状态，按钮不用下划线。
- **搜索、语音与导航请求**：现行规则见[下载站搜索](../android-navigation-followup.md#下载站搜索)。已知文件名直接批量查地址；普通搜索和分类先展示，详情随后加载。语音全文与详情共用章节缓存，字幕单独导出不拉音频；命中按章节和台词内容定位。无缓存的角色详情仍需向 Wiki 请求。导航图片按视口补载，关闭壁纸时不自动查询；平衡数据相同条件复用 60 秒，手动刷新仍联网。
- **冷却与部署**：现行契约见[后端运维](../user-system-backend.md#8-部署与运维)，实现见 [`proxy.js`](../../downloadPage/src/api/proxy.js) 和 [`wikiUpstreamGate.js`](../../downloadPage/src/api/wikiUpstreamGate.js)。缓存命中优先；上游拒绝访问按主机共享冷却，到期只放一个探测。普通文件 `404` / `410` 不延长冷却；忙碌、明确冷却与共享状态不可用分开处理。下一次发布先按[发布清单](../release-version-checklist.md)核对改动范围与是否需要迁移。

## 本地复审

- 网页确认需要修复的是分页完整性、重复查找、跨界面试听和部分下载反馈。按文件名的重查会废止旧浏览器缓存，确认缺失不会被较旧的续页覆盖；部分 ZIP 内有成功文件与失败明细。Android 查找按钮失效和 Windows WAV 取消后的源文件处理属于[原生端复审](2026-12-05-native-request-search.md)。
- 平衡弹窗原先同条件刷新已会写入新结果，未出现原生端的重开退回旧主表。本地改动把错误分为筛选设置、主赛季和对比赛季；重查失败时只留同条件已验证的主表。筛选设置复查失败后仍可使用上次选项，恢复后保留依然有效的选择。
- Worker 沿用现有公开缓存和 D1 状态表；新增校验与重试没有数据库迁移。导航补图走完 `imageinfo` 分页后再确认并写缓存，离开可见区域的分组不继续翻页。
- `pnpm test:search` 104 项、`pnpm test:nav` 13 项、`pnpm test:balance` 15 项、`pnpm test:worker` 76 项通过，无跳过。类型检查无错误或警告，站点和 Worker 构建成功。
- 本地 Edge（390px，固定响应）实走「按文件名下载」：第一页分页异常仍显示已找到的文件，重查发送刷新请求；两项命中后注入其中一项 `410`，实际下载的 ZIP 保留成功文件，并在 `_download_failed.txt` 列出失败的文件名。未访问生产接口。

## 验证边界与未排期

- **生产验证**：取消回源及冷却恢复的生产行为在实际故障时核对。本地夹具的请求与时间证据不作为线上耗时；原生系统保存、实际播放按[设备验收清单](../device-acceptance.md)记录。
- **网页未排期**：台词命中加载更多、关键词高亮、索引字段预计算、URL 状态同步与最近搜索。健康态的跨用户请求合并和队列也未排期。

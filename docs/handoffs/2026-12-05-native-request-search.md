# Android / Windows：请求与搜索优化交接

网页已上线：[按文件名批量下载](../releases/2026-12-04-web-search.md)（`7af9d94`）、[联网提速和冷却恢复](../releases/2026-12-05-web-network.md)（`608a421`、`15fb90e`）。下列是原生端实施顺序。优先在 `shared` 一次实现，两端复用既有界面、网络客户端和下载任务，不改动正式网页。

## 第一批：按文件名查找与下载

**玩家路径**：打开资源下载，选「按文件名」，粘贴逗号或换行分隔的完整文件名，核对命中清单后用现有流程保存。分隔符本身属于文件名时支持英文双引号；接受 `File:` / `文件:` 前缀。普通关键词搜索继续保留现有前缀与全文两条路径，不把任一条失败当成空结果。

- 查询实现在 [`shared/data/WikiEngineCore.kt`](../../shared/src/commonMain/kotlin/data/WikiEngineCore.kt)。对照网页 [`exactFileLookup.ts`](../../downloadPage/src/search/exactFileLookup.ts)：通过 `action=query&prop=imageinfo` 查询 File 命名空间，每批最多 50 个标题并限制编码后的请求长度，保留输入顺序，处理规范化、重定向和分页。重定向到普通词条不能当成文件命中；后一批或后续分页失败时保留已确认的结果，区分未找到、无效和未完成查询。使得六个短文件名只发一次元数据请求。
- Android 接入 [`SearchViewModel`](../../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/download/SearchViewModel.kt) 和 [`WikiEngine`](../../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/wiki/WikiEngine.kt)；Windows 接入 [`MainViewModel`](../../desktopApp/src/main/kotlin/viewmodel/MainViewModel.kt) 和 [`WikiEngine`](../../desktopApp/src/main/kotlin/data/WikiEngine.kt)。已解析的文件交给既有下载任务，保留 [目录冲突、取消恢复和完整性检查](../resource-download-implementation.md)。已完成的文件不重下，取消不发布旧请求结果；大小写冲突在 Windows 解压或落盘时不能互相覆盖。
- 原生分类目前已在选定角色后展开。先测请求数；按需缓存已查分支，复用现有家族种子、循环去重和失败重试，别用网页的主分类判定替代原生分组。普通搜索优化优先看去重和取消，避免为首屏无条件扫完后续分页和装饰图片；分阶段展示只能在不破坏现有选择及完整性语义的前提下引入。

## 请求策略：公共元数据与文件传输分开

- 在两端共用的公共 Wiki 请求边界做短时成功缓存和同键并发合并。先复用 [`OkHttpDsl.kt`](../../shared/src/commonMain/kotlin/util/OkHttpDsl.kt) 的 `Call.awaitResponseText()`，它保留响应头且在读取正文时仍能响应协程取消。合并后单个调用方取消只撤销自己的等待，最后一个等待者离开才取消底层调用；换词、换分类或关闭窗口不允许迟到结果写回。
- `429`、`567`、确认来自 Wiki 的 `403` 或 Wiki JSON 限流码触发暂停；遇 `Retry-After`（秒数或 HTTP 日期）就遵守。冷却时读上次成功的公共缓存，停止预取、自动回退和后续批次。可参考 [`wikiRequestScheduler.ts`](../../downloadPage/src/search/wikiRequestScheduler.ts) 和 [Worker 契约](../user-system-backend.md#8-部署与运维)；原生直连不会自动获得网页跨用户冷却，也不要把登录、投票或其它带 Cookie 的请求转发给公共代理。
- 普通 `404` / `410` 只表示该文件缺失。若使用本站代理，`wiki_upstream_busy` 是短暂忙碌，最多按 `Retry-After` 等 2 秒再试一次；失败只记这一项，真实 `wiki_upstream_cooldown` 才停止后续回源。下载继续沿用原生的独立有界队列，不套用元数据间隔。暂不升级依赖、增加后台服务或强制切换到站内代理。

## 第二批：平衡数据与角色字幕

- 平衡数据复用相同的查询结果。键包含模式、地图、排序去重后的段位集合、主赛季与对比赛季；两季方向不能调换。成功结果可短缓存，手动刷新直查；错误、缺失字段和正常无数据分别处理。保留 Android 的趋势缓存、排行与趋势的协程取消，以及桌面端的 Compose 请求取消。参考网页 [`balanceRequests.ts`](../../downloadPage/src/balanceRequests.ts)、Android `BalanceScreenState` / `BalanceTrendState`、Windows [`BalanceDataWindow`](../../desktopApp/src/main/kotlin/ui/screens/BalanceDataWindow.kt)。
- 角色台词试听、全文查询和仅导出 TXT 都需要原生界面接入，单独交付。复用版本化角色目录和解析后的台词章节数据，设计成与站点可共用的结构；现有 [`/api/voice/cached`](../android-navigation-followup.md#下载站搜索) 只返回边缘缓存命中的页面，缺项不能当作不存在。全文命中按章节和完整台词定位，不依赖旧行号；仅导出字幕不请求音频。网页端的壁纸和图片预取只作为按需策略参考。

## 验收夹具

```text
香奈美语音-绝招BGM.mp3,香奈美语音-角色选择BGM.mp3,香奈美红皮选择角色音乐.mp3,香奈美红皮终极技能音乐.mp3,香奈美角色曲.mp3,香奈美角色曲伴奏.mp3
```

- 用固定响应在 `WikiEngineCoreQueryTest` 验证六个文件一批命中、顺序和文件名保留；再模拟分页出错、同键并发、取消和冷却。使用 `WikiEngineCoreDownloadTest` 覆盖规格化名称、文件完整性和下载时的取消。
- Android 与 Windows 各走一遍正常界面：粘贴 → 查找 → 下载；快切查询后旧结果不回填，重复相同查询不额外联网，手动刷新会重新查。平衡数据分别核对切换与刷新产生的请求数。需要联网核对时只用少量公开样本，出现限制即停止。

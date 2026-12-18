# 网页端视觉与交互设计规范

> [!IMPORTANT]
> **修改授权约束**：本文为已定版的网页端（`downloadPage/`）视觉与交互规范基线。修改本文中的双语域划分、设计 Token、组件约定或设计红线前，**必须先征得用户明确授权**，禁止在开发或文档整理过程中擅自修改。

本文是 `downloadPage/` 正式网页站点的视觉语言、颜色 Token、组件与交互红线的现行规范。改动主站、平衡数据弹窗、资源搜索、Wiki 导航或管理后台 UI 前先读本文；功能架构与请求调度见 [下载站与网页工具](../downloadPage/README.md)，后端接口与数据表见 [用户系统后端](user-system-backend.md) 和 [使用统计](app-usage.md)。归档的 `webApp/` 原型不适用本规范。

---

## 1. 双视觉语域与页面归属

网页端以 [base.css](../downloadPage/base.css) 的 **Hue-255 冷静中性阶 + Hue-220 弦化青蓝品牌色** 为共同底座，按任务气质拆分为两套明确语域。**同一页面内保持单一语域，禁止在工具或后台页堆砌营销炫技效果。**

| 语域 | 适用页面 | 核心气质与视觉边界 |
| --- | --- | --- |
| **A · Brand Showcase（品牌展陈）** | 主站（`/`，[App.svelte](../downloadPage/src/App.svelte) + [download.css](../downloadPage/download.css)） | 服务首次访问与版本分发：紧扣卡拉彼丘「弦化 / 折纸几何 / 战术蓝图」气质，允许克制的顶部环境光弧、微点阵蓝图背景与编辑排版式 Release Ledger。同一功能入口在主流程中只出现一次，禁止堆砌多层嵌套伪控制台、纯装饰英文遥测标（`ONLINE`/`LIVE`）及假波形/假比例条等微型展品。 |
| **B · Product Register（精工工具）** | 平衡数据弹窗（[BalanceDialog.svelte](../downloadPage/src/BalanceDialog.svelte)）、资源搜索（`/search/`）、Wiki 导航（`/nav/`）、管理后台（`/admin.html`） | 服务高频检索、试听、打包下载与运维管理：以信息密度、扫描速度、对比度与可预测交互为最高优先级。采用清晰边界（`1px solid var(--border)`）、紧凑层阶、等宽数字（`tabular-nums`）与低噪状态反馈。 |

---

## 2. 色彩、字体与共享 Token 体系

所有正式页面（除独立单文件 `/admin.html` 同源内联同一套 OKLCH 令牌外）共享 [base.css](../downloadPage/base.css) 中的 CSS 变量；页面样式表**禁止新增未定义回退（如脱离语义的硬编码 `#hex`、`rgb()`）**，仅允许在照片深色遮罩（`rgba(9, 12, 18, ...)`）、深底纯白字（`#ffffff`）及壁纸 Canvas 取色（`rgb(var(--wp-tint))`）中使用非令牌色。

### 2.1 中性面与品牌色

| 用途 | 变量 | 说明 |
| --- | --- | --- |
| 背景与表面 | `--background`、`--card`、`--surface-subtle`、`--surface-hover` | Hue-255 冷却灰 OKLCH 色阶，声明 `color-scheme: light dark` 自动适配系统明暗模式。 |
| 边框与分割线 | `--border`、`--border-strong`、`--input` | 以 `1px` 细线建立结构边界，避免多层卡片嵌套边框与大弥散投影。 |
| 文本层级 | `--foreground`、`--muted-foreground` | 正文与次要文字在明暗模式下均须满足 WCAG AA（≥ 4.5:1），禁止再用额外 `opacity` 衰减正文字色。 |
| 主操作与强调 | `--primary` / `--primary-foreground`、`--brand-accent` / `--brand-accent-soft` / `--brand-accent-ink` | 主 CTA 使用实心高对比填充，不使用半透明毛玻璃主按钮；聚焦环 `--ring` 复用 `--brand-accent`。 |
| 语义状态色 | `--success` / `--success-bg`、`--warn` / `--warn-bg`、`--danger` / `--danger-bg`（别名 `--destructive`） | 成功、警告/待查、错误/缺失严格走语义令牌。 |

### 2.2 游戏阵营色（单一真源）

4 大阵营识别色统一定义于 [base.css](../downloadPage/base.css)，主站与 Wiki 导航直接复用，**禁止在各页面重复手写色值，也禁止再为普通分组编造彩虹色**：

- `--faction-opal`（欧泊）
- `--faction-scissors`（剪刀手）
- `--faction-urbino`（乌尔比诺）
- `--faction-crystalline`（晶源体）

### 2.3 排版与数字秩序

- **用布局表达信息层级**。先删掉与标题或操作重复的说明。列表标题、状态、日期、数量和大小使用语义独立的元素，借助间距、对齐和字重组织，窄屏可分行。不要把这些字段用间隔号、竖线、连续括号、逗号或成排徽章拼成一行。
- **保持自然阅读顺序**。状态要有可访问的文字语义，不能只靠颜色。操作提示与错误消息写成自然的本地化句子。检查中英文、360px 窄屏和长内容，确保辅助信息不会挤掉主要操作。
- **保留来源格式**。人名、引文、模板、匹配键和 CSV 中有意义的标点保持原样。展示层独立组织字段，避免全局替换影响搜索、导出或原文。

- **字体栈**：`--font-sans` 完整覆盖中文字体（`PingFang SC` / `Hiragino Sans GB` / `Microsoft YaHei`），`--mono` 用于版本号、序号（`01`、`02`）、文件大小、胜率/计数与代码日志。
- **最小字号**：正文 ≥ `0.8125rem–0.875rem`，辅助标签/徽章不得低于 `11px–12px`（`0.6875rem–0.75rem`）。
- **等宽数字**：版本号、命中总数、进度百分比、胜率/Ban 率、并发数、分页与统计图表一律启用 `font-variant-numeric: tabular-nums`。

---

## 3. 组件、媒体与交互约定

### 3.1 弹层与原生 `<dialog>`

- 全站模态框（灯箱 `Lightbox`、分类文件弹窗 `CategoryFileDialog`、语音详情 `VoiceCharacterDialog`、管理后台确认/输入弹窗）优先使用原生 `<dialog>` + `showModal()`，依托浏览器 top-layer、Escape 关闭与焦点管理，禁止用高 `z-index` 手工堆叠模拟遮罩。
- 后台管理与工具页禁止使用浏览器原生 `alert()` / `confirm()` / `prompt()`。
- 弹窗内部滚动区与顶部搜索/工具栏拆分为独立兄弟容器，避免 `position: sticky` 吸顶条与分组标题相互遮挡；移动端全屏弹窗使用 `100dvh` 防止地址栏裁切。

### 3.2 头像、图片与壁纸呈现

- **圆形头像禁止强加方形/切角裁切框**：BWiki 角色头像素材（`角色头像.png`）本身为透明底圆形图，Wiki 导航角色卡片（`.char-avatar-frame`）与顶部生日条寿星头像（`.bday-inline-icon.has-portrait`）必须保持 **`border-radius: 50%` 圆形环框**，禁止对其施加方形或 `clip-path` 切角裁切。主站 `/balance-avatars/*.webp` 为矩形/胸像图，可保持规整圆角方框。
- **缩略图与懒加载**：列表中 48×48 等小尺寸缩略图必须请求对应尺寸 `thumburl`（如 `iiurlwidth=120`），禁止直接把数 MB 原图塞进小图框；列表图片统一带 `loading="lazy"`、`decoding="async"` 与显式宽高避免布局抖动。
- **壁纸模式可读性与切换**：
  - 导航页切换壁纸先预加载并 `decode()`，再以双层 crossfade 淡入（禁止整图压暗闪烁）。
  - 开启壁纸时，内容卡片、输入区与悬浮分类栏保持实底 `var(--card)`；遮罩渐变允许顶部适度透出壁纸氛围，但正文区须保持高对比可读。
  - **地图与武器素材展示**：已拉取的地图图在导航页使用 `16:9` 实景卡片网格；透明/浅色武器 PNG 置于统一尺寸的深色中性衬底托盘（`.weapon-silhouette-tray`）以兼顾浅色与暗色模式。

### 3.3 性能、搜索体验与容错红线

- **反模板化与性能禁区**：
  - 严禁彩虹极光渐变块、3D 滚动透视背景网格、SVG `feTurbulence` 噪点滤镜与常驻无限循环 `requestAnimationFrame` 装饰动画。
  - 单页 `backdrop-filter` 数量严格控制在 **≤ 2 处**（仅限壁纸顶栏与模态遮罩），禁止给普通卡片、列表或悬浮胶囊批量加毛玻璃模糊。
  - 鼠标微光边框（`--mx`/`--my`）仅在 `@media (hover: hover) and (pointer: fine)` 下通过事件更新 CSS 变量，不启动 `rAF`；阅读进度细线优先采用纯 CSS `@supports (animation-timeline: scroll())`。
- **搜索页易用性与请求保护**：
  - 首次访问不自动弹出功能导览（保留手动「使用指引」入口）。
  - 搜索联想优先输出 **0ms 本地角色/别名建议**（[searchAliases.ts](../downloadPage/src/nav/searchAliases.ts)）；远程 `prefixsearch` 延迟触发（`650ms`），本地命中充足或粘贴文件名时不再发起远程联想，避免抢占 `6.5s` Wiki 请求通道。
  - Cloudflare Edge Cache 新鲜命中返回 `X-Wiki-Cache: hit` 并豁免客户端 `6.5s` 冷却；代理上游超时（`15s`）与前端搜索超时（`18s`）错开 3 秒；超时/失败卡片提供直达原 Wiki 词条、切去角色语音与携带 `?q=` 跳转 Wiki 导航页本地秒搜的快捷兜底。
  - 重型弹窗（语音详情、分类文件、灯箱、导览）与 `jszip` 按需动态 `import()`；长列表（分类文件、台词列表）采用渐进渲染，弹窗内搜索加防抖，WAV 批量导出复用单个 `AudioContext`。

### 3.4 无障碍与响应式底线

- 所有可交互控件必须具备清晰的 `:focus-visible` 焦点环、`aria-label`（纯图标按钮）与 `:disabled` 状态。
- 全部自定义入场/悬停/加载动效须在 `@media (prefers-reduced-motion: reduce)` 中收敛或关闭，JS 滚动同步遵循 `prefersReducedMotion()`。
- CSS 媒体查询保持**从宽到窄降序排列**（如 `900px` → `768px` → `640px` → `480px` → `420px`），避免窄屏规则被后置宽屏规则覆盖；`360px` 极窄屏顶栏与操作区不得横向溢出，移动端底部动作条需预留 `env(safe-area-inset-bottom)` 与列表底部安全边距。
- **移动端主站降噪**：窄屏（`≤ 640px`）下收敛或隐藏大尺寸背景水印与对角装饰线，将在线工具入口收拢为单层容器内的紧凑分隔列表行，确保首屏与紧邻区域直接呈现下载主操作与核心入口，避免多张高大装饰卡片垂直堆叠。

---

## 4. 变更与验证约定

- 改动 `downloadPage/` 任何页面或样式后，至少在 `downloadPage/` 下执行 `pnpm check`（0 错误 0 警告）与 `pnpm build`（客户端与 Worker 均编译通过）；涉及 Worker 代理、缓存、搜索请求调度或管理 API 逻辑时补跑 `pnpm test:worker` / `pnpm test:search`。
- 禁止手改 `downloadPage/dist/` 构建产物；线上发布流程统一遵循 [版本发布清单](release-version-checklist.md)。

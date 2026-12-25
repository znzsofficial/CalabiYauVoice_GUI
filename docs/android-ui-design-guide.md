# Android 视觉与组件设计规范

> [!IMPORTANT]
> **修改授权约束**：本文为已定版的 Android 视觉规范基线。修改本文中的视觉语域划分、设计 Token、组件约定或设计红线前，**必须先征得用户明确授权**，禁止在开发或文档整理过程中擅自修改。

本文是 Android 客户端视觉语言、语域归属、公共原语与设计红线的现行规范。改动首页、图鉴、详情、阅读页、数据页、设置或下载工具 UI 前先读本文；公共状态与业务编排见[公共 UI 与状态](android-wiki-ui-architecture.md)，页面恢复与导航见[导航与页面状态](android-navigation-followup.md)，真机待验项见[设备验收清单](device-acceptance.md)。

---

## 1. 视觉体系与页面语域归属

客户端以 **Material 3 Expressive（Material Kolor 动态色）+ G2 连续圆角（`smoothCornerShape`）+ 液态玻璃（`kyant.backdrop`）** 为共同底座，不引入第二套 UI 框架，也不硬编码破坏深浅色或 AMOLED 模式的背景／文字色。

页面按核心任务划分为两套视觉语域，**同类页面及同页多页签必须保持同一语域，不得混拼或半途切风**：

| 语域 | 核心气质 | 容器与层级特征 |
| --- | --- | --- |
| **A · 柔光画册**（MD3 Expressive 立体层级） | 呼吸感、图文展台、立绘与原画为主角 | **无硬边框**；以 `surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh` 柔和色阶和 `18dp–24dp` G2 大圆角建立层次。 |
| **B · 战术情报**（卡丘科幻精工终端） | 利落线框、数值秩序、高频比对与操作 | 统一 `12dp–14dp` 紧凑连续圆角、`1dp` 克制细线边框（`outlineVariant` ~55%）、Hero 与重点卡顶部 **`2dp` 强调顶线**、`10dp` 细框图标底与等宽数字（`tnum`）。 |

### 1.1 全站页面归属矩阵

| 页面／功能区 | 主语域 | 局部借用 | 底面与壁纸策略 |
| --- | :---: | --- | --- |
| Wiki Hub 首页、二级聚合页 | **A** | 无 | Hub 壁纸 + `rememberHubPanelMaterial` / `hubPanelGlass` |
| 社区（广场、板块、讨论详情、发帖、消息、我的、用户资料弹层）与账号资料编辑 | **A** | 计数、时间与字数开启 `tnum` | 非壁纸区，顶栏、Tab 与主体统一 `background` |
| 角色／武器／地图一览、图鉴（道具、时装、武器外观、玩家装饰、活动）、成就 | **A** | 计数与等级开启 `tnum` | Hub 壁纸透明底或统一浅透底板（见 §2.3） |
| 角色详情、武器详情（含弦溯页签）、地图详情、图鉴详情弹层、超弦体天赋 | **A** | 武器基础参数／伤害表／弦溯参数借用 `TacticalSpecTile` 与 `tnum` | 常规主题实底（顶图保留画册展台或满宽立绘） |
| 原生阅读页（新人指南、玩法系统、弦化、超弦体定位、弦能增幅网络、玩家等级、游戏 Tips、喵言喵语、战斗模式／移动端战斗模式） | **A** | 弦能增幅网络能量表、玩家等级经验表借用 `TacticalSpecTile` 与 `tnum` | 统一 `WikiReadingScaffold` 通栏渐隐底（见 §2.3） |
| 设置全套（首页与全部子页） | **B** | 无 | 非壁纸区，顶栏与主体统一 `background` |
| 弦溯战线（专题入口、掉落查询、物资／配件、枪械／防具、工坊及详情弹层） | **B** | 无 | 专题 Hub 保留壁纸与玻璃终端；其余子页走 B 语域实底 |
| 平衡数据（排名与趋势） | **B** | 无 | 顶栏、页签与主体统一主题底色 |
| PC 游戏设置 | **B** | 无 | `WikiReadingScaffold(reference = true)` 通栏阅读底 |
| 生化卡牌与卡组、超弦推进卡牌 | **B** | 保留卡牌原画展台 | 透明 Scaffold + 同层顶栏／Tab 底板适配壁纸 |
| 资源下载（分类、文件搜索、精确文件名查询、角色台词、下载历史） | **B** | 仅「立绘」Tab 保持 **A** 柔光画册 | 非壁纸区，顶栏与主体统一 `background` |
| 素材工具、文件管理 | 见 §4.7 | 遵循既有回退边界，不引入 Mesh 或顶栏遮罩 | 非壁纸区，保持简洁 `background` 底面 |

### 1.2 选型与局部借用原则

- **整页采用 B「战术情报」**：核心任务是查数值排名、比对参数档位、配卡算点、开关配置或高频检索下载，且页面不以大幅原画为主角时采用。
- **整页保持 A「柔光画册」**：以壁纸、角色立绘、皮肤原画、地图插画、勋章展台或剧情长文为主角时采用，禁止整页套用 `1dp` 硬边框或 `2dp` 顶线破坏画册呼吸感。
- **A 内局部借用 B 规格表**：图文混合详情页或资料页外层保持 A 语域柔光卡片，内部的纯数值矩阵或键值对网格（如武器伤害／参数、弦能增幅网络能量表、玩家等级经验表）直接复用 `TacticalSpecTile` 与 `tacticalTabular()`。
- **A/B 共享交互壳层边界**：顶栏底色与高度、Tab 栏与指示器、搜索栏、底部弹层外壳（`WikiSheetFrame`）、加载骨架、错误卡与空态节奏在全站保持一致；A/B 语域差异只落在**内容卡片本体与局部数值组件**上，避免因弹层、控件和空态双轨并行而产生“两个 App 拼在一起”的割裂感。

---

## 2. 跨语域共用底座与基础规则

以下规则同时适用于语域 A 与语域 B，新增或重构任意页面均须遵守。

### 2.1 形状、色阶、Token 速查与对比度

- **统一 G2 连续圆角**：卡片、图槽、芯片、输入框、弹层与胶囊统一使用 `smoothCornerShape`、`AppShapes` 或 `TacticalStyle`，**禁止新增原生 `RoundedCornerShape`**（头像、下拉框、芯片均包含在内）。`AppTheme.appShapes` 直接复用 `AppShapes.*Radius`，避免两处重复写数字。

| 语义层 | 语域 A（`AppShapes`） | 语域 B（`TacticalStyle`） | 共用尺寸 / 锚点（`AppSizes` / `CommonComponents`） |
| --- | --- | --- | --- |
| 底部弹层 / 弹窗 | `sheet (28dp)` / `dialog (28dp)` | 复用 `WikiSheetFrame`（`28dp`） | 统一手柄与 `tonalElevation = 0.dp` |
| 主卡片 / 展台 | `card (24dp)` / `detailCard (22dp)` / `mediaCard (20dp)` / `showcaseCard (18dp)` | `card (14dp)` + `1dp` 细框 | `AccentDot` 统一 `6dp CircleShape` 普通圆点 |
| 次级 / 内嵌卡 | `compactCard (16dp)` / `sectionIcon (14dp)` | `compactCard (12dp)` / `tile (10dp)` | `touchTarget = 48dp`、`iconFrame = 36dp` |
| 菜单 / 芯片 / 徽标 | `chip (12dp)` / `badge (8dp)` / `pill (6dp)` / `capsule` | `badge (8dp)` / `pill (6dp)` | `AppTabRow` 短胶囊指示器（`3dp` 高）、`AppDropdownMenu` 统一 `compactCard` |

> `TacticalStyle` 的圆角常量均直接委托 `AppShapes.*Radius`，`AppTheme.appShapes` 亦直接引用 `AppShapes.*Radius`，保持单一事实源。
- **禁止破坏主题的硬编码色**：不得写死纯白／纯黑背景或固定浅色文字导致深色、AMOLED 或动态配色失真；确需覆盖亮／暗图的角标（如大图预览关闭钮、磨砂品质胶囊）统一使用公共暗色磨砂样式并保证可读性。
- **成对使用容器色与前景色**：高亮胶囊、选中态标签或强调条使用 `primaryContainer` / `secondaryContainer` / `tertiaryContainer` 时，前景文字必须配对使用 `onPrimaryContainer` / `onSecondaryContainer` / `onTertiaryContainer`，**禁止用 `primary` 直接叠在半透明 `primaryContainer` 上**（动态种子色或 AMOLED 下对比度不足）。
- **品质色独立且分深浅明度**：各模式品质体系不跨图鉴强行换算；在浅色／深色模式下为品质顶线、色点与标签提供经过明度校准的色值，避免浅色底上出现低对比刺眼高亮色。

### 2.2 排版、等宽数字与窄屏大字号

- **先区分信息层级，再写文案**。标题说明对象，辅助文字只补充用户做决定所需的信息。入口已有明确标题时省去重复说明，例如「发布页」下只显示域名。不要用间隔号、竖线、连续括号、逗号或一串 Chip 将多个独立字段串成副标题。
- **状态与数值分开呈现**。未读用形状和字重区分，并用读屏语义传达状态。日期与容量分别排版，窄屏允许换行。只有可操作的筛选项或确实需要突出辨识的分类才使用标签。完整句子按各语言自然表达。
- **区分展示与数据**。保留人名、专名、引文、解析键和 CSV 的原始标点。对结构化来源中的组合标签，在展示层拆分主次信息，禁止对全文统一替换。审查时检查中英文、窄屏、大字号及读屏顺序。

- **数值一律开启 `tnum`**：所有胜率、KD、伤害、倍率、价格、冷却秒数、百分比、进度、计数、等级、经验值、版本号、文件大小、时间与槽位序号均使用 `TextStyle.tacticalTabular()`（`fontFeatureSettings = "tnum"`），不再各处手写 `copy(fontFeatureSettings = "tnum")`。
- **禁止硬编码固定 `sp` 行高**：正文与说明文字跟随主题行高或使用 `em` 相对行高，防止系统 `fontScale = 1.5f` 时多行文本上下粘连。
- **320dp 窄屏与大字号（`1.5×`）降级**：
  - 网格与多列瓦片按 `maxWidth / fontScale` 动态降列（2 列网格或双列价格阈值留足余量，避免 `320dp / 1.5` 仍强行挤成两列导致频繁拆字或省略号截断数值）。
  - 标题行含附加开关、计数或筛选按钮时使用 `FlowRow` 或自然换行，禁止固定 `Row` 把长标题压成竖条。
  - 长单行信息优先自然语句或换行，少用中点硬拼；数值与单位（如 `12.5%`、`800 发/分`）作为一个整体换行，不拆开数字与 `%`。

### 2.3 顶栏、页签、底面与转场

- **非壁纸页底色统一**：社区、设置、资源下载、下载历史等非 Hub 壁纸页面，`Scaffold`、`TopAppBar` 与页签容器统一使用 `MaterialTheme.colorScheme.background`，消除顶栏、页签、底部操作条与正文间的生硬灰带。
- **阅读底面（`WikiReadingScaffold`）**：PC 游戏设置、玩家等级、新人指南、玩法系统、弦化／超弦体定位／弦能增幅网络、游戏 Tips、喵言喵语及战斗模式共用 `WikiReadingScaffold`：
  - 手机端阅读底必须**通栏**；有壁纸时壁纸在顶栏下整宽可见，从实测顶栏高度自然淡入正文，禁止在手机端套桌面式居中衬底挤出两侧狭长壁纸条。
  - 宽屏可收正文行宽（常规 `720dp`、参考数据页 `reference = true` 为 `780dp`），正文区不额外叠一层更窄的 `widthIn` 导致与顶栏左右错位。
  - 无壁纸走同一主题实底；有壁纸时按最不利壁纸亮度保护 4.5:1 对比，实底偏淡的主题强调色回退至可读正文色。
- **跨页签（Tab）视觉一致**：同页多个 Tab 切换时，顶栏底色、Tab 容器底色、指示器样式与页面水平外边距必须保持一致，不得切 Tab 发生色带、边距或指示器跳变；未选中 Tab 文字使用 `onSurfaceVariant`，与选中态 `primary` 明确区分主次。主 Tab 栏统一复用 `AppTabRow`（`AppTabIndicator` 圆形胶囊短指示器、`AppTabDivider`），可滚动 Tab 统一使用 `PrimaryScrollableTabRow` + `AppTabIndicator`，不再混用默认 `SecondaryIndicator` 或 `SecondaryScrollableTabRow`。
- **共享元素转场**：仅图像节点自身参与 `sharedElement` 转场，列表页与详情页必须挂载在同等语义的图像节点上（避免一端挂带背景圆角容器、另一端挂裸图片引起动画末尾跳闪）。

### 2.4 弹层、筛选、热区与虚拟化

- **公共弹层外壳**：所有底部弹层统一复用 `core/ui/WikiSheetComponents.kt` 的 `WikiSheetFrame`、`WikiScrollableSheet`、`WikiContentSheet` 与 `WikiSelectionSheet`，不零散手写 `ModalBottomSheet` 导致圆角或 `tonalElevation` 不一。需要禁用下滑手势或隐藏手柄的图片编辑／裁剪类弹层，使用 `WikiSheetFrame(sheetGesturesEnabled = false, showDragHandle = false)`。
- **弹层收口规范**：筛选或详情弹层底部使用固定分隔线 + 紧凑 `FilledTonalButton` 或双动作栏（「重置／完成」「Wiki 原文／关闭」等），**禁止突兀的全宽裸 `TextButton("关闭")`**，长筛选弹层的底部动作栏固定在滚动区外。
- **触控热区与无障碍语义**：
  - 独立可点击图标按钮与操作胶囊保持至少 `48dp` 触控目标，禁止把收藏、关闭或操作按钮硬压至 `28dp–36dp`。视觉尺寸 `< 48dp` 的圆形／胶囊按钮，统一用外层 `IconButton` 或无波纹 `48dp` 容器承接点击，并通过共享 `MutableInteractionSource` 把水波纹收在内层图形内；**禁止**在 `Surface(onClick)` 上写 `.minimumInteractiveComponentSize().size(32.dp)`（实际可点区仍会被 `size` 压小）或让 `48dp` 波纹溢到 `34dp` 胶囊外。
  - 带 `Switch` 或 `Checkbox` 的选项行在整行挂唯一 `toggleable(role = Role.Switch / Role.Checkbox)`，内部控件设 `onCheckedChange = null`，避免双重点击语义。
- **列表逐项虚拟化**：`LazyColumn` / `LazyVerticalGrid` 按条目或行懒加载，**禁止把整组几十条带图卡片用 `forEach` 塞进单个 `item`**；列表项使用数据层稳定键（`CatalogKeys` 等），不用过滤后索引或 `hashCode`。

### 2.5 加载骨架、空态与错误边界

- **加载到正文平滑过渡**：骨架屏与真实正文共用容器、圆角、边框、内边距、列数断点和主要控件位置，外层包裹 `ShimmerGroup` 共用动画时钟，列表骨架设 `userScrollEnabled = false` 与无障碍加载语义；文本骨架行高随 `LocalDensity` 缩放，真实内容到达后随加载布局一起释放。
- **已有内容仍可继续使用**：带缓存重新进入时先展示可读内容，仅缺内容区块用骨架，稳定后的失败才提示；局部刷新失败使用中性主题底的状态卡，错误色仅标识小图标，同一位置只保留一个恢复入口（同时发生多项失败时合并为单卡，不上下双卡夹击内容），技术诊断收进「错误详情」。写入结果未确认时按实际动作写「刷新」或「核对」。
- **首开无资料与空搜索分离**：首开无任何可读资料时使用公共全屏错误态并保留返回与恢复操作；空搜索结果、表单校验与数值涨跌保持各自语义，不套网络错误样式。筛选页空结果统一复用对应语域的公共空结果组件（并写准确动作文案，无筛选功能时不写「清除搜索与筛选」）。

---

## 3. 语域 A · 柔光画册（Hub、图鉴、成就、详情与阅读）

### 3.1 核心 Token 与组件原语

集中定义于 [`AppShapes.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/AppShapes.kt)、[`AppSpacing.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/AppSpacing.kt)、[`AppSizes.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/AppSizes.kt)、[`CatalogQuality.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/CatalogQuality.kt) 与 [`CatalogDetailComponents.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/CatalogDetailComponents.kt)：

- 圆角层级收敛：`AppShapes.card (24dp)` / 全屏详情主卡 `22dp` / 展台与内嵌图卡 `18dp–20dp` / `AppShapes.compactCard (16dp)` / `AppShapes.sectionIcon (14dp，仅图标底槽，不用于文字胶囊)` / `AppShapes.chip (12dp)` / `AppShapes.capsule`。同页不混用超过 4 档相近圆角；内嵌图槽遵循同心圆角（如 `18dp` 外卡配 `12dp–14dp` 内槽）。
- 层次完全依靠 `surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh` 色阶区分，不额外描 `1dp` 硬框；叠在图片角落的深色磨砂胶囊统一复用 `FrostedOverlayPill`。

### 3.2 Wiki Hub 首页与聚合页

首页当前排版与材质为已确认基线。流畅度优化优先减少主线程工作与滚动中重复布局，不以关闭玻璃、降低图片清晰度或改动折叠曲线换取帧率。

- **顶栏与壁纸呼吸**：使用可折叠 `LargeTopAppBar`（`WikiHomeTopBar`）；有壁纸时，**页首展开及折叠前 8% 必须完全透明**，不可给整条顶栏加常驻保护底色，右上角不放「完整导航」。
- **玻璃与可读性**：所有首页和二级聚合卡统一经由 `rememberHubPanelMaterial` + `hubPanelGlass` 计算材质；无壁纸不录制窗口，有壁纸按实际主副文字色保护 4.5:1 对比，避免底色与玻璃层双重叠加。
- **首页信息节奏**：
  1. **胶囊玻璃搜索栏**：左侧淡色图标徽章，展开结果行用柔和圆角高亮，不用枯燥纯文字行。
  2. **快捷入口**：网格模式保留内嵌顶行「快捷入口 + 编辑胶囊」，图标配 `38dp / 13dp` 柔光主题色徽章，去掉十字硬分割线；六按钮模式使用同款图标徽章。
  3. **弦溯战线专题入口**：`primaryContainer` 柔光玻璃卡显示专题名、摘要与箭头，整卡直达专题；进入「掉落查询」后再选「按物品／按来源」，不在首页重复这两个按钮。
  4. **核心数据与底部直达**：无硬边框柔光双列 Bento，窄屏自动切紧凑横向行。
  5. **资料预览**：顶行左放紧凑胶囊切换器（角色／地图）、右放简洁「全部 ›」动作，禁止「标题行 + 全宽分段按钮 + 厚重下拉框」三层堆叠；角色用紧凑阵营色点胶囊与阵营渐变立绘，地图用单行紧凑 `MapModePicker`（可搜索纵向列表，绝不退回 14 个横滑 Chip）与底部黑渐变。
  6. **更多资料**：2×2 柔光玻璃 Bento（窄屏单列横向行），以 `primaryContainer` / `secondaryContainer` / `tertiaryContainer` 克制区分图标徽章，不退回“设置风 4 行列表”；副标题写 2–3 个代表词防窄屏孤字掉行。

### 3.3 图鉴、成就与展台卡片

- **紧凑筛选头**：搜索栏 + 筛选触发按钮尽量合在首行（已激活筛选时用 `BadgedBox` 指示），已选条件／计数胶囊紧随其后；**禁止**在首屏堆叠多层大卡片式下拉框或三层厚重筛选行挤占半屏空间。本地即时筛选页 `SearchBar.isSearching` 固定为 `false`，不把整页刷新态误传成搜索转圈。
- **无硬边框柔光展台卡（`CatalogGridCard` / `DecorationCatalogCard` / 立绘网格）**：
  - 使用 `18dp` 连续圆角、`surfaceContainerLow` 卡片底，**禁止**加 `1dp` 彩色粗硬线框。
  - 图片展台铺设极轻柔品质氛围光晕渐变（`qualityColor.copy(alpha = 0.14f)` → 透明），图片补齐淡入、加载中与加载失败占位图标。
  - 品质胶囊（`CatalogQualityBadge`）使用深色半透磨砂底 + `6dp` 品质色圆点 + 纯白文字，在亮／暗图上均清晰克制。
- **成就列表**：按分组标题 `item` + 逐条扁平柔光卡片 `items` 渲染（拆除外层套娃分组大卡，不把整组塞进单 `item`）；成就分级以 `6dp` 阶梯色点 + 柔和底色区分不同档位并配勋章轻光晕，台词与获得方式保持清晰主次。
- **柔光画册详情弹层（`CatalogDetailSheet` / `DecorationDetailSheet`）**：
  - 头图采用内嵌 `22dp` 圆角画册展台 + 轻柔品质光晕，无图时不留空图片头；放大提示用图片角落轻盈磨砂胶囊，不在图下追加沉重色带。
  - `ExpandableCatalogDescription` 通过 `onTextLayout` 判断实际溢出，未截断时不显示「展开」。
  - 属性行（`CatalogDetailRow`）使用 `36dp / 12dp` 柔和图标底与弹性排版，不用固定 `80dp` 标签列。

### 3.4 全屏详情页与超弦体天赋

- **统一画册卡片骨架**：角色、武器、地图全屏详情页统一主卡 `22dp`、内嵌图卡 `18dp` 与 `surfaceContainerLow` → `surfaceContainer` 柔光色阶；卡片标题复用统一的图标槽 `SectionTitle`，避免同页跨 Tab 标题风格分裂。遵循「**一卡一大标题**」：单张柔光卡只放一个 `SectionTitle`，同一页既有文字资料又有独立战斗数值矩阵（如晶源体基本信息与战斗数值）时拆成相邻两张卡，卡内子分组仅用 `6dp` 色点小标题。
- **规格网格与规则条分离**：局部借用的 `TacticalSpecTile` 网格只放短键值对；附带的全局成长规则或长公式（如「每提升 1 级」「参考公式」）不塞进网格末尾留半行空白，统一用网格下方通栏 `surfaceContainer` `14dp` 柔光条承托。
- **角色详情已确认基线**（见[角色详情专题](character-detail-presentation.md)）：保留满宽 `440dp` `Crop` 偏上对齐立绘与底部 `60dp` 渐隐衔接、保留 `28dp` 语录引号图标与半透明 `secondaryContainer` 卡片；**禁止恢复角色页 Mesh 装饰**；技能置前、逐项 lazy 并保存展开态。
- **武器详情（常规 + 弦溯页签）**：
  - 外层与概览 CTA 沿用 A 语域 `22dp / 18dp` 柔光卡与 `SectionTitle`。
  - 常规「武器数据」与伤害衰减表（按距离、部位及蓄力分组）和「弦溯」页签的品质伤害、价格、基础参数均局部借用 `TacticalSpecTile` 与 `tacticalTabular()`；可用配件收拢进主卡内嵌可动画折叠项，配件清单用 `FlowRow` 紧凑胶囊呈现，不平铺大段顿号纯文本。
- **超弦体天赋**：首屏直接从天赋分组开始（不放重复顶部统计卡），分组与图标沿用柔光布局，等级徽标与逐级效果开启 `tacticalTabular()`。

### 3.5 原生阅读页与玩法机制

适用于挂载在 `WikiReadingScaffold` 上的指南与机制页（新人入坑指南、弦化、超弦体定位、弦能增幅网络、玩家等级、玩法系统、战斗模式等）：

- 长文直接在连续通栏底面上阅读；顶栏已提供「Wiki 原文」入口时，正文顶部不再重复写「来自卡拉彼丘 Wiki」（仅特定作者署名栏如「常见问题」按需保留）；章节标题前置 `6dp` 主题色圆点锚点（禁止粗左侧竖条），无序列表用行高居中圆点而非文本符号，≥ 3 个小节的长章提供轻量章内跳转（弹层复用 `WikiSelectionSheet` + `SelectionOptionRow`）。
- **结构化块差异化呈现**：
  - 角色名录（如「超弦体定位」）将连续角色聚合成 2–3 列柔光画册卡（同心圆角立绘槽 + 加载／缺图区分占位，窄屏大字号回退单列横卡并补右箭头）；点进角色详情时只传真正立绘 `portraitUrl`（无则传 `null` 走详情页立绘骨架），不把小头像短暂塞进 440dp 满宽立绘位。
  - 纯数值对照表（如「弦能增幅网络」能量表、「玩家等级」经验表）在柔光卡内局部借用等高 `TacticalSpecTile` 与 `tacticalTabular()`，避免超长竖排纯文本堆叠、同表样式突变或旧版定宽 `AlertDialog`。
  - 配图与外部视频（如 B 站演示）分别采用带 `surfaceContainer` 底槽的 `18dp` 展台卡与通栏媒体入口卡，不放孤立裸图或左上角孤立文字按钮。

---

## 4. 语域 B · 战术情报（设置、搜打撤、数据、卡牌与资源下载）

### 4.1 核心 Token 与共享原语（`TacticalStyle`）

B 语域公共样式与组件集中于 [`core/ui/TacticalStyle.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/TacticalStyle.kt)，所有 B 语域页面优先直接复用，**禁止在各业务模块反复手写圆角、线框、`tnum` 和重复卡片**：

| 原语 / Token | 规格与职责 |
| --- | --- |
| `TacticalStyle` | 集中定义 `cardRadius (14dp)`、`compactCardRadius (12dp)`、`tileRadius (10dp)`、`iconFrameRadius (10dp)`、`badgeRadius (8dp)`、`pillRadius (6dp)`、`accentBarHeight (2dp)`，以及 `cardBorder(highlighted)`、`tileBorder(highlighted)`、`dividerColor()`。 |
| `TextStyle.tacticalTabular()` | 为数值开启 `fontFeatureSettings = "tnum"` 等宽数字。 |
| `TacticalCard` | 标准细框容器：支持 `compact`（`12dp`/`14dp`）、`highlighted` 描边、自动联动 `contentColorFor(containerColor)`、非空 `accentColor` 自动绘制顶部 `2dp` 强调线及 `onClick`。`SettingsCard` 直接委托此组件。 |
| `TacticalFramedIcon` | `36dp`（可调）+ `10dp` 圆角 + `surfaceContainerHigh` + `1dp` 细框图标槽。`SettingsFramedIcon` 直接委托此组件。 |
| `TacticalDot` | 委托公共 `AccentDot`（`6dp CircleShape` 普通圆点），供全站 A/B 语域分区标题、徽标、筛选芯片、板块胶囊与状态统一使用，避免几何基因分裂。 |
| `TacticalBadge` | `8dp` 细框紧凑胶囊，支持前置 `TacticalDot`、`highlighted` 主色容器与 `tabular` 等宽数字。 |
| `TacticalFilterChip` | `8dp` 细框筛选芯片（`>= 48dp` 触控区、可选前置 `TacticalDot`、`primaryContainer`/`onPrimaryContainer` 选中态、`tnum` 标签）。 |
| `TacticalSelectionRow` | `12dp` 细框单选／多选弹层行（整行唯一 `selectable`/`toggleable`、成对 `onPrimaryContainer` 控件色、禁用态自动降对比度）。 |
| `TacticalEmptyResults` | B 语域紧凑细框空态卡（自定义语义图标、`tnum` 文案与 `tileShape` 操作钮），不混用 A 语域胶囊空态。 |
| `TacticalSectionHeader` | `TacticalDot`（`6dp` 圆点） + 粗体标题 + `FlowRow` 右侧计数胶囊／动作，取代被禁止的左侧竖条。 |
| `TacticalSpecTile` | `10dp` 细框规格瓦片（`surfaceContainer` + `1dp` 细框），展示「标签 + `tnum` 数值 + 可选对比基线／涨跌差值」。 |
| `WikiErrorCard(tactical = true)` | 位于 [`WikiListGroupError.kt`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/core/ui/WikiListGroupError.kt)，为 B 语域局部失败卡提供 `12dp` 细框与 `tileShape` 动作钮。 |

### 4.2 设置页（首页与全部子页 100% 统一）

- 首页与外观、配色、壁纸、下载、存储、Wiki、快捷入口编辑器全部共用 `SettingsComponents.kt`（底层委托 `TacticalStyle`），杜绝首页裸图标／子页大灰圆的割裂；`SettingsGroupHeader` 与卡片左缘齐平（不缩进 `32dp`）。
- **壁纸优先与实时可见**：壁纸位于设置首页最上方，采用带 `2dp` 主色顶线的战术分栏 Hero 卡（左实时缩略图、右状态与「换一张」，整卡直达壁纸页）；壁纸子页顶部保留 16:9 实时预览卡（可点按放大）。
- **高辨识摘要与语义图标**：下载「保存位置」行内显示父目录与末级名（如 `下载 › CalabiYauVoice`），窄屏退回末级名不被 `/storage/emulated/0/` 挤掉；外观页「主题模式／配色细节／图标」各自使用独立轮廓图标，同屏不重复。

### 4.3 弦溯战线（搜打撤全套）

- **专题入口（`ExtractionHubScreen`）**：保留 Hub 壁纸与液态玻璃采样；顶部带 `2dp` 主色顶线的「掉落查询」终端 Hero 卡（主色实底「按物品」+ 细框浅底「按来源」）；中间「物资与装备」用 **2×2 战术模块网格**（窄屏单列时切为紧凑横向行，不竖排拉长页面）；下方「玩法资料」保持紧凑细框玻璃卡与「原文 ↗」窄栏适配。
- **拒绝裸 ListView 分割线列表**：枪械、防具、工坊（配方／舱室／派驻／装修）、掉落及**对应骨架屏**统一使用 `12dp` 细框卡片（`Arrangement.spacedBy(8.dp)`），禁止退回 `Row + HorizontalDivider`。
- **品质、概率与子页一致化**：
  - 物资／配件、掉落头、装备／工坊详情头统一 `2dp` 顶部品质色强调线、`TacticalDot` 与深浅双明度品质标签（`ExtractionTacticalUi` 保持汇总池「臻藏」数据层 `qualityCode == null` 语义，仅在视觉层统一映射到槽位 `8` 暖橙红，避免与「优秀」撞灰白）；候选预览图与摘要收进柔和 `8dp` 预览舱。
  - 掉落概率对比：来源在左、百分比行末对齐，池与品质留次行；放不下时百分比整体换行不截来源名、不拆数字与 `%`（以 `DropRateLayoutPreview` 核对）；摘要条与「显示全部」合为单行 `FlowRow(SpaceBetween)`，加载骨架同步占位避免下跳。
  - 五个子页统一筛选条、可单点移除的已选条件胶囊、固定底栏的 `WikiSheetFrame` 筛选弹层、B 语域空态及详情底部动作栏（保留必要「Wiki 原文」与「关闭」，避免卡片内多层套框与丢失成品图）。

### 4.4 平衡数据与趋势

- **排名页（`BalanceDataScreen` / `BalanceHeroCard`）**：顶部「统计范围」卡使用带 `2dp` 主色顶线的 `TacticalCard` 与 `TacticalFramedIcon`，条件独占一行可自然换行，对比赛季以 `TacticalBadge(tabular = true)` 置于标题旁；前三名角色卡带 `2dp` 主色顶线与高亮 `#1–#3` 徽标；排序栏常驻当前指标与升降序，攻守视角相连互斥直切；胜率主读数与下方四项指标全部走 `tacticalTabular()` + `TacticalSpecTile`（对比态留足 `tileTextWidth` 防 320dp 1.5× 单行截断）。筛选弹层用 `WikiSheetFrame`、细框分组卡、`TacticalStyle.tileShape` 输入框与固定底部双动作栏。
- **趋势页（`BalanceTrendPanel` / `BalanceTrendChart`）**：
  - 与排名页共用同一套顶栏底色、Tab 样式与水平边距；筛选控件使用 `TacticalStyle.tileShape`（非 `CircleShape`）与充足触控高度，攻防一键直切，选人弹层统一 `SearchBar` + 细框选项行 + 固定底栏。
  - 页面、图板、控件、游标与读数取当前主题，涨跌沿用 `tertiary` / `error`；**仅折线、主线柔和面积渐变与图中节点使用固定系列色**（深浅色同色系不同明度；面积渐变仅用于主线且在缺值处断开），图下用主题色几何形状识别角色。
  - 选中赛季采用微透聚焦柱带 + 虚线中轴 + 三层节点（外淡光晕 + `board` 底色描边 + 实心几何标）；图内仅直标主线的选中值与最低值（`6dp` 圆角气泡 + `board` 外描边）；胜率 `50%` 与 K/D `1.00` 仅落在坐标范围内时画基准虚线并在右端补半透读数角标；图板支持单指横向拖动（scrub）+ 切换触感反馈，同时保留逐列点击与读屏语义。
  - 改版时用双角色、六赛季示例和动态配色生成器核对浅色、深色、AMOLED 与 320dp 大字号画面。

### 4.5 PC 游戏设置

- 基于 `WikiReadingScaffold(reference = true)`，分区标题统一 `TacticalSectionHeader`；推荐速查项（`isQuickReference`）用带 `2dp` 主色顶线的 `TacticalCard` 与高亮「Wiki 建议」徽标；技术参考表（如超分渲染比例）用 `TacticalSpecTile` 双列网格；详情弹层字段统一 `12dp` 细框卡。

### 4.6 生化卡牌、卡组与超弦推进卡牌

- **生化卡牌与卡组**：保留原画与品质／阵营色，使用 `TacticalCard` + 品质顶线 + `TacticalBadge`；窄屏先读卡名再读品质与效果，筛选摘要可换行。卡组编辑与选卡弹层共用品质达标统计（`TacticalSpecTile`，单品质上限另列，窄屏按字号降列），选卡保持可搜索纵向列表与缺分享索引提示。
- **超弦推进卡牌**：搜索行右侧进入「筛选与排序」纵向弹层，列表上方用可换行徽标显示结果数与已选条件，重置筛选保留搜索词；保留卡图、`TacticalCard`/`TacticalBadge`/`tacticalTabular()` 与自适应网格，无适用角色时不预留空条。

### 4.7 资源下载与工具区

- **资源下载（`feature/download/`）**：
  - 主壳层、语音／全部分类、关键词文件搜索、按文件名精确查询、原生角色台词与下载历史统一归属 **语域 B**，与同属非壁纸工具／系统区的设置页保持一致：`Scaffold` 与 `TopAppBar` 统一 `background` 底色，列表行、进度条、台词卡、历史记录与精确查询区全面采用 `TacticalCard`、`TacticalFramedIcon`、`TacticalBadge`、`TacticalSectionHeader`、`TacticalEmptyResults` 与 `tacticalTabular()`；分类列表中已加载的圆形角色头像使用透明 `CircleShape`（不套方形圆角底框），与纯文字分类的 `10dp` 方形首字精框清晰区分。
  - 浮动工具栏统一经由 `Modifier.liquidGlass(...)` 渲染并提供清晰的当前模式选中态；经典底栏使用 `NavigationBar`；Snackbar 统一经由 `DownloadSnackbarHost`；下载历史清空等破坏性操作必须有二次确认；`AudioPlayButton` 提供缓冲转圈、暂停保留进度、播放进度环、`>= 48dp` 热区与细描边。
  - **「立绘」Tab 局部保持语域 A（柔光画册）**：使用 `18dp` 无边框柔光卡片、`smoothCornerShape` 内嵌自适应比例头像与响应式网格（不写死 `Fixed(3)` + 固定像素头像），详情复用 `WikiSheetFrame` 与画册磨砂角标。
- **素材工具（`feature/tools/`）**：尊重 [2.1.27 视觉回退记录](tools-mesh-tab-surfaces.md) 边界，保持原生简洁标题栏与内容顺序，不添加 Mesh 动画、顶部装饰横幅或标题栏遮罩。

---

## 5. 禁止回退的设计红线与改后核验

### 设计红线（改 UI 前必查）

1. **禁止粗左侧彩条装饰**（`border-left` / `4dp × 16dp` 左侧竖条）；需要强调时，B 语域用 `2dp` 顶线或 `AccentDot`（`6dp` 圆点），A 语域用轻柔氛围底色或 `AccentDot`。
2. **禁止套娃卡片、多层重 Chrome 与整组非虚拟化**：避免卡片套卡片再套边框，避免首屏筛选或预览头堆叠超过两行控件，禁止用 `forEach` 将整组长列表塞进单个 `LazyColumn` item。
3. **禁止裸列表分割线与原生硬圆角**：图鉴、搜打撤（含骨架屏）、首页「更多资料」与资源下载列表不退化成 `Row + HorizontalDivider`；禁止新增原生 `RoundedCornerShape`。
4. **禁止混拼 A/B 语域与割裂跨 Tab 样式**：不在同一页面或弹层内混排有框 B 语域卡与无框 A 语域选项行，不让同页不同 Tab 在底色、指示器与外边距上跳变。
5. **禁止在首页展开的壁纸大标题上加常驻底色块**，禁止在手机端 `WikiReadingScaffold` 两侧挤出狭长壁纸条，禁止在角色详情与工具页重新引入 Mesh。
6. **禁止硬编码低对比色与 `<48dp` 触控热区**：不写死破坏深浅色／AMOLED 的颜色，不用 `primary` 叠半透 `primaryContainer`，不把独立按钮压至 `28dp–36dp`，不制造双重可点击 `Switch`/`Checkbox`。
7. **禁止用纯代码审查代替看画面**：UI 改动优先通过 `androidApp/src/debug/` 原生 Compose Preview（Layoutlib）核对以下 4 种必查画面，再把真机模糊折射、共享转场、手势与 TalkBack 记入[设备验收清单](device-acceptance.md)：
   - 浅色模式（默认字号）
   - 深色模式与 AMOLED 纯黑模式
   - 窄屏大字号（`320dp`、`fontScale = 1.5f`）
   - 含壁纸页面另查高对比亮／暗壁纸下的文字可读性

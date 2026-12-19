# 武器页面解析与巡检

Android 武器详情从该武器的正式文章读取**常规模式**与独立的**弦溯战线模式**。正式枪械图鉴仍是另一个数据源；样板页和各轮上游修订存档可从[历史回放](#历史回放)查阅。

## 常规数据与战术道具

- `WeaponDetailScreen` 持有刷新和页面导航。`WeaponDetailContent` 按武器保存各页签现场，`WeaponDetailMedia` 管理主图与预览，`WeaponDetailData` 选取有效分区，`WeaponValueDisplay` 和 `WeaponDamageDisplay` 只格式化已识别的字段、单位和距离。概览中的[理论排行](data-export.md#主武器理论排行)只接受已核实的排行映射。

`WeaponDetailApi` 保留公开入口，组装正文、主图和战术道具冷却结果。`source/WeaponDetailSource` 和 `source/WeaponMainImageSource` 负责读取与缓存。`parser/WeaponDetailParser` 解析正文，`WeaponDamageParser` 与 `WeaponDamageTables` 分别处理伤害规则和表格布局，`TacticalCooldownParser` 处理冷却表。新增模板样式时优先用历史样本补对应解析器测试。

- [`WeaponDetailApi`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/weapon/detail/WeaponDetailApi.kt) 使用 `WikiParseSource.readArticle` 读取同一文章的源码和渲染正文。新版从「常规模式」区块匹配主模板、武器数据、机制、详细性能及弦能增幅网络，仍兼容旧版平铺的章节和仅有源码的旧磁盘缓存。新版正文缺少源码已声明的关键章节时保留完整缓存；源码注释与更新历史不当成已公布数据。
- PC 与移动端各读各自的字段和部位倍率。渲染表格优先、同平台模板补缺；近战同时兼容独立伤害表和模板中的轻击、冲刺、重击数据。焚焰者等只有伤害说明的武器展示原文说明，明确的 `0` 照常保留。
- 「详细性能（Wiki 参考）」优先读取常规模式正文的分组、标签、数值和单位，兼容新版卡片和旧表格。缺失项可回退到明确的模板原值，保留 `0`，跳过空值和只剩单位的占位。来源提示置顶统一展示，纯数值分组与「武器机制／道具数据」均借用 `TacticalSpecTile` 响应式网格，参考公式及长句说明单独用柔和底槽呈现并保留「推测」标记。增幅按所属模式、分组和实际面板键读取，强化值不计入基础伤害。使用者按完整姓名匹配角色；只有能确认角色身份时才提供跳转。
- 详细性能按当前文章实际发布的字段核对可读性，标题存在本身不足以替换完整缓存。能确认漏读时保留上次完整快照；没有完整快照时，已核实的内容仍可读，缺项可重试或看原文。合法的空值、未发布内容或明确删除按新正文处理；缓存不会因缺图降级。
- 战术道具分别读取介绍、效果和明确的数据章节；雪球的蓄力档与静风不同模式的参数各自展示。优先用当页冷却时间。旧文章需要补查时，按整份「战术道具冷却时间表」核对模式、道具和秒数，再提取选中道具。任一行损坏或同一道具在同一模式的数值冲突时保留旧表。合法的 `0` 秒可用，未收录的道具不推算数值。

## 弦溯战线武器复查

从 [2.4.0](releases/2.4.0.md) 起，Android 适配正式武器文章中的弦溯章节。专题下的[枪械图鉴](extraction-mode-implementation.md#装备与工坊)继续读取独立图鉴；图鉴逐档属性与单件页优秀档基础面板各按自己的来源解释。

### 原生武器详情的弦溯页签

- 正式文章有可读的弦溯数据或改装预览时才显示「弦溯」。独立章节提供各品质的伤害、参考价、系统售价及优秀档基础参数；配件按槽位展示，槽位总数包含优秀档尚未解锁的增幅器。传说档等没有价格时显示「未公布」，保留明示的 `0`，不从其他品质或常规模板补价。
- 「打开改装预览」在应用内浏览器进入当前武器的 Wiki 改造章节，由 Wiki 组件负责交互。渲染正文中的组件须属于当前武器，仅有源码的旧缓存可用相应锚点。详情首开不额外整份请求枪械图鉴或改装数据；从原文返回仍保留原页签。

## 主图与大图预览

- [`WeaponDetailImages`](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/weapon/detail/WeaponDetailImages.kt) 优先选择该武器正文的展台图，正文已提供原图时直接使用。原图加载失败可保留展台缩略图或同武器的列表图；详情接替骨架、查图及重试期间仍保留已经显示的同项图片。
- 只有模板源码的旧缓存，依次查显式图片名、该类别的命名规则及单使用者旧别名。Hub 已有的同名唯一列表图可复用，无需为找图重新查询整个目录。
- 先展示已确认的武器正文，原图仅在缺失时独立补查。慢网或补图失败时，继续使用当前武器的缩略图或占位，不重新请求已经读到的正文。
- 只有主图参与共享转场；成功加载的当前原图用于放大和保存，不从图库、缩略图或机制图误取。真机往返、保存及慢网等场景见[设备验收](device-acceptance.md#武器成就与原生阅读待验)。
- 「外观官宣图」从同一份文章的对应章节读取，保留 Wiki 文件身份、顺序和图注；只有已发布该章节的武器才提供入口。正文给出的原图可直接预览，缺少原图地址时按确认的文件名查询，也可打开 Wiki 原章节。

## 本地回放

- `WeaponDetailReaderTest` 和 `WeaponDetailImageTest` 覆盖正文、缓存和主图回退；常规伤害、移动端字段和增幅可用 `WeaponSupplementaryDataParsingTest`，战术道具使用 `TacticalCapturedEffectsTest` 和 `TacticalItemEffectParsingTest`。
- `WIKI_WEAPON_MODES_AUDIT_DIR` 提供 12 月 6 日的正式武器源码及渲染样本给 `WeaponExtractionProfileTest`；旧的四类完整页审计由 `WeaponRealPageAuditTest` 读 `WEAPON_AUDIT_DIR`。二者按[快照校验方式](live-wiki-tests.md#本地完整快照入口)离线运行，分别验证各自修订。修改外部快照后重新执行对应测试。
- 需要重新准备目录时参照 [`capture_weapon_audit.py`](../scripts/capture_weapon_audit.py)；已有响应可用 `--reuse`，新采集按[联网验证约定](live-wiki-tests.md#主动联网抓取)处理。最终测试计数见[对应发布记录](README.md#发布记录)。

## 历史回放

[完整武器巡检旧版快照](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/weapon-parsing-audit.md)保留历次修订号、样板与正式页的差异、42 页巡检及文件命名样本。

### 2026-12-07：武器详细数据改为卡片

[正式模板 `122161`](https://wiki.biligame.com/klbq/index.php?oldid=122161)把详情表格换为卡片，公开嵌入列表有 25 个正文。用警探 `122104` 在两次模板渲染下的正文回放，2.4.0 的详细性能退回模板原值，丢了分组、部分「秒」单位及「仅供参考」来源提示；常规伤害、增幅和弦溯页签维持原结果。伏闪、小蜜蜂的同轮对照结果一致。

适配后用同一警探页面重放新旧响应：旧表仍能读取，新版恢复 **6 组、26 项**性能数据和参考公式。另用谢幕曲 `122119` 核对拉栓时间 `1.833 秒` 与空字段；垂直与水平后坐力在各自组内解释，不与模板原值重复。实抓样本 `primary.json`、`bolt-action.json` 和回放结果保留在 `%LOCALAPPDATA%/Temp/opencode/wiki-owner-recheck-3ota9r6q/`。

### 12 月 6 日下午：正式武器页已接入弦溯数据

[正式页接入后的回放](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/weapon-parsing-audit.md#12-月-6-日下午正式武器页已接入弦溯数据)保留 30 个正式页、改装锚点及同日上午仅有样板时的区别。

### 2026-12-04：移动端字段补录

[12 个武器修订及离线样本](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/weapon-parsing-audit.md#2026-12-04移动端字段补录)用于核对移动端伤害、弹匣、后坐力、装填与移速字段。

### 2026-12-03：移动端散射控制

[潮音的早晚修订和回放参数](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/weapon-parsing-audit.md#2026-12-03移动端散射控制)分别记录 PC 与移动端数值。

### 2026-11-30：近战伤害移入武器模板

[近战新模板与旧伤害表的对照](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/weapon-parsing-audit.md#2026-11-30近战伤害移入武器模板)保留大剑、忍锋、战镰和焚焰者的当时样本。

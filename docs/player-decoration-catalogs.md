# 玩家装饰图鉴：来源、缓存与阅读

[装饰模块](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/decoration/)按页名选择主源。`DecorationCatalogs.policies` 定义模块名、文件规则和数量基线；`DecorationSource` 读取 HTML、Lua 双表和图片地址。两类解析器分别生成统一的原始目录，`DecorationAssembler` 组装图片与稳定键，`PlayerDecorationApi` 决定可用版本。

## 每页主源

以下十页以 **条目 Lua + 获得方式 Lua 为主源**。表中条目路径除标注移动端外均位于 `模块:玩家装饰/`，途径均位于 `模块:获得方式/`。

| 页面 | 条目表 | 途径表 | 图片身份规则 | 已核验数量 |
| --- | --- | --- | --- | --- |
| 封装 | FrameData | Frame | 行内 `file`（不再推测无 icon 后缀的另一文件） | 52 |
| 聊天气泡（PC端） | ChatBubblesData | ChatBubbles | `聊天气泡_<id>.png` | 37 |
| 聊天气泡（移动端） | `模块:玩家装饰移动端/ChatBubblesData` | ChatBubblesMobile | `聊天气泡移动端_<id>.png` | 70 |
| 头套 | MascotHeadData | MascotHead | `头套_<id>.png` | 9 |
| 超弦体动作 | RoleActionData | RoleAction | `超弦体动作图标_<id>.png`；附属 `name.gif` | 16 |
| 房间外观 | ChangeBgData | ChangeBg | `房间外观_<id>.png`；`_FriendTitleBg.png`、`_BtnBg.png` | 7 |
| 头像框 | `模块:玩家装饰移动端/HeadFrameData` | HeadFrameMobile | `头像框移动端_<id>.png` | 84（兼容旧基线 71） |
| 极限推进模式载具外观 | `模块:玩家装饰移动端/VehicleSkinData` | VehicleSkinMobile | `载具外观_<id>.png`，独立 `spdesc` | 15 |
| 休息室手办 | GarageKitsData | GarageKits | `道具图标_<id>.png` | 14 |
| 个性名片 | ProfileCardData | ProfileCard | `个性名片_<id>.png` | 5 |

PC 和移动端的 Lua 目录均按 ID 升序，和 11 月 30 日的展示模块一致。注册表数量作为结构完整性最低基线，合法的上游删项需要审核后更新基线；新增项无需变更基线。图片仅形成已证实的 Wiki **文件名**，真实 URL 批量查询 imageinfo（含 redirects），不拼 CDN 地址。

**基板、喷漆、PC 和移动端勋章以 HTML 为目录主源**：保留按获取方式筛选的分组、混合平台、手写成就与印迹最高级 gallerybox，绝不把整个 Data 表直接塞进目录。未知 pageName 与历史 `登场特效` 使用 HTML 兼容路径，不猜测新模块。Hub 分类与路由不是这个注册表的职责。

### 字段优先级

1. **目录来源先选完整的一方**：十个简单页完整且新鲜的 Lua 双表优先；失败时整体降级 HTML，不拿部分 Lua 空字段覆盖 HTML。HTML 主源页面的身份、顺序和分组来自渲染目录。
2. **名称/描述/品质**：Lua `id/name/quality/desc` 必须有正确类型，真实 ID 为正整数，品质 **0 合法**（默认房间 93001）；缺品质的 HTML 手写勋章使用 `-1` 表示未提供，名称来自真实 caption，不显示“未知”。
3. **获得方式**：独立的 ID 键控途径表支持字符串、字符串数组及 `{get, remark}`。缺 ID 是不完整依赖，显式空数组是已给出的空记录，二者不同；备注带 `备注：` 保留。数组顺序、链接可读文字与换行保留；`<del>/<s>/<strike>` 转成 `【已失效：…】`，旧价格不会变成当前价格。
4. **特殊说明**：Lua 的载具 `spdesc` 与 HTML 的“外观效果”都进入独立 `specialDescription`；HTML 不把效果、父级获得方式标签与重复子 `li` 混入 `source`。
5. **图片**：HTML fallback 的原图只绑定本文件；`/thumb/` 必须解析 imageinfo。Lua 用已证实文件名批量解析。缺图不删除条目，也保留有标签的附属预览（URL 可暂空，UI 不应对空 URL 开预览/保存）。

`LuaTableParser.parseReturnTable` 是严格解析入口：仅返回数组/对象表，拒绝冲突键、混合数组/对象、尾部可执行代码。其他 feature 用的旧 `parseReturnArray` 行为不变。条目冲突、缺字段、缺途径、未知途径结构和数量不足均有诊断；相同内容重复 ID 可折叠，冲突使整对数据无效。

### 为什么保留 HTML 目录

| 目录 | 2026-11-14 快照 | 迁移约束 |
| --- | --- | --- |
| 基板 | 473 行／471 个 Lua ID，网页492张卡／469个ID；31001242、31001243为完全相同的重复行 | 页源码逐标题传入获取方式关键词筛选；同一条目可属于多组。31000002途径为空、31001279途径“失落音律-随星重鸣”未匹配当前章节，不能擅自解释为未公开或补进现有分类 |
| 喷漆 | PC623个ID；页面同时调用30条移动端表，673张卡／646个数值ID | 必须使用平台＋类型＋ID身份。30002237在PC为“默契考验”、移动端为“马踏飞弦”；30002250分别为“赏春荧”／“甜蜜心愿”，不能按裸ID覆盖。原页还含喷漆音效 |
| 勋章 | BadgeData606行；网页337张gallerygrid卡，另有成就印迹生成的gallerybox | 页面混用按途径筛选的模块、手写成就列表、`模块:成就印迹.main2`。后者按角色和ID前7位分组只展示最高等级。不能把606行直接当页面目录，手写说明也可能不同于Data |

基板的 `模块:获得方式/IDCard` 对 31001242 和 31001243 有冲突键，必须报出诊断。`登场特效` 当时没有对应页面，Hub 未提供入口。

## 解析与缓存

- `decoration_lua_pair_v1_<pageName>` 在一次原子写入中保留条目表与途径表。联合检查字段、ID、覆盖率和数量基线，禁止拼接旧单表缓存。保留 HTML 键 `decoration_<pageName>` 和原图片查询键。
- 优先使用完整在线 Lua 双表，省去 HTML 请求；更新失败时可用通过校验的在线 HTML。双方都是磁盘副本时选完整且 `ageMs` 较小者，同龄优先 Lua。双表的有效期为 3 天，延长磁盘保留期不会延长其主源资格。
- `cacheOnly` 按相同规则选取两种磁盘副本，模块和图片地址也只读本机。保留实际年龄和来源说明。旧缓存、Lua 降级到 HTML 或图片未齐时，不发布永久内存结果。两种目录都不可用才报错。

HTML 完整性按正文实际识别出的最外层 `.gallerygrid-item` / `li.gallerybox` / 新旧 roomgrid 卡片计数，要求每张都有真实正 ID、主图文件身份和非空名称，并拒绝目录中的模板/模块错误。计数发生在同组去重之前，合法重复卡片不误报。没有写死复杂目录最新数量，旧的小型完整目录仍有效；这种结构校验不能凭空识别上游已整段移除、且没有留下任何容器或错误标记的内容。`parse()` 保留兼容入口，返回可解析 sections；缓存和 API 必须使用带诊断的完整性结果，不能仅判断列表非空。

主图缺失仍可保留资料：只在明确主图容器读取 `title="文件:…"` / `File:…`、文件页 href 或 Wiki 上传链接的 `wpDestFile`。支持现代卡片、gallerybox thumb、新旧 roomgrid；旧卡片的直接 img 或含 img 的 a 子节点仍兼容，容器外孤立红链接不作主图。文件声明必须含真实 ID，URL 可为空；不会扫描说明、获取方式、动作预览或房间附属预览来冒充主图，也不会生成序号身份。无 img 时存在多个不同主图声明、缺身份或缺有意义名称的卡片使整页不适合发布。

- 新版 subtitle 描述与旧版 `small` 均兼容；房间兼容 `.roomgrid` / `.roomgrid__*` 及旧 `.roomgrid-item` / 连字符子类，完整提取两个 UI 预览。

- `光之轮舞.gif`、`独幕曲.gif` 在捕获中为尚未上传的红链接。HTML与Lua均保留其声明文件与标签；imageinfo缺失时附属URL为空，UI显示“图片暂不可用”并禁用点击／保存，不把声明当成已存在图片。

## 原生入口与阅读

名片位于「身份展示」，手办与房间外观位于「外观扩展」。聊天气泡在「局内与社交装饰」下分为 `聊天气泡` 和 `聊天气泡移动端`，原 PC 路由保存值 `chatBubbles` 保持有效。Hub 负责路由、编码和搜索，`PlayerDecorationScreen` 按 `pageName` 分开读取。

- `DecorationItem.stableKey` 由页面、平台、分组路径、真实 ID、规范化文件和名称组成，字段加长度前缀，图片 URL 不参与。平台由 Lua 策略或 HTML 明确的文件前缀指定，禁止仅凭数字 ID 推断。
- 同组完全相同的行只保留一条，跨组分别保留。同组同身份但内容冲突时补充内容限定键，再在过滤前分配出现号。Lua 降级时仅首组携带 `DecorationSection.notice`。
- 默认显示全部分组，可搜索名称、说明、外观效果与获取方式。分类入口与搜索同行，分组标题跨列，数量按记录计。
- 按页面隔离 LoadState、搜索、筛选与弹层；分类间用 SaveableStateHolder 保存各自滚动位置，刷新及空预取不抢先清除已保存筛选。搜索、分类和重置均为本地操作。
- 卡片显示完整 Fit 图、最多两行名称与一行来源；有分组的加载骨架包含分组标题，其余文字槽随主题行高变化。搜索框在加载/失败时保持可用。
- 卡片先打开 `WikiContentSheet` 资料详情，名称、介绍、外观效果、获取方式各自清晰分开，逐字段 lazy 且文字可复制。主图及附属预览可点击进入 `ImagePreviewDialog` 放大，再通过既有确认流程保存；不再将长资料叠在全屏图片底部。
- 房间好友列表、按钮图片和动作预览复用同一入口。缺图仍可阅读资料；只对存在 URL 的图片提供放大和保存。

图片定位和原图保存见[图片保存](android-wiki-ui-architecture.md#图片保存)。

## 回归与可选全页审计

- `parser.DecorationHtmlParserTest`：真实名片/手办及新增房间/载具/手写勋章/gallerybox；旧结构、换行与文件身份。
- `parser.DecorationModuleParserTest`：真实名片双表、零品质房间、动作 GIF、封装 file、缺依赖/冲突/畸形/基线不足。
- `parser.DecorationWaysParserTest`：字符串/数组/get+remark、真实过期头套价格与可读 Wiki 标记。
- `model.DecorationCatalogsTest`：十种 Lua 双表主源、复杂 HTML 目录、移动端聊天气泡依赖与完整性基线。
- `api.DecorationAssemblerTest`：跨平台同 ID、同组去重/跨组保留、冲突 key 唯一、notice 与缺图预览。
- `api.DecorationCatalogApiTest`：Lua 成功不请求 HTML、复杂目录不请求 Lua、cacheOnly 零网络、失败恢复/过期、缺图、取消、force 和请求版本。
- `source.DecorationLuaCachePayloadTest`：使用与生产相同的缓存校验器证明坏依赖对不能覆盖好磁盘。
- `core.wiki.LuaTableParserTest`：严格对象表入口与原数组入口兼容性。

`PlayerDecorationRealPageAuditTest` 读取 `PLAYER_DECORATION_AUDIT_DIR` 下的 `个性名片.html` 和 `休息室手办.html`，接受完整网页或含 `.mw-parser-output` 的 UTF-8 正文。原样本分别有 5 和 14 项；核对 ID、名称、顺序、品质、描述、获得方式和原图，新增条目时先对照来源再更新预期。

`DecorationSourceAuditTest` 读取 `DECORATION_SOURCE_AUDIT_DIR` 内的 13 份条目表、13 份途径表与 12 页 HTML；名片、手办可从相邻 `player-decoration-audit` 目录读取。11 月 14 日样本核对当时九种 Lua 主源的 226 条资料、三个复杂目录的图片身份与上述预期冲突。后补的移动端气泡使用另一批样本。

相关回归见 `DecorationHtmlCompletenessTest`、`DecorationHtmlPublicationTest` 与 `DecorationCatalogApiTest` 的来源/年龄矩阵。`missing-main-artwork.html` 基于已捕获结构缩减，明确标记为缺文件的合成变体；覆盖无 img 的完整资料、主图声明边界、非空部分坏卡、重复卡片、合法 JSON 坏正文保留旧缓存、旧目录可读、在线 HTML 优先、过期 Lua 排除、cacheOnly/正常离线一致以及取消传播。

## 2026-11-30：移动端装饰与角色表情

- [移动端聊天气泡](https://wiki.biligame.com/klbq/聊天气泡移动端) 页面修订 **112329** 引用移动端展示模块。条目表 **121389**、途径表 **121390** 和实际渲染 HTML 各有 **70** 条，文件为 `聊天气泡移动端_<id>.png`。Android 补上独立原生入口、搜索和 Wiki 链接分流，PC 目录仍读自己的双表。
- 移动端展示模块 **121395–121397** 将目录生成统一为按 ID 排序，最终仅为移动端聊天气泡设 `200px` 展示高度；PC 展示模块 **121398** 也为 PC 气泡设同一网页高度。原生沿用图鉴卡片，不读网页像素高度。
- 头像框 **121399/121400** 有 84 条公开数据，与途径按 ID 对应，比旧快照多 13 条；源码中另有一条已注释的 `3020005`，不进入目录。喷漆 **121391/121392** 新增 `30100013–30100015`，均在喷漆页 **115682** 的「移动端喷漆」分组正常渲染，该组现有 33 张，继续随 HTML 更新。
- 移动端勋章 **121351/121352** 新增「美好纪念」和「绛梅腰佩」，两条都在独立页面 [勋章移动端](https://wiki.biligame.com/klbq/勋章移动端)（正文 **112217**）渲染，PC 页没有这两条。Android 补独立入口、搜索和 Wiki 链接分流，继续按页面分别读取和缓存 HTML。
- 角色表情 **121393/121394** 合并渲染在[表情包](https://wiki.biligame.com/klbq/表情包)页面 **115979**，包括 `60001078–60001081`。Android 的表情包入口打开原生画廊；来源字段识别「获得方式：」和旧「获取方式：」，与名称、简介分开，并保留来源列表换行与 `【移动端】` 标记。网页导航直接链接 Wiki 原文。
- `DecorationModuleParserTest`、`GalleryParsersTest` 和 `WikiNativeLinksTest` 有离线小样本回归。可选 `DecorationSourceAuditTest.november30MobileCatalogsMatchCapturedUpstreamData` 使用 `DECORATION_NOV30_AUDIT_DIR` 下的 `deco-<revision>.txt` 与 `decoration-nov30-{mobile-chat,mobile-badges,sprays,stickers}.html`，核对本次真实捕获；旧 11 月 14 日快照测试仍单独运行。

## 2026-12-02：移动端 S4 段位勋章

条目表 **121603** 和获得方式表 **121604** 新增 `33004045–33004053`，从「至纯物质-S4」到「奇点-S4」。勋章移动端正文仍为 **112217**，渲染结果随模块同步；玩家在原生移动端勋章目录刷新即可查阅。PC 勋章继续读自己的页面，不合并目录。离线回放入口为 `DecorationSourceAuditTest.december2SeasonMedalsLoadThroughTheExistingMobileCatalogOnly`，用 `WIKI_DEC02_AUDIT_DIR` 加载 `mobile-badges.html` 与 `pc-badges.html`。

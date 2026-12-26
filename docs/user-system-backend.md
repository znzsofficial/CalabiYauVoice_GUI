# 用户系统：账号、留言、管理与崩溃报告

从侧栏「留言板」、用户档案弹窗和网页管理后台 `/admin` 进入。[Worker 配置、D1 迁移与运维](worker-operations.md)单独维护。应用统计只复用管理员鉴权，独立接口和口径见[匿名使用统计](app-usage.md)。

## 架构概览

```
客户端 (Android / Desktop / Web)
   │
   ├── 读档案 / 留言 / 点赞数          GET  /api/user/*
   ├── 发留言 / 点赞（带 Wiki Cookie）  POST /api/user/*
   ├── 更新资料 / 上传头像（带 Cookie） PUT/POST /api/user/*
   │        ▼
   │   Cloudflare Pages Worker (downloadPage/src/api/_worker.ts)
   │        ├── D1  calabiyau-db       用户档案 / 留言 / 点赞 / 限流
   │        ├── R2  calabiyau-releases  APK
   │        ├── R2  calabiyau-user-assets 用户头像
   │        └── MediaWiki userinfo API  Cookie 身份校验
   │
   └── 管理后台 /admin（密码保护） → /api/admin/*
```

- 客户端共享封装：`shared/src/commonMain/kotlin/data/CustomUserApi.kt`
- 数据模型：`shared/src/commonMain/kotlin/data/CustomUserProfile.kt`

Worker 按职责拆分：[`_worker.ts`](../downloadPage/src/api/_worker.ts) 只负责路由和统一错误处理；`http.ts` 负责限量读取与参数校验，
`auth.ts` 负责 Wiki/管理员鉴权及访客 HMAC，`identity.ts` 负责已验证名字别名及旧行归属补全，`writes.ts` 负责原子写入门禁，
`profiles.ts`、`avatars.ts` 处理档案与头像；`commentQueries.ts` 负责留言读取、分页、作者展示和幂等结果查询，`comments.ts` 负责发布、回复与删除。`likes.ts`、`notifications.ts`、`moderation.ts`、`admin.ts` 处理互动及管理业务，`usage.ts` 处理独立的安装日统计与归档，
`crashes.ts` 处理崩溃报告，`releases.ts` 负责 APK Range/HEAD/ETag，`proxy.ts` 负责上游代理。

[`types.ts`](../downloadPage/src/api/types.ts) 定义运行环境、后台任务上下文和已验证身份。用户与管理路由先检查 D1 绑定，再把 `DbEnv` 传给业务层。请求体字段从 `unknown` 开始校验，查询行类型靠近各自的 SQL 定义。数据库行、旧客户端 JSON 和社区扩展字段各自独立，避免把内部列直接暴露到旧接口。

[`db.ts`](../downloadPage/src/api/db.ts) 中的 `query<Row>` 将结果类型与对应语句绑定，`batch` 按语句顺序推导结果，`readAfter` 用于可变数量的写入和末尾回读。每组操作保留在同一次 D1 批处理中。聚合查询用 `one` 验证恰好一行，可选记录由业务层判断缺失。行类型仍需要与实际 SQL 列和空值约束核对，修改投影时应同步检查本地 D1 的响应。

URL 数字参数只解析十进制文本。旧管理接口的留言编号与审核截止编号兼容正整数和数字字符串，数组与对象返回 400。社区个人记录和发帖回执中的屏蔽引用会一并移除昵称、访客标记、Wiki ID 和摘要。旧留言板响应继续省略社区专属字段。

`community.ts` 集中处理开关、板块和发帖身份校验，`interactions.ts` 负责社区点赞和收藏，`communityModeration.ts` 负责举报和个人规则。旧档案点赞仍由 `likes.ts` 处理。代理与身份校验共用 `wikiOrigin.ts` 的上游地址和公开请求头，Wiki 登录凭据只在身份校验时附加。

## 稳定身份与归属

`bid` 是档案的存储主键。`0010` 通过 Wiki ID 与已验证名字别名查找同一档案，对外返回最近验证过的名字。

`0009_stable_user_identity.sql` 将留言作者和通知收件人绑定到不可变的 MediaWiki 用户 ID：
留言保存 `author_wiki_user_id`，通知保存 `recipient_wiki_user_id`；删除归属、自回复判断、
通知读写都优先按 Wiki 用户 ID 匹配，BID 仅用于显示和迁移前旧行的兼容回退。
迁移按 `user_profiles.wiki_user_id` 回填旧行，用户改名后仍能读取旧通知、删除自己的旧留言，
也不会因 BID 变化被误当成新身份。不同 Wiki ID 不能仅因 BID 相同而合并。

- `wiki_user_aliases` 保存已验证的 BID → Wiki ID 映射；`wiki_user_names` 保存最近验证的名字。
  正常鉴权成功后同步映射，并补全这些别名下的旧留言/通知/点赞归属；不依赖用户是否建过自定义档案。
  名字与另一个非空 Wiki ID 冲突时返回 `IDENTITY_CONFLICT`，不能覆盖或自动合并对方档案。
- 每次仍向 Wiki 验证身份。已匹配的别名与当前名在无待补记录时只做一次 D1 查询。`0015` 的局部索引覆盖待补的留言、点赞与通知；旧别名下后来出现的记录也要检查。首次登录、改名或发现缺失归属时执行原子补全。
- `avatar_assets.owner_wiki_user_id` 与 `profile_likes.author_wiki_user_id` 优先用于所有权判断。
  老头像按精确文件名/已验证别名兼容，不能使用另一个用户的对象；改名不会重置档案/头像限流。
- 一个非空 Wiki ID 只保留一个活动档案。已有重复档案按 `updated_at DESC,bid ASC` 确定活动版本，
  其余原始字段先存入 `user_profile_archive`，旧名字别名仍保留；重复版本的个人板和点赞合并到活动档案的存储 BID。
  归档是资料元数据备份，不是 R2 文件备份；不用的头像仍遵循既有孤儿清理规则。
- 匿名身份判定是 `author_wiki_user_id IS NULL AND author_bid='anon'`，不能仅凭字符串判定。
  BID 兼容授权和旧留言档案关联均排除匿名占位，真实同名账号只可操作其 Wiki ID 所属留言。
- 未应用 `0010` 的环境先[备份并核对数据](worker-operations.md#部署与运维)。名字冲突由管理员核对，不能直接改写归属 ID。生产库已应用 `0010`，见[2.1.21 发布记录](releases/2.1.21.md#兼容性与边界)。

## 崩溃报告

[`0014`](../downloadPage/migrations/0014_app_crash_reports.sql) 保存按应用版本和堆栈合并的诊断。Android 在[崩溃恢复页](android-architecture.md#崩溃恢复页)预览后，由用户确认向 `POST /api/app/crashes` 发送独立报告。服务端只接收崩溃时的版本名和版本号、Android API、异常类型及最多 12 个经过筛选的栈帧（类、方法、行号）。不传完整日志、异常消息、近期页面、Wiki 凭据或安装标识。

相同版本和堆栈只保留一份样本，累计收到次数和首末收件时间。报告编号的散列及内容指纹用于 7 天内的幂等确认；同号重试不加次数，同号不同内容返回 `409`。按每日轮换的 IP 散列限流，新报告同一地址最多每 30 秒一份。报告次数只反映主动发送量。

最后收到满 30 天的组从管理列表排除；接收新报告及后台维护都会分批清理过期样本和收据。同一问题在过期后再次出现时作为新一组计数。首次上线先备份 D1、应用 `0014` 并部署 Worker，然后发布带发送入口的 APK。生产验证只读管理列表；测试发送走本地 Worker。发布时在仓库外按版本保留对应的 R8 映射，以便还原栈帧。

## 用户 API（/api/user/*）

所有响应带 CORS 头；错误统一为 `{"error": "..."}` + 非 200；业务错误额外带结构化
`errorCode`（如 `DISCUSSION_UNAVAILABLE`、`FOCUS_UNAVAILABLE`、`REPLY_TARGET_UNAVAILABLE`、
`IDEMPOTENT_RESULT_DELETED`、`IDEMPOTENT_RESULT_HIDDEN`），客户端只对这类权威后端错误做缓存失效。
头像字段在读取时拼成绝对 URL（`origin + 相对路径`）。

### 档案

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/user/profile?bid=` 或 `?wiki_id=` | 公开 | 单查；未建档返回 `{"profile": null}`，no-store |
| GET | `/api/user/session` | Cookie | 返回权威 Wiki ID 与当前 BID，同步已验证名字别名 |
| PUT | `/api/user/profile` | Cookie | 更新自己的档案；`avatarUrl` 只接受本服务 `/api/user/avatar/` 路径（相对/绝对均可，落库存相对路径）；替换头像时删旧 R2 对象 |

PUT 请求体：

```json
{ "customName": "...", "avatarUrl": "...", "bio": "...", "badge": "...", "expectedWikiUserId": 123 }
```

字段校验：昵称 ≤30、签名 ≤200、徽章 ≤20；超长或地址非法返回 400。
用户 PUT 保持全量替换语义以兼容旧客户端；管理员 PUT 为部分更新，省略字段保留、null 清空。
保存头像时还验证对象确实存在且属于目标用户；只允许自己的 active 对象。
新客户端编辑前重新验证身份，保存时附带 `expectedWikiUserId`；与 Cookie 的权威 ID 不符时返回
409 / `IDENTITY_CHANGED`，不能把旧账号编辑内容保存给新账号。此字段可省略以兼容旧版本。
Android 在上传、保存和回写界面前重新核对原会话。头像已确认上传但资料保存失败时，同一会话内对同一裁切结果再次保存复用该地址；换图或会话变化后不再复用。
社区「我的」打开编辑器时按当前 Wiki ID 独立读取档案，不使用侧栏快照、公开缓存或进行中的旧请求。只有明确返回 `profile: null` 才能按未建档打开；读取失败可取消或重试。保存回执直接更新同账号的社区和侧栏，早于编辑操作的社区档案读取不能覆盖它。

**跨设备编辑。** Android 侧栏、社区「我的」、Windows 账号页和网页管理后台保存时携带打开编辑器时的 `expectedUpdatedAt`，取自档案 `updatedAt`。用户首次建档传 `0`，只允许插入。字段须为非负安全整数，显式 `null` 返回 400。省略字段仍按旧契约写入，旧版仍可能覆盖较新的资料。Windows 发生冲突后保留当前输入，关闭后需要刷新账号资料才能再次编辑。

Worker 在写入 SQL 中同时检查版本。每次更新（含旧客户端和管理员）将 `updated_at` 置为当前 Unix 秒与旧值加一的较大者，同秒连写也能区分，无需迁移。版本过期、重复建档或用户端试图保存已删除的档案返回 409 / `PROFILE_CONFLICT`；管理员编辑已删除档案仍返回 404。冲突不触发头像清理，不记成功审计，不占用新的保存限流窗口。编辑器保留当前输入，提示复制内容后重新打开核对，不自动覆盖或合并。侧栏冲突后重新读取，失败时须先重试读取才能再次编辑。先更新 Worker，旧服务端会忽略版本字段。
读取同时提供 `wiki_id` 和 `bid` 时，Wiki ID 优先；改名后的名字与旧别名都解析到同一存储档案。

### 头像

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/api/user/avatar` | Cookie | multipart 字段 `file`；≤2MB；PNG/JPEG/WEBP；魔数与声明 MIME 一致性校验 |
| GET | `/api/user/avatar/<key>` | 公开 | 流式读取 R2，Cache 1 天 |

- 返回 `{ "avatarUrl": "/api/user/avatar/avatars/<uuid>.<ext>", "objectKey": "..." }`。
- 新对象使用随机 key，归属保存在 D1；旧 `<bid>_<16位hash>` key 精确解析 BID 后懒迁移。
- 服务端缓存 1 天；支持 HEAD。魔数校验只识别格式，不等同于完整图像解码。
- 请求读取期间限制实际字节数：图片 ≤2MB，multipart 额外允许 64KB 开销；超限 413。
- 替换/删除档案后，旧对象只有在属于该用户且没有任何档案引用时才进入 deleting 状态并删除。
- R2 删除失败留下可重试状态。上传成功但保存失败产生的孤儿，在超过 24 小时后通过维护接口回收。
- R2 与 D1 没有跨服务事务：上传采用限流占用和失败补偿，进程意外中断最多占用 30 秒窗口。

### 留言板

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/user/comments?bid=&page=&size=` | 公开 | 按时间倒序；带作者头像/昵称（档案 LEFT JOIN，匿名回退昵称/BID）；单页 ≤50 |
| POST | `/api/user/comments` | 可选 | 登录带身份（限流 10s）；未登录匿名（`authorName` 可选 ≤20 字，默认「访客」，按 IP 哈希限流 30s）；内容 ≤200 字 |
| DELETE | `/api/user/comments?id=` | Cookie | 仅作者本人可删；匿名留言只能走管理接口 |
| GET | `/api/user/replies?rootId=&before=&size=` | 公开 | 返回主留言 `root` 和游标分页回复 `comments`；按时间/id 倒序 |
| POST | `/api/user/replies` | 可选 | `{targetBid,replyToId,content,authorName?}`；与发帖共享限流及幂等契约 |
| GET | `/api/user/notifications?before=&size=` | Cookie | 当前用户的回复通知、未读数和游标；内容不可用时只返回状态 |
| PUT | `/api/user/notifications` | Cookie | `{id}` 标记单条已读，或 `{throughId}` 标记当前用户更早通知已读；重复调用幂等 |

新客户端使用 `before=<createdAt>:<id>` 游标，首屏不传；响应含 `hasMore`、`nextCursor`。
旧客户端的 `page/size` 继续可用。新插入、删除不会使游标翻页偏移。
主列表每页保留 `total` 和 `pinnedComments`，现有 Android 翻页时会替换这两个值。游标按 `(created_at,id)` 严格向前查，定位回复时包含目标本身。
发帖请求可带 `Idempotency-Key`（8–128 位字母、数字、下划线或连字符）；网络重试必须复用该值。
相同身份及 key 重放原留言，不再次计数；修改内容复用 key 返回 409，原留言已删除返回 410。
旧客户端不传 key 仍可发帖，但无法保证跨请求重试去重。
成功响应直接包含作者昵称和头像，不再让客户端等待刷新后才显示。

<a id="社区扩展默认关闭"></a>
#### 社区扩展

从 2.8.0 起，共享客户端只通过 `CommunityApi` 读取公开帖子和回复。旧版公开列表的 `offline_cache/message_board` 在启动清理时移除，独立保存的草稿不受影响。旧草稿发送接口和服务端留言、发现协议继续保留，旧版兼容用 [本地协议对照](../scripts/community/README.md) 验证。

[2.7.0 上线](releases/2.7.0.md)后，生产已启用社区。未配置开关的环境默认关闭。

依赖 [0016、0017 与上线开关](worker-operations.md#部署与运维)。`COMMUNITY_ENABLED` 未设为字符串 `1` 时新增入口返回 `404 / COMMUNITY_UNAVAILABLE`。保留原留言板接口与响应字段，客户端遇到关闭状态保留草稿，不得去掉标题或板块重新提交。

**Android 入口**。2.7.1 起从侧栏「社区」直接请求 `GET /api/user/community/posts`。身份与屏蔽规则就绪前仅展示骨架，服务暂停或请求失败时保留社区界面和重试入口。板块和个人页使用 Wiki 壁纸缩略图，由应用图片加载器缓存。断网时保留板块名称和入口。

已发布的 2.7.0 通过 `GET /api/user/comments?bid=__public__&discover=1` 识别社区，2.6.0 及更早客户端仍使用普通留言接口。服务端保留两种响应。

`CommunityApi` 使用专用 `GET/POST /api/user/community/posts` 和 `/api/user/community/replies`，旧 Worker 不识别路径时不能把只有正文的留言当成新帖发出。GET 自动限定公共入口并启用社区字段；POST 使用 `targetBid: "__public__"`，主帖必填标题，实名发帖和回复必传 `expectedWikiUserId`。下列原路径表示服务端兼容接口，新客户端不回退写入。

`MessageBoardState` 协调发言、删除、草稿和页面导航。`BoardIdentity` 验证 Cookie、会话和档案，代际变化后丢弃迟到结果。`BoardPages` 管理公共列表、讨论分页与回复定位。社区草稿按 `community:` 前缀与原留言板隔离，待确认载荷包含板块、标题、回复目标和请求编号。进入社区不再读写旧列表缓存。仅已有的旧留言草稿使用原提交协议和请求编号，发送成功或清空未提交的旧稿后恢复社区编辑器。离开讨论不保留引用摘要页。

`CommunityState` 在当前会话内管理互动与个人列表，翻页补查新增 ID，写入结果不确定时只回读。`CommunityHistory` 分别保存发言、收藏和收到的赞的游标、条目 ID、相对位置与偏移。离开时，已加载且无错误的有效窗口可在同一会话内复用，最多三页、150 条，30 秒有效期从首次打开计算。缓存失效后从锚点附近重读；原记录消失则定位到附近记录。窗口未覆盖第一页时可从列表顶部回到最新记录。重新核验身份时撤下私有正文，仅同一账号可恢复定位；换号或退出清除定位。

`CommunityRows` 只处理二级列表的切换和首次加载。切换时保留消息操作栏或个人资料卡，列表按方向进入；等待超过 120ms 才显示骨架，慢请求完成后正文单独淡入。回复首屏尚未返回时不显示空态。恢复个人列表时，先按实际列表头数量还原位置，再记录滚动，避免占位内容覆盖锚点。

`MessageBoardScreen` 负责入口、生命周期和页面组合。发言编辑、评论卡片、消息和资料弹层分别由 `BoardComposer`、`BoardComment`、`BoardInbox` 和 `BoardProfileSheet` 维护。用[隔离工具](../scripts/community/README.md)从主界面验收时，在仓库外的副本构建，不向正式包注入账号或地址。

Android 回到前台时，距上次刷新不足 60 秒、身份及会话版本仍有效、规则就绪、没有相关请求错误且通知未过期，才保留当前页面并跳过复验。其余情况沿用原有恢复流程，写入中延后同账号复验。

- 登录首屏并行读取公开帖子和 `GET /api/user/community/bootstrap`。后者实时验身一次，返回 `user,profile,owner,rules,unreadCount`，不缓存响应。仅无业务错误码的 404 回退到旧接口，当前页面余下访问沿用旧流程。旧流程并发预取规则，仅在 Cookie、会话版本和 Wiki ID 一致时采用。401、503 不触发协议回退。
- 新客户端仅在 `/community/posts` 和 `/community/replies` 带 `before` 的续页加 `compact=1`。仅响应明确返回 `compact:true` 时沿用已加载的总数和置顶，首屏刷新重新核对。旧客户端仍收到完整响应。500 条本地夹具、每页 20 条：帖子续页读取 566 → 57 行，讨论续页 1,047 → 547 行，后者仍计算根帖可见回复数。此为数据库读取行数，未测线上延迟。
- 首屏只取未读摘要，打开回复列表才加载详情。消息列表和个人活动的短期复用窗口为 30 秒，个人活动每类最多保留锚点附近三页。手动刷新通知跳过复用。账号变更清空私有状态，规则变化和相关写入使活动缓存失效；其他设备上的更改可能要到下次刷新才显示。
- 互动状态按 53 条一批补读，当前列表之外最多保留 106 条。点赞和收藏按帖子独立等待确认，先显示预期结果；写入期间的旧读取不能覆盖该条回执。不确定的写入只补读一次，不自动重发。

`CommunityBoardPreview.kt` 用本地夹具渲染实际界面，`CommunityPreviews.kt` 保留六页设计原型。`CommunityApiTest` 在安装 `downloadPage` 依赖后启动仅监听回环地址的临时 Worker，用模拟 Wiki 身份与本地 D1 验证请求；未安装依赖时跳过。Android 构建开关不替换站点地址，联调测试不向生产提交内容。

- 公共主帖继续使用 `POST /api/user/comments`，额外传单行 `title`（1–60，长度按 UTF-16）和 `topic`：`general` 综合交流、`guides` 攻略研究、`team` 组队招募、`feedback` 反馈建议。只传标题默认综合；只传板块不接受。正文仍为 1–200。个人板和回复不接受标题或板块。游客仍可发帖，实名发帖或回复可附 `expectedWikiUserId` 防止切号。新帖指纹包含标题和板块；两者均省略时沿用旧指纹与原 ID。管理搜索包含标题，审核列表在正文前展示标题，软删除同时清空标题和正文。
- `GET /api/user/comments?bid=__public__&community=1` 返回 `title`、`topic` 和 `likeCount`。旧公共主帖标题为空、归入综合。可按 `topic` 和 `q`（最长 60，按标题或正文作字面子串匹配）组合筛选，两者均可单独启用社区字段；总数、分页和置顶使用相同条件。默认仍按发布时间、ID 倒序。公共列表不返回本人互动状态。
- `GET/POST /api/user/replies?community=1` 使用原 `rootId` / `replyToId` 规则。`replyPreview` 只取同一讨论内可见的直接父留言前 80 个字符，不存引用副本；父留言隐藏或删除后，重新读取和重放原回执均无摘要。客户端不能把摘要写入长期离线缓存。
- `GET /api/user/interactions?ids=1,2` 需登录，最多 53 个编号（50 条加 3 条置顶），仅返回可互动公共留言的 `states`，每项为 `commentId,liked,bookmarked,likeCount`，按 ID 对应。不可见或已关闭讨论的缺项不可当成未点赞。切号丢弃旧结果。
- `PUT/DELETE /api/user/interactions` 需要登录，正文 `{commentId,kind,expectedWikiUserId}`；`like` 用于公共主帖和回复，`bookmark` 仅公共主帖。按稳定 Wiki ID 显式设定或取消，写入和状态查询同一事务。返回 `success,state`；目标不可见时仍允许取消自己的互动，返回空状态。超时只回读，不自动重发。与档案点赞 `/api/user/likes` 分开，暂不发点赞通知。
- `GET /api/user/bookmarks?before=&size=` 仅本人，返回 `comments,nextCursor`，按收藏顺序倒序，默认 20、最多 50。隐藏暂时排除，恢复可见；删除清理该条互动。游标沿用返回的字符串，不使用帖子时间。
- `GET /api/user/community/mine` 和 `/api/user/community/received-likes` 只显示本人实名发布的公共主帖及回复，不关联访客和个人板。前者按发言 ID 倒序，后者按最近一个仍有效的他人点赞 ID 倒序，`receivedLikes` 按发言汇总，不含自赞；取消会减少计数，不存点赞人历史，不增加未读。两者使用 `before` 和 `size`，隐藏或删除的内容、已不可见的讨论及引用目标不进入结果。点击主帖打开讨论，点击回复按 `focusId` 定位。消息红点和全部已读只作用于原回复通知。

#### 社区治理

- Android 先确认当前账号及屏蔽规则，再展示社区内容、引用、通知和个人记录。切号会撤销旧回调，旧稿按发言身份和讨论单独选择编辑器。认证失败显示重试，明确收到 401 后可主动选择访客。屏蔽请求回执丢失时重新读取规则，读取失败前不放开内容。
- 收藏在分页前排除已屏蔽作者。本人发言仍可见，已屏蔽的引用目标不带名称或摘要。屏蔽主帖作者时，该讨论下的嵌套回复也不会再生成新通知。既有通知保留历史和已读状态，隐藏内容不带预览。关闭社区入口后，兼容 Worker 仍执行通知规则。
- 在举报队列执行隐藏或永久删除时，分别通过 PUT 正文或 DELETE 查询参数传入 `throughId`。写入语句校验当前批次；新举报到达或原批次已处理时返回 `409 STALE_REVIEW`，重新加载后再确认。普通管理列表不传这个参数。忽略只清除截止编号内的举报，`changed:false` 表示已无对应待办。

- 登录后从发言「更多操作」举报他人公开内容，含访客发言。`POST /api/user/community/reports` 接收 `expectedWikiUserId,commentId,reason`；固定类型 `spam/abuse/other`。同一账号和留言只保留一条待办，每个账号 30 秒内最多新增一条。举报本身不改变内容可见性。
- 后台「留言板管理 → 待处理举报」复用 `GET /api/admin/comments?reports=1`，只返回分类计数和本批次最大编号 `throughId`，不返回举报人。隐藏或删除该条留言同步移除待办；`PUT /api/admin/comment` 的 `dismiss_reports` 提交 `id,throughId,reason`，只清理已查看批次。处理与审计在同一事务，重复确认不重复记账。
- `GET /api/user/community/preferences` 只返回本人规则。PUT 传 `expectedWikiUserId,kind,target,commentId`，服务端核实实名作者 ID（`block`）或讨论根 ID（`mute`）；DELETE 无需原文仍可见。「我的 → 屏蔽与免打扰」可按编号撤销。屏蔽是个人显示偏好，公共数据仍可被其他人读取，访客不按昵称关联。社区隐藏被屏蔽者的正文与引用，收到的赞排除该账号；免打扰仅停发该讨论后续回复通知，不删除历史消息。匿名使用统计不记录上述操作。

#### 两层讨论与删除规则

- 主列表仅返回主留言（旧版客户端不混入回复）；新增 `replyCount` 表示未删除回复数。
- 回复主留言或另一条回复均传 `replyToId`，服务端计算 `rootId`，不信任客户端传入的根 ID。
- 回复目标必须与 `targetBid` 属于同一留言板，且目标和主留言都未删除。
  SQL 写入时再次检查，避免校验后主留言被并发删除；拒绝时释放限流占用。
- 返回字段包括 `rootId`、`replyToId`、`replyToName`、`replyToTag`、`deleted`。
- 回复列表包含删除占位，`total` 为含占位的数量；主留言 `replyCount` 是有效回复数。
- 删除会清空原文并设置 `deleted_at`。公开接口不返回删除内容、作者或头像；引用显示“已删除留言”。
- 主留言删除后已有回复仍可读取，但整条讨论停止接收新回复；无有效回复的已删除主留言从主列表移除。
- 重复删除同一作者的留言仍成功；已删除留言的幂等重放返回 410，不能借重试复活内容。
- 管理删除接口采用相同规则，管理列表标记主留言/所属讨论和删除状态。
- Android 在同一页面进入讨论详情，支持回复目标取消、分页重试、分别保存主列表及讨论草稿。
  离开页面取消请求，切换讨论后由 `BoardPages` 丢弃旧请求结果。
- 草稿与未确认发送的原始内容、回复目标、身份标识、幂等 key 按讨论一起保存在本地，不存 Cookie。
  切换讨论、页面重建后重试同一内容继续使用原 key；确认成功才清除。超过服务端 7 天去重窗口的
  未确认请求不会自动作为新请求重发，需先核对发送结果或明确修改内容。
- 显式匿名与实名草稿分别保存；匿名输入/发帖不依赖 Wiki 身份请求成功，也不会将失效登录凭据静默降级成匿名。
  待确认请求额外固定 `submissionActor`、`targetBid`，原身份重试沿用原 key；未确认前切换身份会被阻止。
  升级前的 Wiki-owner 待确认请求若缺少提交身份，不能推断当时是否匿名，重试时要求先核对并明确编辑内容。
- 社区列表只接受当前请求返回的记录。服务器返回空列表时清空当前结果，不从旧留言板缓存恢复。
- 刷新发现原回复目标已删除时，只标记目标不可用，保留原目标及待确认请求；不会自动改为回复主楼。
  用户核对发送结果后可明确选择新的回复目标，再创建新请求。此不可用状态也随草稿持久化。
- 删除成功立即将本地内容及引用改为占位、关闭已删除主留言的回复输入；刷新失败不会恢复原文。
- 主列表和已打开讨论各自保留已加载数据、游标、滚动位置。返回主列表只更新变动主留言，避免重回第一页。
- 发帖/删除期间，主列表与讨论详情的系统返回和顶部返回统一限制；意外离开后待确认请求仍可恢复。
- 个人板主留言的条件 INSERT 同样重新检查目标档案存在性，校验后被删除时返回 409 并释放限流。
- 登录用户在留言板顶部看到未读通知数；点击通知先导航到对应讨论，已读标记随后独立异步更新，
  认证服务临时不可用不影响打开公开可读的讨论。
  自己回复自己不通知，匿名用户不接收通知；匿名用户回复登录用户仍会给对方生成通知。
  隐藏/删除回复、主留言或直接被回复的留言后，通知保留但只显示状态，不返回内容或作者信息。

#### 回复通知契约

- 只通知直接被回复留言的作者；回复另一条回复不会额外通知主楼作者。仅统计上线后的回复，不回填历史通知。
- GET 响应含 `notifications`、`unreadCount`、`latestId`、`nextCursor`；按通知 ID 倒序，`before` 使用通知 ID。
- PUT `{id}` 仅标记本人的单条通知；`{throughId}` 标记本人编号不超过边界的通知。
  对其他用户或不存在的 ID 不执行变更，重复调用不会重复计数。不可见通知仍计入未读，用户可正常标记已读。
- Android 的“全部已读”边界固定为首屏返回的 `latestId`，翻页期间新到的通知不会被误标已读。
- 回复通知的状态卡区分首屏读取、翻页和已读状态。翻页故障在列表末尾重试原游标；未收到标记已读确认时只提供「刷新通知」，重新读取列表，不重放标记请求。其它页读取成功不清除这项确认状态；旧账号列表上的迟到操作不会为新账号发送标记请求。
- 通知和回复、幂等记录共用同一事务；通知写入失败，回复和限流占用一起回滚。重放已有发帖结果不重复通知。
- `GET /api/user/replies?rootId=&focusId=` 返回从目标回复开始向更早内容的窗口，用于直接定位旧回复。
  `focusId` 与 `before` 不可同时使用，后续翻页使用返回游标；“查看最新回复”退出定位模式。
- 未读数在进入留言板、刷新、打开通知列表时拉取；本阶段不包含后台系统推送或长连接。
- 通知按不可变的 Wiki 用户 ID（`recipient_wiki_user_id`）归属；迁移前的旧行按 `recipient_bid` 兼容读取，
  0009 回填后改名不影响归属。
- 通知分页分别取稳定 ID 和无 ID 的旧收件人记录，合并后只查当前页及一条后续记录的内容。`latestId` 和未读数始终覆盖全部页面。`authorBid` 与留言列表一样使用最近验证的名字。
- 本地回归：`node --test --test-name-pattern="board read costs|0015 preserves" tests/backend.test.mjs`（在 `downloadPage/` 下）。500 条主留言、500 条点赞和 500 条未读通知的夹具分别记录 SQL 条数、读写行数与响应字节数，检查兼容翻页与稳定账号读取无写入。行数用于对比本地查询计划，不作为线上延迟或费用估算。
- 没有可回填 Wiki ID 的旧实名留言仍可按非匿名 BID 生成通知；收件人验证登录后再补全稳定归属。

公共留言板 `target_bid = "__public__"`；个人档案留言板 `target_bid = <该用户 bid>`。
发留言与点赞的 `targetBid` 为 `__public__` 之外时，要求 `user_profiles` 中该档案已存在
（防任意字符串刷垃圾板），否则 404。

### 点赞

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/user/likes?bid=` | 公开 | `{count, likedByMe}`；带有效 Cookie 才有 `likedByMe` |
| PUT | `/api/user/likes` | Cookie | `{targetBid}`；设为已赞，重复请求不反转；返回 `{liked, count}` |
| DELETE | `/api/user/likes` | Cookie | `{targetBid}`；取消点赞，重复请求不反转 |
| POST | `/api/user/likes` | Cookie | 兼容 2.1.10 的 toggle；在单个事务中执行；新客户端不用此入口 |

## 管理后台（/api/admin/*，/admin 页面）

### 内容管理

- `PUT /api/admin/comment`：`{id,action,reason?}`；action 为 `hide/restore/pin/unpin`，原因最多 200 字。
- 隐藏不清空原文，可恢复；删除清空原文，不可恢复。隐藏主留言使整个讨论不可公开访问。
- 回复单独隐藏后，恢复主留言不会取消回复自己的隐藏状态。公开引用只显示“已隐藏留言”，不返回被隐藏作者的昵称/编号。
- 隐藏检查覆盖主列表、讨论详情、回复写入和幂等重放；管理列表仍可查看并恢复隐藏内容。
- 每个板最多 3 条置顶，只允许未删除且未隐藏的主留言；隐藏或删除自动取消置顶，恢复不自动重新置顶。
- 主列表返回独立 `pinnedComments`；普通 `comments` 保持完整时间序列（含置顶），游标不依赖置顶状态。
  新 Android 顶部展示置顶区，并按 ID 从普通展示区去重；旧客户端继续看到普通时间序列。
- `GET /api/admin/audit?before=` 返回管理操作记录，按 ID 倒序游标分页。记录置顶/隐藏/恢复、留言删除、档案编辑及删除。
- 状态修改和审计写入使用同一 D1 事务，审计失败整体回滚。重复设定同一状态不重复记录。
- 当前管理员鉴权只有共享密码，因此 actor 固定为 `admin`，不能区分具体个人；不记录凭据、Cookie 或原文快照。
  moderation 操作支持填写原因；档案编辑/删除及旧留言删除接口的原因留空。
- Android 每次进入讨论重新校验可见性；仅 `DISCUSSION_UNAVAILABLE` 清空失效讨论，不能按所有 404 等状态码笼统清缓存；超时、断网、503 等临时失败保留已有内容及游标。
- 已删除主留言仍可隐藏或取消隐藏整条讨论；取消隐藏仅恢复讨论可见性，不恢复原文，也不能重新置顶。
  已删除回复不能恢复原文。重复删除返回幂等成功，仅首次发生删除状态变化时写审计；不存在或无权访问返回 404。
- 通知列表临时刷新失败保留上次未读数、列表、游标和“全部已读”边界，并显示数据未刷新的提示；鉴权失效或账号切换清空缓存。

鉴权：请求头 `X-Admin-Password` 与 `env.ADMIN_PASSWORD` 比较
（两侧 SHA-256 后比对，密钥值做 trim 防御）。
哈希字节使用定时安全比较，不直接比较字符串。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/profiles?q=&page=&size=` | 搜索（BID/昵称模糊、WikiID 精确），按 updated_at 倒序 |
| GET | `/api/admin/profile?bid=` 或 `?wiki_id=` | 精确载入待编辑档案，不使用模糊搜索首项代替 |
| PUT | `/api/admin/profile` | `bid` 必填；只更新请求提供的字段，已删档案返回 404；头像归属与有效性随写入核验 |
| DELETE | `/api/admin/profile?bid=` | 删除档案、该用户的留言板与点赞；未被其他档案引用的头像进入清理 |
| GET | `/api/admin/comments?page=&size=&q=` | 全站留言列表（跨目标，含匿名昵称；按内容/作者/目标搜索） |
| DELETE | `/api/admin/comment?id=` | 删除任意留言 |
| GET | `/api/admin/usage` | 近 30 天逐日统计、今日版本、各功能去重安装数和结果、历史累计；只返回聚合数据，见[统计口径](app-usage.md#面板与口径) |
| GET | `/api/admin/crashes?page=&size=` | 崩溃报告分组、样本和次数，按最近收件倒序，单页最多 50 组 |
| POST | `/api/admin/maintenance` | 分批清理孤儿头像、过期限流/幂等记录、旧已读通知和过期崩溃报告，同时归档过期统计明细 |

页面 `downloadPage/admin.html` 的公开入口为 `/admin`，凭据保存在当前标签页的 `sessionStorage`。顶部有「用户档案」「留言板管理」「操作记录」「应用统计」「崩溃报告」。统计与留存按[安装口径](app-usage.md#面板与口径)汇总；崩溃报告支持展开并复制当前分组的样本堆栈。

管理搜索按字面匹配，`%` 和 `_` 也按原字符查找；留言作者优先用稳定 Wiki ID 关联档案。管理页保存档案时只提交相对于打开弹窗时确实改过的字段；清空文本或勾选删除头像才提交对应的空值。同一弹窗中未改的字段可保留其他人的更新。用户档案 PUT 仍按已发布客户端的全量替换语义处理。

列表只接受最新请求的结果。切换档案或离开档案页后，旧读取不能打开编辑窗口或覆盖正在编辑的资料。保存档案和处理留言期间保留当前弹层，收到响应后显示结果；删除先确认。手机宽度不足时，表格在自己的区域内横向滚动。

## 鉴权与限流模型

- **用户写操作**（改档案、传头像、发留言、点赞、删自己的留言）：
  仅将显式请求头 `X-Wiki-Cookie` 转发到
  `MediaWiki action=query&meta=userinfo`，取 `id != 0` 且非 anon 的
  `name`（即 BID）与 `id`（即 wiki_user_id）。
  请求带浏览器 UA / Referer / Origin，避免 EdgeOne WAF 拦截。
- **管理操作**：`X-Admin-Password` 头。
- **鉴权失败分类与短缓存**：无凭据才允许匿名；凭据失效返回 401；上游超时/风控/数据错误返回 503。
  每次鉴权回源超时 8 秒，首次连接在 3.5 秒内抛错时重试一次。站点普通 Cookie 不转发。
  仅普通 GET 可按 `sha256(X-Wiki-Cookie)` 复用 `caches.default` 中的成功身份（180 秒）或同一 isolate 内的在途查询。写操作、`GET /api/user/session`、`GET /api/user/community/bootstrap` 和带 `Cache-Control: no-cache` 或 `no-store` 的请求独立回源；`no-store` 不写入结果。传入数据库时仍逐请求执行 `recordWikiIdentity`。
  401/503 均不缓存。Wiki 明确返回匿名身份时，尝试删除当前数据中心对应的成功缓存，并阻止同一 isolate 内较早的查询回填。其他数据中心或删除失败时，普通读取仍可能在缓存到期前使用旧身份；503 不视为退出登录。
- **限流**：留言、档案使用 D1 batch 条件写入事务；并发只有一次 claim 成功，SQL 失败连同计数回滚：
   - 保存档案：登录 10 秒/次（key=`uprof:wiki:<id>`）
   - 上传头像：登录 30 秒/次（key=`uav:wiki:<id>`）
   - 发留言：登录 10 秒/条（key=`wiki:<id>`）、匿名 30 秒/条（key=`ip:<HMAC>`）
  - 点赞：幂等设定状态，无限流
  - 拒绝响应带 `Retry-After`；过期清理移至维护接口，不再每次写入扫描表。
- **匿名留言**：不可自行删除（无身份凭证），违规内容由管理后台清理。
- **访客编号**：标准 HMAC-SHA256 + 独立 GUEST_SECRET，显示 10 位十六进制后缀；没有配置密钥则返回 503，不退化为固定密钥。
  新 Android 保存安装级 UUID，并通过 `X-Guest-Id` 发给服务端，因此同网络不同安装可区分、换网络编号保持。
  旧客户端按 IP 派生；限流始终按 IP，不能通过换 UUID 绕过。编号不是身份凭证，仍可能碰撞。
  旧留言保留原编号；轮换 GUEST_SECRET 会改变新留言编号。
- **请求校验**：JSON 实际读取上限 16KB；类型/格式错误 400，超限 413。

## 客户端契约要点

- 字段命名（camelCase）：`bid` / `wikiUserId` / `customName` / `avatarUrl` /
  `bio` / `badge` / `updatedAt`。
- `SharedJson` 配置 `ignoreUnknownKeys = true`，新增字段向后兼容。
- 头像 URL：上传返回相对路径；读取/保存档案返回绝对 URL；D1 存相对路径。
- Android 上传管线：选图 → 采样解码 → 全屏方形裁切（拖动/双指缩放，
  `AvatarCropDialog.kt`）→ 限制 512px →
  WEBP 质量 85（API 30+ 用 `WEBP_LOSSY`）→ 上传。
- 侧栏 `WikiAccountState` 按 Cookie 和代数隔离身份、档案响应；切换账号会关闭旧编辑窗口。
  资料加载失败时保留错误状态，载入成功后才可打开编辑，编辑时固定资料快照避免刷新清空输入。
  Android 社区与两端资料编辑调用 `CustomUserApi.fetchSession` 时都直接核验，接口层不另存 Cookie 和会话结果。
- [ProfileReads](../shared/src/commonMain/kotlin/data/ProfileReads.kt) 按相同查询合并并发读取，仅缓存非空公开档案。有效期 60 秒，最多 64 条，读取时剔除过期项，超限时移除最久未使用的档案。资料写入结束后即使回执丢失也递增代数并失效缓存。新读取不等待写入前的请求，旧响应不能回填。
- Android `WikiAuthHelper.syncResponseCookies` 处理响应 Cookie 后立即重读 CookieManager，更新 500 毫秒的 `cookieMemo`。会话变化时同步推进版本号，回写资格和重试策略见 [Cookie 会话边界](android-webview-auth.md#cookie-会话边界)。
- 桌面端编辑窗口固定 Wiki ID；导入新账号时关闭旧窗口。上传/保存前重新验证身份，并向保存接口发送
  `expectedWikiUserId`；旧账号操作完成后不能把结果写入新账号 UI。

## 本地验证

在 `downloadPage/` 运行 `pnpm test:worker`，用本地数据验证读写、匿名与登录身份、越权拒绝、幂等和并发。生产环境的崩溃统计只做只读核对。涉及管理接口、代理与维护任务时另查[运维说明](worker-operations.md#日常维护)。

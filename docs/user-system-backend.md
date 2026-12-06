# 用户系统后端实现（Cloudflare）

本文档记录自定义 Wiki 用户档案、留言板与点赞功能的完整后端实现，
包括云资源配置、数据库结构、API 契约、鉴权模型与运维操作。

前端入口：
- 侧栏「留言板」页（公共留言板，匿名可发）
- 用户信息弹窗（自定义资料编辑 + 点赞）
- 网页管理后台 `/admin`

后台的“应用统计”沿用管理员鉴权，但统计记录不关联 Wiki 账号或留言档案。独立接口、D1 迁移及归档规则见 [Android 匿名使用统计](app-usage.md)。

---

## 1. 架构概览

```
客户端 (Android / Desktop / Web)
   │
   ├── 读档案 / 留言 / 点赞数          GET  /api/user/*
   ├── 发留言 / 点赞（带 Wiki Cookie）  POST /api/user/*
   ├── 更新资料 / 上传头像（带 Cookie） PUT/POST /api/user/*
   │        ▼
   │   Cloudflare Pages Worker (downloadPage/src/api/_worker.js)
   │        ├── D1  calabiyau-db       用户档案 / 留言 / 点赞 / 限流
   │        ├── R2  calabiyau-releases  APK
   │        ├── R2  calabiyau-user-assets 用户头像
   │        └── MediaWiki userinfo API  Cookie 身份校验
   │
   └── 管理后台 /admin（密码保护） → /api/admin/*
```

- 客户端共享封装：`shared/src/commonMain/kotlin/data/CustomUserApi.kt`
- 数据模型：`shared/src/commonMain/kotlin/data/CustomUserProfile.kt`

Worker 按职责拆分：`_worker.js` 只负责路由和统一错误处理；`http.js` 负责限量读取与参数校验，
`auth.js` 负责 Wiki/管理员鉴权及访客 HMAC，`identity.js` 负责已验证名字别名及旧行归属补全，`writes.js` 负责原子写入门禁，
`profiles.js`、`avatars.js`、`comments.js`、`likes.js`、`admin.js` 处理账号及管理业务，`usage.js` 处理独立的安装日统计与归档，
`releases.js` 负责 APK Range/HEAD/ETag，`proxy.js` 负责上游代理。
Wiki API、平衡数据和文件下载在 Vite 与 Pages 中共用 `downloadPage/src/api/proxy.js` 的上游规则；Vite 只负责把本地 HTTP 请求与流转换成 Web `Request`／`Response`。Vite 不模拟用户 API、D1 或 R2 APK；发布时的 Worker 打包与静态文件复制见[站点构建](release-version-checklist.md#site-build)。

## 2. 云资源与配置

| 资源 | 名称 / ID | 绑定 | 用途 |
|---|---|---|---|
| D1 | `calabiyau-db` | `DB` | 档案、留言、点赞、通知、限流、管理审计；另有独立的应用统计表 |
| R2 | `calabiyau-releases` | `RELEASES` | APK 分发 |
| R2 | `calabiyau-user-assets` | `USER_ASSETS` | 用户头像 |
| Pages 密钥 | `ADMIN_PASSWORD` | `env.ADMIN_PASSWORD` | 管理后台密码 |
| Pages 密钥 | `GUEST_SECRET` | `env.GUEST_SECRET` | 至少 32 字符的独立随机密钥；访客编号和统计使用不同 HMAC 输入，不复用管理员密码 |
| Pages 密钥 | `GITHUB_TOKEN` | `env.GITHUB_TOKEN` | Star 计数（既有） |

配置见 `downloadPage/wrangler.jsonc`（含 `migrations_dir: ./migrations`）。

密钥在 Pages 项目 `calabiyauwiki` 的生产环境管理，不写入 `wrangler.jsonc`。不要提交从控制台下载的 `downloadPage/wrangler.toml`：它可能包含密钥，已由 Git 忽略。常规部署保留现有 `GUEST_SECRET`；轮换会改变访客编号，也会中断统计的跨日去重与留存关联。

## 3. 数据库结构

迁移脚本在 `downloadPage/migrations/`，依次：

### 0001_create_user_profiles.sql — 用户档案

```sql
CREATE TABLE user_profiles (
    bid TEXT PRIMARY KEY,            -- B站 UID（Wiki 用户名）
    wiki_user_id INTEGER,            -- MediaWiki 内部 ID
    custom_name TEXT,                -- 自定义昵称（≤30 字）
    avatar_url TEXT,                 -- 头像相对路径（/api/user/avatar/...）
    bio TEXT,                        -- 签名（≤200 字）
    badge TEXT,                      -- 徽章（≤20 字）
    created_at INTEGER NOT NULL DEFAULT (unixepoch()),
    updated_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX idx_user_profiles_wiki_id ON user_profiles(wiki_user_id);  -- 初始结构；0010 另加唯一索引
```

- `bid` 是档案的稳定存储主键，不再因改名重建档案。0010 通过 Wiki ID 与已验证名字别名查找同一档案；对外返回最近验证过的名字。
- 头像只存相对路径，读取时由 Worker 拼请求 origin 返回绝对 URL。

### 0002_create_comments_likes.sql — 留言板与点赞

```sql
CREATE TABLE profile_comments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    target_bid TEXT NOT NULL,        -- 被留言的用户；公共板为 "__public__"
    author_bid TEXT NOT NULL,        -- 作者 BID；匿名固定为 "anon"
    author_name TEXT,                -- 匿名昵称（0003 新增；登录用户为 NULL）
    author_ip_hash TEXT,             -- 匿名限流用 IP 哈希（0003 新增）
    content TEXT NOT NULL,           -- ≤200 字
    created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX idx_profile_comments_target ON profile_comments(target_bid, created_at DESC);

CREATE TABLE profile_likes (
    target_bid TEXT NOT NULL,
    author_bid TEXT NOT NULL,        -- 每人对每目标唯一 → 点赞/取消
    created_at INTEGER NOT NULL DEFAULT (unixepoch()),
    PRIMARY KEY (target_bid, author_bid)
);
```

### 0003_anonymous_comments.sql — 匿名限流

```sql
CREATE TABLE write_throttle (
    key TEXT PRIMARY KEY,            -- "bid:<bid>" 或 "ip:<sha256>"
    last_at INTEGER NOT NULL
);
```

### 0004–0009 — 匿名编号、写入一致性、回复与通知

`0004_anonymous_tag.sql` 增加匿名展示编号 `author_tag`。
`0005_backend_consistency.sql` 增加：
- `write_throttle.token`：标识一次成功取得写权限的请求，并索引过期时间。
- `write_requests`：按 `(actor, request_key)` 保存留言指纹及 ID，支持 7 天内幂等重放。
- `avatar_assets`：记录对象归属、创建时间和 active/deleting 状态，避免并发清理误删。
- `maintenance_state`：保存旧 R2 对象扫描游标；每次维护只处理一页。
- `(target_bid, created_at DESC, id DESC)` 留言游标索引。

`0006_comment_replies.sql` 增加 `root_id`、`reply_to_id`、`deleted_at` 及讨论索引。
旧留言的 `root_id` 为空，保持主留言语义；回复只归属顶层主留言，没有无限嵌套。

`0007_comment_moderation.sql` 增加 `hidden_at`、`pinned_at` 和 `admin_audit` 操作记录。
此迁移必须先于内容管理 Worker 部署执行。

`0008_reply_notifications.sql` 增加登录用户回复通知表。回复写入和通知生成在同一个 D1 batch 中；
通知只发送给直接被回复的登录用户，匿名收件人、自回复不产生通知；匿名作者回复登录用户仍会通知。通知不保存原文快照，
内容在读取时按当前隐藏/删除状态返回。

`0009_stable_user_identity.sql` 将留言作者和通知收件人绑定到不可变的 MediaWiki 用户 ID：
留言保存 `author_wiki_user_id`，通知保存 `recipient_wiki_user_id`；删除归属、自回复判断、
通知读写都优先按 Wiki 用户 ID 匹配，BID 仅用于显示和迁移前旧行的兼容回退。
迁移按 `user_profiles.wiki_user_id` 回填旧行，用户改名后仍能读取旧通知、删除自己的旧留言，
也不会因 BID 变化被误当成新身份。不同 Wiki ID 不能仅因 BID 相同而合并。

### 0010_account_identity.sql — 档案、头像、点赞的稳定归属

- `wiki_user_aliases` 保存已验证的 BID → Wiki ID 映射；`wiki_user_names` 保存最近验证的名字。
  正常鉴权成功后同步映射，并补全这些别名下的旧留言/通知/点赞归属；不依赖用户是否建过自定义档案。
  名字与另一个非空 Wiki ID 冲突时返回 `IDENTITY_CONFLICT`，不能覆盖或自动合并对方档案。
- `avatar_assets.owner_wiki_user_id` 与 `profile_likes.author_wiki_user_id` 优先用于所有权判断。
  老头像按精确文件名/已验证别名兼容，不能使用另一个用户的对象；改名不会重置档案/头像限流。
- 一个非空 Wiki ID 只保留一个活动档案。已有重复档案按 `updated_at DESC,bid ASC` 确定活动版本，
  其余原始字段先存入 `user_profile_archive`，旧名字别名仍保留；重复版本的个人板和点赞合并到活动档案的存储 BID。
  归档是资料元数据备份，不是 R2 文件备份；不用的头像仍遵循既有孤儿清理规则。
- 匿名身份判定是 `author_wiki_user_id IS NULL AND author_bid='anon'`，不能仅凭字符串判定。
  BID 兼容授权和旧留言档案关联均排除匿名占位，真实同名账号只可操作其 Wiki ID 所属留言。
- **在尚未应用 0010 的环境，先备份 D1，检查重复 Wiki ID 与名字冲突，再应用迁移；随后部署 Worker，最后发布客户端。** 名字冲突应由管理员核对，不能直接改写归属 ID。生产库已应用 0010，见[2.1.21 发布记录](releases/2.1.21.md#兼容性与边界)。

### 0011–0012 — 匿名使用统计

[`0011`](../downloadPage/migrations/0011_app_usage.sql) 建立安装日明细，[`0012`](../downloadPage/migrations/0012_app_usage_history.sql) 建立不含安装标识的历史日汇总。统计上报走 `POST /api/app/usage`，不经过 Wiki 账号接口。保留期限与两张表的关系见[统计专题](app-usage.md#保存什么)。

### 0013 — 合并留言板后的置顶上限

[`0013`](../downloadPage/migrations/0013_limit_merged_board_pins.sql) 修正旧档案合并时遗留的超额置顶：每板按置顶时间、留言 ID 倒序保留前三条仍可见的主留言，清除多余置顶标记，正文与普通排序不变。

### 崩溃报告

[`0014`](../downloadPage/migrations/0014_app_crash_reports.sql) 保存按应用版本和堆栈合并的诊断。Android 在[崩溃恢复页](android-architecture.md#崩溃恢复页)预览后，由用户确认向 `POST /api/app/crashes` 发送独立报告。服务端只接收崩溃时的版本名和版本号、Android API、异常类型及最多 12 个经过筛选的栈帧（类、方法、行号）。不传完整日志、异常消息、近期页面、Wiki 凭据或安装标识。

相同版本和堆栈只保留一份样本，累计收到次数和首末收件时间。报告编号的散列及内容指纹用于 7 天内的幂等确认；同号重试不加次数，同号不同内容返回 `409`。按每日轮换的 IP 散列限流，新报告同一地址最多每 30 秒一份。报告次数只反映主动发送量。

最后收到满 30 天的组从管理列表排除；接收新报告及后台维护都会分批清理过期样本和收据。同一问题在过期后再次出现时作为新一组计数。首次上线先备份 D1、应用 `0014` 并部署 Worker，然后发布带发送入口的 APK。生产验证只读管理列表；测试发送走本地 Worker。发布时在仓库外按版本保留对应的 R8 映射，以便还原栈帧。

## 4. 用户 API（/api/user/*）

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
发帖请求可带 `Idempotency-Key`（8–128 位字母、数字、下划线或连字符）；网络重试必须复用该值。
相同身份及 key 重放原留言，不再次计数；修改内容复用 key 返回 409，原留言已删除返回 410。
旧客户端不传 key 仍可发帖，但无法保证跨请求重试去重。
成功响应直接包含作者昵称和头像，不再让客户端等待刷新后才显示。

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
  请求和状态由 `MessageBoardState.kt` 管理，离开页面取消请求，切换讨论丢弃旧请求结果。
- 草稿与未确认发送的原始内容、回复目标、身份标识、幂等 key 按讨论一起保存在本地，不存 Cookie。
  切换讨论、页面重建后重试同一内容继续使用原 key；确认成功才清除。超过服务端 7 天去重窗口的
  未确认请求不会自动作为新请求重发，需先核对发送结果或明确修改内容。
- 显式匿名与实名草稿分别保存；匿名输入/发帖不依赖 Wiki 身份请求成功，也不会将失效登录凭据静默降级成匿名。
  待确认请求额外固定 `submissionActor`、`targetBid`，原身份重试沿用原 key；未确认前切换身份会被阻止。
  升级前的 Wiki-owner 待确认请求若缺少提交身份，不能推断当时是否匿名，重试时要求先核对并明确编辑内容。
- 磁盘列表预取只允许在网络成功之前渲染；服务器成功返回空列表也是权威结果，迟到缓存不得使旧留言重新出现。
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

## 5. 管理后台（/api/admin/*，/admin 页面）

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

## 6. 鉴权与限流模型

- **用户写操作**（改档案、传头像、发留言、点赞、删自己的留言）：
  仅将显式请求头 `X-Wiki-Cookie` 转发到
  `MediaWiki action=query&meta=userinfo`，取 `id != 0` 且非 anon 的
  `name`（即 BID）与 `id`（即 wiki_user_id）。
  请求带浏览器 UA / Referer / Origin，避免 EdgeOne WAF 拦截。
- **管理操作**：`X-Admin-Password` 头。
- **鉴权失败分类**：无凭据才允许匿名；凭据失效返回 401；上游超时/风控/数据错误返回 503。
  鉴权请求超时 5 秒，不会把登录用户悄悄降级成匿名。站点普通 Cookie 不转发。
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

## 7. 客户端契约要点

- 字段命名（camelCase）：`bid` / `wikiUserId` / `customName` / `avatarUrl` /
  `bio` / `badge` / `updatedAt`。
- `SharedJson` 配置 `ignoreUnknownKeys = true`，新增字段向后兼容。
- 头像 URL：上传返回相对路径；读取/保存档案返回绝对 URL；D1 存相对路径。
- Android 上传管线：选图 → 采样解码 → 全屏方形裁切（拖动/双指缩放，
  `AvatarCropDialog.kt`）→ 限制 512px →
  WEBP 质量 85（API 30+ 用 `WEBP_LOSSY`）→ 上传。
- 侧栏 `WikiAccountState` 按 Cookie 和代数隔离身份、档案响应；切换账号会关闭旧编辑窗口。
  资料加载失败不等于“未建档”，需载入成功后才可打开编辑，编辑时固定资料快照避免刷新清空输入。
  保存成功会使在途旧档案读取失效，身份临时请求失败可在 20 秒退避后重试。
- 账号读取缓存随写入失效，不能只等 TTL：`CustomUserApi.updateProfile` 保存成功后清空 60 秒的 `profileCache` 并递增代数，旧读取不能回填；Android `WikiAuthHelper.syncResponseCookies` 处理响应 Cookie 后清空 500 毫秒的 `cookieMemo`。Cookie 回写资格见 [Cookie 会话边界](android-webview-auth.md#cookie-会话边界)。
- 桌面端编辑窗口固定 Wiki ID；导入新账号时关闭旧窗口。上传/保存前重新验证身份，并向保存接口发送
  `expectedWikiUserId`；旧账号操作完成后不能把结果写入新账号 UI。

## 8. 部署与运维

在 `downloadPage/` 下用 `pnpm exec wrangler d1 migrations list calabiyau-db --remote` 核对生产库待迁移清单。新环境需按顺序应用[迁移目录](../downloadPage/migrations/)中的脚本；统计迁移的上线顺序与生产记录见[统计专题](app-usage.md#d1-和上线顺序)。

若本次发布依赖新迁移，先备份数据库（`d1 export` 的输出放在仓库外）；涉及 `0010` 时先按上面的身份冲突规则核对旧数据。确认待应用项后，执行 `pnpm exec wrangler d1 migrations apply calabiyau-db --remote`，确认成功且生产密钥已配置，再从项目根目录运行 `.\gradlew.bat webPush`。一并发布 Android 时遵循[版本发布清单](release-version-checklist.md)。

日常维护：
- 测试：downloadPage 目录 `pnpm test:worker`（Miniflare/workerd + 本地 D1/R2），`pnpm check`、`pnpm build`。
- `node -c` 只能验证语法，不能替代并发、鉴权、事务和 Range 回归测试。
- 维护调用不会自动调度；部署后定期使用管理凭据调用 `/api/admin/maintenance`。
  每次批量扫描最多 100 个 R2 对象、回收最多 100 个失去引用的过期对象；旧对象的登记与扫描游标同批提交。对象标记为 `deleting` 后才删除 R2，失败可继续清理。
  仍被引用的头像一律保留，包括保存在旧档案中的编码路径或不同站点域名下的完整链接。新保存的头像继续使用本站相对路径。
  头像与数据库维护独立执行，失败时响应的 `steps` 可区分哪一部分需要重试。
  每次最多清理限流记录（24 小时）、幂等记录（7 天）、已读通知（读后 90 天）各 1,000 条，并将最多 500 条过期安装日记录汇总后删除。普通统计上报也会小批量归档；清理积压时可重复维护，不会重复增加历史总数。
- APK 接口支持 GET/HEAD、单范围与 suffix Range、If-Range、ETag/304 和 416；HEAD 返回完整大小。
- 匿名 Wiki 元数据与媒体代理共享 D1 `maintenance_state` 中的 `wiki_upstream:<host>` 状态，无需新迁移。BWiki 与媒体 CDN 分别冷却；上游 `403`、`429`、`503`、`567` 或 Wiki 接口限流会暂停回源，优先遵守上游 `Retry-After`。缺省为 5 分钟（访问拦截）、1 分钟（限频）或 30 秒（服务不可用）。冷却到期仅一条请求可作为恢复探测；并发请求返回 `wiki_upstream_busy`，失败的探测延后再试，晚到的成功不能清除新的冷却。健康时仍由浏览器调度器控制搜索请求节奏。
- 媒体探测返回 `404`、`410` 时结束主机冷却，并保持该文件的原状态码。使用 `enable_request_signal` 将客户端取消传至 Worker；探测收到取消信号时释放槽位，不延长冷却。共享状态读取失败时，已有的公开缓存仍可读；未命中返回带 `Retry-After` 的明确 `503`，不在状态未知时回源。
- 公开缓存只收录白名单内校验通过、无需继续翻页的资料。普通读取回退时以 `X-Wiki-Cache: stale` 标明，旧内容不续期。显式刷新跳过边缘读取；允许回源时把 `Cache-Control: no-cache` 传给上游，冷却期间仍遵守共享限制。台词缓存接口只读取已通过校验的已有章节，未命中不回源。

## 9. 快速验证

```powershell
# 读（公开）
curl.exe "https://wiki.nekolaska.vip/api/user/profile?bid=123456789"
curl.exe "https://wiki.nekolaska.vip/api/user/comments?bid=__public__"
curl.exe "https://wiki.nekolaska.vip/api/user/likes?bid=123456789"

# 写（应 401）
curl.exe -X PUT -H "Content-Type: application/json" -d "{}" "https://wiki.nekolaska.vip/api/user/profile"

# 管理（应 200）
curl.exe -H "X-Admin-Password: <密码>" "https://wiki.nekolaska.vip/api/admin/profiles?page=1"
```

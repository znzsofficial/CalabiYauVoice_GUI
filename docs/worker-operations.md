# 下载站 Worker：配置、迁移与运维

[站点目录](../downloadPage/README.md)维护浏览器行为；[用户系统](user-system-backend.md)维护身份、留言、管理和接口，统计字段与保留期见[匿名使用统计](app-usage.md)。下方涉及远端的操作只在获准部署或维护时执行。

## 云资源与配置

| 资源 | 名称 / ID | 绑定 | 用途 |
|---|---|---|---|
| D1 | `calabiyau-db` | `DB` | 档案、留言、点赞、通知、限流、管理审计；另有独立的应用统计表 |
| R2 | `calabiyau-releases` | `RELEASES` | APK 分发 |
| R2 | `calabiyau-user-assets` | `USER_ASSETS` | 用户头像 |
| Pages 密钥 | `ADMIN_PASSWORD` | `env.ADMIN_PASSWORD` | 管理后台密码 |
| Pages 密钥 | `GUEST_SECRET` | `env.GUEST_SECRET` | 至少 32 字符的独立随机密钥；访客编号和统计使用不同 HMAC 输入，不复用管理员密码 |
| Pages 密钥 | `GITHUB_TOKEN` | `env.GITHUB_TOKEN` | Star 计数（既有） |

[项目配置](../downloadPage/wrangler.jsonc)指定 `migrations_dir: ./migrations`。

密钥在 Pages 项目 `calabiyauwiki` 的生产环境管理，不写入 `wrangler.jsonc`。不要提交从控制台下载的 `downloadPage/wrangler.toml`：它可能包含密钥，已由 Git 忽略。常规部署保留现有 `GUEST_SECRET`；轮换会改变访客编号，也会中断统计的跨日去重与留存关联。

## D1 迁移

字段、索引和回填逻辑以[迁移文件](../downloadPage/migrations/)为准。按文件编号依次应用。不要将早期建表语句单独用作当前数据库结构。

| 迁移 | 引入的能力与升级注意事项 |
| --- | --- |
| [0001](../downloadPage/migrations/0001_create_user_profiles.sql)–[0004](../downloadPage/migrations/0004_anonymous_tag.sql) | 用户档案、留言和点赞、匿名限流、访客展示编号 |
| [0005](../downloadPage/migrations/0005_backend_consistency.sql) | `write_throttle.token`、`write_requests`、头像对象登记、维护游标与留言游标索引 |
| [0006](../downloadPage/migrations/0006_comment_replies.sql)–[0008](../downloadPage/migrations/0008_reply_notifications.sql) | 两层讨论与软删除、隐藏和置顶及管理审计、回复通知。旧留言 `root_id` 为空，仍作为主留言 |
| [0009](../downloadPage/migrations/0009_stable_user_identity.sql)–[0010](../downloadPage/migrations/0010_account_identity.sql) | 登录用户迁至 Wiki ID。先检查重复 ID、名字冲突和归档，见[稳定归属](user-system-backend.md#稳定身份与归属) |
| [0011](../downloadPage/migrations/0011_app_usage.sql)–[0012](../downloadPage/migrations/0012_app_usage_history.sql) | 安装日明细和不可回溯安装身份的历史日汇总。见[统计依赖顺序](app-usage.md#d1-和上线顺序) |
| [0013](../downloadPage/migrations/0013_limit_merged_board_pins.sql) | 合并后的留言板按置顶时间、ID 倒序保留前三条可见主留言，清除多余标记，保留正文和普通排序 |
| [0014](../downloadPage/migrations/0014_app_crash_reports.sql) | [主动发送的崩溃报告](user-system-backend.md#崩溃报告)分组及去重收据 |
| [0015](../downloadPage/migrations/0015_legacy_identity_lookups.sql) | 仅为待补归属的留言、点赞和通知增加局部索引，不改业务行。按下方流程先备份、应用索引再部署 Worker；旧 Worker 可保留索引运行。建索引仍需扫描原表。 |
| [0016](../downloadPage/migrations/0016_community_posts.sql) | 新增主帖标题、板块、公共板块索引和独立互动表。旧留言 ID、回复关系、原档案点赞均保留。含此改动的 Worker 即使关闭社区也依赖该迁移。 |
| [0017](../downloadPage/migrations/0017_community_moderation.sql) | 新增待处理举报及屏蔽、静音规则。原回复通知写入、删除和后台审核也引用新表，必须先迁移再部署。 |

## 部署与运维

[社区扩展](user-system-backend.md#社区扩展默认关闭)已随 [2.7.0](releases/2.7.0.md) 在生产开放，D1 已迁移至 `0017`。[Pages 配置](../downloadPage/wrangler.jsonc)仅在 `env.production.vars` 设置 `COMMUNITY_ENABLED` 为字符串 `1`。生产环境显式声明 D1 和两个 R2 绑定，调整绑定时同步核对顶层与生产配置。

暂停时将生产开关改为字符串 `0` 并重新部署，保留当前下载清单、新表和兼容 Worker。核对带 `discover=1` 的公共留言响应不再返回 `communityEnabled:true`，社区列表返回 `404 / COMMUNITY_UNAVAILABLE`，普通留言仍可读。已公开帖的正文仍按普通留言可见，需下架的内容另行审核。恢复时将开关改回 `1` 并重新部署，复核新旧入口。

本地可按[隔离验收说明](../scripts/community/README.md)用 0014 快照演练升级与恢复，不需要生产凭据。正式变更时先核对备份可读和恢复目标，再逐项核对迁移结果。任一步失败即暂停后续部署。兼容 Worker 在开关关闭时也需要 0017，先用旧留言板验证读写、通知和管理，再单独决定是否开放。

回退优先关闭入口，验证旧版发现响应、回复通知与管理页。已有社区数据时不得直接回滚到只认识 0014 的 Worker，也不要删除新表。只有必须恢复数据库时才暂停写入、保存故障现场，在独立目标恢复备份并核对备份后新增的数据，再由负责人批准切换匹配的 Worker 和数据库。隔离演练不覆盖生产恢复耗时或备份后写入的合并。

在 `downloadPage/` 下用 `pnpm exec wrangler d1 migrations list calabiyau-db --remote` 核对生产库待迁移清单。新环境需按顺序应用[迁移目录](../downloadPage/migrations/)中的脚本；统计迁移的上线顺序与生产记录见[统计专题](app-usage.md#d1-和上线顺序)。

若本次发布依赖新迁移，先备份数据库（`d1 export` 的输出放在仓库外）；涉及 `0010` 时先按[身份冲突规则](user-system-backend.md#稳定身份与归属)核对旧数据。确认待应用项后，执行 `pnpm exec wrangler d1 migrations apply calabiyau-db --remote`，确认成功且生产密钥已配置，再从项目根目录运行 `.\gradlew.bat webPush`。一并发布 Android 时遵循[版本发布清单](release-version-checklist.md)。

<a id="pages-routes"></a>
### Pages 路由与本地检查

[路由清单](../downloadPage/public/_routes.json)由 Vite 复制到构建根目录。只有 `/api/*` 和 `/downloads/CalabiYauVoice-*` 进入 Worker。后者由 [APK 处理器](../downloadPage/src/api/releases.ts)精确识别版本号和 latest 文件名。更新清单 `/downloads/latest.json` 直接走 Pages，保留 `_headers` 的 no-cache。新增动态入口时同步检查前缀。

仓库根目录运行 `./gradlew webStatic`（Windows 用 `.\gradlew.bat webStatic`）。在 `downloadPage/` 运行 `pnpm exec wrangler pages dev dist --ip 127.0.0.1 --port 18794`，在同目录的另一个终端运行 `pnpm test:routes`。用 Worker 特有的预检响应区分静态路径，核对清单、重定向和全部历史 APK 路径。此检查不下载生产 APK。Vite preview 不执行 Pages 路由。路由稳定后仍需在实际部署时按发布清单抽查线上响应。

### 日常维护

按 Pages 项目的 `production_script_name` 筛选 `pagesFunctionsInvocationsAdaptiveGroups`。按状态分别记录成功、客户端断开和内部错误。D1 的 `d1AnalyticsAdaptiveGroups` 按绑定的数据库 ID 过滤，行数涵盖整个站点。比较社区上线前后时，按部署时间切分窗口，另看社区表汇总；函数执行成功数不能代替发帖成功数。

2026-12-20 本地开发期间只读抽查，时间均为 UTC。从 00:00 到约 15:20，生产项目共 729 次调用，655 次成功、71 次客户端断开、3 次内部错误（07:42 和 09:17）。2.7.1 部署后从 14:47 至 15:20 的 36 次调用均成功。D1 当日截至约 15:19 读取 9,575 行、写入 213 行。北京时间当日截至 23:19 无新增公开主帖或回复，无法由此估算单次社区写入成本或失败率。

- 在 `downloadPage/` 执行 `pnpm check`。它先用 [Worker 配置](../downloadPage/tsconfig.worker.json)检查严格 TypeScript 和 Cloudflare 绑定，再检查网页。单查后端可用 `pnpm check:worker`。构建命令 `pnpm build` 将 TS 入口打包为 `dist/_worker.js`，不执行部署。
- `pnpm test:worker` 用 Miniflare 和本地 D1/R2 验证鉴权、并发、事务、代理和下载。测试直接导入可擦除类型的 TS 源码，本次使用 Node 26.13.1。变更旧接口时增加 [`pnpm test:compat`](../scripts/community/README.md)，需本地 Git 含 `22e5d05`。
- TS 迁移本身没有新增 SQL 或调整社区开关。当前后端仍需 0015 至 0017，回退时遵循上面的数据保护顺序。
- Worker 额外检查数组和字典索引、可选字段及未使用的声明。维护时保留这些检查，按查询语义区分空结果与异常。
- Wiki 冷却记录损坏时先保留可读的期限并至少冷却 30 秒，按读取时的原值有条件地修复，避免覆盖并发写入。到期后仍只允许一次恢复探测。单条崩溃堆栈损坏时后台返回该条的空帧列表，保留其他报告和总数。
- 维护调用不会自动调度；部署后定期使用管理凭据调用 `/api/admin/maintenance`。
  每次批量扫描最多 100 个 R2 对象、回收最多 100 个失去引用的过期对象；旧对象的登记与扫描游标同批提交。对象标记为 `deleting` 后才删除 R2，失败可继续清理。
  仍被引用的头像一律保留，包括保存在旧档案中的编码路径或不同站点域名下的完整链接。新保存的头像继续使用本站相对路径。
  头像与数据库维护独立执行，失败时响应的 `steps` 可区分哪一部分需要重试。
  每次最多清理限流记录（24 小时）、幂等记录（7 天）、已读通知（读后 90 天）各 1,000 条，并将最多 500 条过期安装日记录汇总后删除。普通统计上报也会小批量归档；清理积压时可重复维护，不会重复增加历史总数。

## 公开代理与下载

Wiki API、平衡数据和文件下载在 Vite 与 Pages 中共用 `downloadPage/src/api/proxy.ts` 的上游规则；Vite 只负责把本地 HTTP 请求与流转换成 Web `Request`／`Response`。Vite 不模拟用户 API、D1 或 R2 APK；发布时的 Worker 打包与静态文件复制见[站点构建](release-version-checklist.md#site-build)。

- APK 接口支持 GET/HEAD、单范围与 suffix Range、If-Range、ETag/304 和 416；HEAD 返回完整大小。
- [匿名 Wiki 元数据与媒体代理](../downloadPage/src/api/wikiUpstreamGate.ts)共享 D1 `maintenance_state` 中的 `wiki_upstream:<host>` 状态，无需新迁移。BWiki 与媒体 CDN 分别冷却；上游 `403`、`429`、`503`、`567` 或 Wiki 接口限流会暂停回源，优先遵守上游 `Retry-After`。缺省为 5 分钟（访问拦截）、1 分钟（限频）或 30 秒（服务不可用）。冷却到期仅一条请求可作为恢复探测；并发请求返回 `wiki_upstream_busy`，失败的探测延后再试，晚到的成功不能清除新的冷却。健康时仍由浏览器调度器控制搜索请求节奏。
- 媒体探测返回 `404`、`410` 时结束主机冷却，并保持该文件的原状态码。使用 `enable_request_signal` 将客户端取消传至 Worker；探测收到取消信号时释放槽位，不延长冷却。共享状态读取失败时，已有的公开缓存仍可读；未命中返回带 `Retry-After` 的明确 `503`，不在状态未知时回源。
- 公开缓存只收录白名单内校验通过、无需继续翻页的资料。普通读取回退时以 `X-Wiki-Cache: stale` 标明，旧内容不续期。显式刷新跳过边缘读取；允许回源时把 `Cache-Control: no-cache` 传给上游，冷却期间仍遵守共享限制。台词缓存接口只读取已通过校验的已有章节，未命中不回源。

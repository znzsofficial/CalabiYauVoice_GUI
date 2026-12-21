# Android WebView、Cookie 与文件选择

本页维护浏览器宿主、Wiki 登录与原生账号写入。自定义档案、留言与通知见[用户系统](user-system-backend.md)，设备验证见[清单](device-acceptance.md)。

## 登录入口与原生导航

- Android 侧栏登录直接在应用内打开 B 站官方 Passport，默认使用临时桌面浏览器配置。顶栏可切换手机版或「Wiki 原入口」，后者仍提示点击网页右上角的**通知按钮**。切换方式会重新加载页面，登录状态共用，普通浏览偏好保持不变。
- 顶栏勾选当前登录方式，重复选择只关闭菜单。空间不足时「返回 Wiki」显示为主页图标，保留读屏标签。浏览器标识和视口使用同一份模式配置，Wiki 样式仅注入 wiki.biligame.com。
- 登录视图屏蔽外部应用跳转和下载。B 站首页回跳或手动「返回 Wiki」只负责载入 BWiki，成功以 WikiAccountState 核实当前会话的 userinfo 为准。未确认时保留页面，不用跳转域名或 Cookie 存在与否判定成功。
- Hub完整导航可把已支持的文章转到原生路由，但不改WebView内部策略。原文按钮、带锚点/编辑/旧版本的URL、未知页面继续原地址；见[导航分流](native-mechanics-pages.md#完整导航的原生分流)。
- 「游戏延伸 → 实用指南 → Wiki 客户端」打开 Wiki 的 `WIKI APP` 原文。跨平台项目和下载链接随原文更新；本应用的版本与更新入口仍使用自己的发布清单。

## Cookie 会话边界

- `CookieSessionGuard` 的版本号同时用于请求票据、侧栏、社区和通知。即使 A → B → A 在一次 UI 调度内完成，也必须废弃旧回执。同一账号在后台返回后可恢复收藏位置，切换过会话则重新定位。
- 社区明确返回 401 时只撤销对应版本的侧栏身份，避免旧登录结果让重新登录页自动退出。实名编辑者可重新登录或明确选择访客身份；断网时仍显示重试。身份核验恢复后，只有同一页面未收到 HTTP 响应的首屏读取会自动补读，翻页、限流和写入不自动重放。

- 侧栏首次读取等待 WebView 预热结束，失败或等待超时仍可继续。回到前台、网页完成或关闭、原生响应写入和退出登录时重新读取会话。仅在登录页处于 RESUMED 时每 500ms 补查一次，覆盖脚本写入 Cookie 但没有整页跳转的情况。
- `WikiCookieSession` 只向订阅方发布变化序号。侧栏、社区身份和消息共用变化信号，仍分别按各自的接口核验身份。临时失败按重试截止时间唤醒，明确拒绝登录的社区请求不会自行重放。恢复前台遇到未完成的写入时，同一账号等待回执，切号立即撤销旧身份。

- `CookieSessionGuard` 的票据绑定请求 Cookie 与会话 revision。回写前读取 CookieManager 的当前内容，
  不使用 500ms memo 作授权判断；切号或退出后的旧响应不得覆盖当前 Cookie。
- `WikiAuthHelper` 的原生回写在同一锁内完成检查和发布；`httpGetWithCookies` 与投票回写都携带请求开始时的票据。
  不携带登录 Cookie 的公共 GET 不再把响应 Cookie 写进浏览器登录存储。
- 设置页退出前会说明清除范围。确认后 `clearLoginCookies()` 废止请求票据，清空 Cookie 短时缓存和 CSRF 缓存，清理期间禁止旧身份写入或重复清除。等 [CookieManager.removeAllCookies](https://developer.android.com/reference/android/webkit/CookieManager) 回调后再刷新磁盘并复查 Cookie。若无法确认清空，在设置中提供重试。社区草稿和下载不受影响。
- 退出影响应用内浏览器的所有站点。按 URL 读取的 Cookie 无法覆盖所有域与路径。[WebStorageCompat 按站点清理](https://developer.android.com/reference/androidx/webkit/WebStorageCompat) 依赖 WebView 功能支持，还会删除整个站点的脚本存储和网络缓存，超出了退出登录的范围。
- 侧栏和社区各自使用 `IdentityRetry` 管理身份核验。匿名结果和明确拒绝不设定时重试。新的 Cookie 或主动登录可重新核验。临时失败从 20 秒起逐次翻倍，常规退避最多 320 秒。仅传输失败和超时可在重连时提前唤醒。限流尊重 `Retry-After`，无有效值时 429 默认等待 60 秒，403、567 或网关 HTML 默认等待 300 秒。
- CSRF 缓存按 API 地址 + **完整 Cookie 的 SHA-256** 分区，不再使用 String.hashCode；
  获取令牌期间会话变化时不缓存或继续复用旧票据的结果，需要用户重新确认后重试。
- UI 的 `hasWikiLoginCookie` 只是提示；服务端鉴权才是写入权限依据。
  退出只清理本机会话，已发往服务器的请求仍可能生效。

## Wiki 身份解析与重试

- `WikiUserApi.decodeWikiQueryPayload` 拒绝 MediaWiki error、无 query 和无效 JSON；当前身份还必须存在 userinfo。
  不能把 maxlag 等错误变成 Success(null)，也不能把贡献/监视列表的接口错误当成空结果。
- `WikiAccountState` 对失败、null 身份及匿名身份使用 20 秒重试间隔，Cookie 不变时也可恢复；
  仍以 Cookie + revision 防止旧账号结果覆盖新账号，不移除此保护。

## Wiki 写入与投票

投票与[生化卡组](wiki-cards.md#编辑与提交)绑定操作开始时的会话，在新请求前检查账号和取消状态。

- 投票不再用完整 Cookie 头判断是否换人。进入时读取 MediaWiki `userinfo`；读取选票、申请 CSRF 和每次提交均使用新取的传输票据，并向 Wiki 声明 `assert=user` 与核实过的 `assertuser`。同一哔哩哔哩登录下普通 Cookie 变化、Wiki 会话续期或 Cookie 顺序变化不应让投票页失效。切号、退出或登录凭据替换会废止旧投票操作。响应的 Set-Cookie 仍只能通过原传输票据回写，投票不复用通用 CSRF 缓存、不自动重投。

`VotingScreenState` 管理配置、登录读取、选中项、显式提交及提交后的状态同步：

- 游客只读配置；提交期间阻止第二次提交和刷新覆盖写入状态。
- 每项投票写入只发一次，不自动重试。发出前验证失败保留勾选，不用刷新覆盖草稿。已尝试写入时，按同一账号、同一投票和候选项 ID 回读核对本人选项与参与状态，不依赖 HTTP 状态码或全站票数。回读不完整不能视为撤票成功；选项生效但参与状态未同步时，手动提交只补尚未生效的操作。
- 写入成功但刷新失败，保留已提交选择对应的乐观状态并准确提示，不谎称写入失败后自动补发。
- 取消继续传播，finally 释放 busy。纯选择比较／票数映射在 `VoteSelection.kt`，不再藏在屏幕文件中供状态层反向依赖。

## 导航策略

- `WikiNavigationPolicy` 是初始地址、原生加载、主链接、弹窗、POST 主文档检查和提交前来源检查的共同入口。
  显式黑名单先于允许域名后缀，包括被拦截域名的子域和尾点写法。
- `documentUrl` 可以把 intent 的安全 fallback 解析成 HTTPS 地址；`mayLoadDocument` 只允许实际的 HTTPS 文档 URL。
  不能因为 fallback 合法，就直接允许 WebView 加载原始 intent URL。
- opaque `intent:scan/...` 及 Android 合法的 `intent:#Intent;...;end` 不使用 Android Uri.getQueryParameter。
  解析失败/非法 fallback 失败关闭；外部 Intent 不沿用来源传入的任意 component、flags 或 extras。
- `shouldOverrideUrlLoading` 不处理 POST，因此主框架请求还有 shouldInterceptRequest 校验；
  页面开始加载时再校验最终文档来源。不将被拦截的 POST 自动改成 GET 重新提交，界面提示用户返回 Wiki 或明确打开系统浏览器。
- 子框架不应自动把父页面导航到 iframe 地址；原生错误/恢复使用的 about:blank 只在内部路径放行。
- **这不是网络防火墙**：合法第三方登录子资源仍可联网，WebView 的请求拦截也不能提供完整重定向链审计。
  不应宣称它阻断了 WebView 的全部外站网络请求；真实登录跳转、验证码和跨站表单仍需设备回归。

## 网页加载失败与重试

- `WikiWebViewScreen` 负责界面和返回动作，`WikiWebViewHost` 管理实例替换、渲染进程退出与销毁；`WikiWebPageView` 和 `WikiWebDocumentClient` 管理本次主文档、已显示历史与回调。`WikiWebChromeClient` 的弹窗、`WikiWebFileChooser` 的待交付结果、`WikiWebDownloadHost` 的下载各自校验所有者。渲染恢复沿用失败状态，只有确认可重载的地址才能用于恢复。

- 当前 WebView 的允许地址若在主文档加载时触发可处理的 `onReceivedError`，立即隐藏原生错误文档。应用内按断网、代理连接／认证、DNS、超时、安全连接、循环跳转和连接失败显示不同提示；不明原因用「网页暂时无法打开」。
- GET 失败时，错误页和工具栏都可重试失败地址。正常网页提交可见后才结束错误提示；中途停止会回到仍可操作的错误状态。POST 等失败时提供「返回原页面」：使用已显示过的历史项，同 URL 自提交按历史位置区分，并跳过内部空白页。无可用历史时返回 Wiki 首页。保持 WebView 默认不重发，应用不改写请求方法或自动重提。
- 正文已经可见时停止加载子资源，保留正文及同文档章节历史。即使前一页已显示、资源仍在加载，新的表单请求也必须等待本次正文真正可见才能登记历史。顶栏与底栏共用外部打开、分享和文字缩放菜单。
- 「查看错误详情」和「复制错误信息」只使用域名、WebView 数字错误码和可识别的 Chromium 错误码，不显示完整地址或原始错误描述。
- 不用少数错误码作为白名单：Chromium 会把 `net::ERR_PROXY_CONNECTION_FAILED` 映射为 `ERROR_PROXY_AUTHENTICATION`。子资源失败、导航取消和 Safe Browsing 不触发网络错误覆盖层；服务端 HTTP 响应保持原有显示方式。

## 实例与弹窗所有权

- 2.2.1中，`WikiWebViewLifetime`将宿主RESUMED状态同步到主实例及弹窗；后台新建的窗口也立即取得正确暂停状态。宿主恢复后调用各实例onResume，观察器在退出时移除。
- 不在任意单页使用全局pauseTimers，避免影响其它窗口；onPause并不保证JavaScript全部暂停。后台耗电、网页视频和登录表现须设备验证。

- `WikiWebViewLifetime` 管理当前主实例和临时窗口，拒绝旧实例的导航、标题、进度、下载与渲染恢复回调。
  AndroidView.onRelease 与页面销毁均释放所有权，释放操作幂等。
- 临时 WebView 最多 4 个，每个有 30 秒超时；导航接管、window.close、渲染退出、父实例释放或页面退出都会回收。
  定时器使用主 Handler，不使用未 attach 的临时 View.postDelayed；关闭时取消定时器。
- resultMsg/transport 校验在创建临时实例之前执行。临时窗口只做链接接管，不能把不可重建的 POST 请求偷偷改成父页面 GET；
  不支持的弹窗表单操作明确提示在当前页或系统浏览器完成。
- 渲染恢复及初始 URL 替换时，新实例创建参数和 update 都应用当前文字缩放，不回落到与 UI 不一致的 100%。
- 排查渲染退出告警时，先检查对应主窗口或弹窗的匿名 `WebViewClient` 是否覆写 `onRenderProcessGone`；不能仅凭 Lint 告警断定缺少回调。

## 文件选择归属

- `WikiFileChooserState` 一次只允许一个系统选择器；新请求不能替换尚未返回的旧请求。
- 每个请求绑定原 WebView。换文档、网络失败、来源拦截、实例恢复/释放都会先取消旧 callback。
  取消后保留 pending 墓碑，直到旧系统选择结果到达，不能把它转交给新页面。
- pending 标志用 rememberSaveable 保存。重建后先消化旧 ActivityResult，再允许新选择；旧原生 callback 不跨重建恢复。
- 启动失败只清除匹配的 request ID；dispose/重复回调不会二次交付结果。单选结果最多向网页返回一个 URI。

## 回归入口与限制

- `CookieSessionGuardTest`：切号、退出、相同 Cookie 再出现、SHA-256 分区。
- `WikiUserApiContractTest` / `WikiAccountStateTest`：真实 error 结构、匿名与登录身份、20 秒重试。
- `WikiNavigationPolicyTest`：黑名单优先、伪后缀、opaque intent、fallback 解码、直接文档与 intent 的区别。
- `WikiWebLoadStateTest` / `WikiWebLoadErrorTest`：错误后停止与迟到回调、GET 重试、表单返回路径、同文档锚点、错误分类和诊断脱敏。
- `WikiFileChooserStateTest`：重叠请求、同实例换页、渲染恢复、重建墓碑、启动失败及 dispose。
- `WikiWebViewLifetimeTest`：父子释放、迟到实例、渲染退出、定时器清理和窗口数量上限。

历史故障、外部回环 HTTP 结果及适用范围见 [2.1.21 发布记录](releases/2.1.21.md)。

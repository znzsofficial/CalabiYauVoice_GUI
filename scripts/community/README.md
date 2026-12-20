# 社区本地联合验收

这套工具只在本机使用。默认直接启动 `MessageBoardScreen`，也可用 `--full` 从完整主页和抽屉进入。两种模式都直接请求社区帖子。回环地址上的模拟 Cookie 只用于本地 Wiki 用户信息，Worker 的身份解析、写入验证、通知和后台权限检查照常执行。

## 服务端

仅需核对旧版协议时，在 `downloadPage/` 运行 `pnpm test:compat`。工具从本地 Git 的 `22e5d05` 加载整套旧版 JavaScript 模块，以 0014 数据库为基线。在当前 TypeScript 后端和 0017 分别关闭、打开社区，重放 33 个请求，比较 HTTP 状态、Content-Type、Cache-Control 和 JSON。创建、更新时间在验证为正整数后归一化。

覆盖登录过期、会话、按名称及 Wiki ID 获取档案、访客发言、发帖重试与幂等键冲突、回复、已读回执、点赞切换及重复设置、非法分页、越权删除、匿名统计和崩溃报告重试。无需启动模拟器，不依赖远端 Git。使用本地合成数据，不发真实统计或崩溃报告。

在 `downloadPage/` 安装过项目依赖后运行以下命令。保留第二个命令的进程，结束时按 Ctrl+C。

```powershell
node tests/community-acceptance.mjs --rehearse
node tests/community-acceptance.mjs
```

需要翻页时可给启动命令加 `--pages`，在当前版本的本地库预置 23 条时间相同的示例主帖，便于核对跨页顺序。切号、发言和互动仍通过正常接口。

用 `--deep` 代替 `--pages` 可预置 Alice 的 90 条发言、收藏和 Bob 送出的赞。三类记录每页 20 条，第四页为 Track 030 至 Track 011。打开深页讨论后返回，检查同一条记录的位置。取消收藏再返回时，已移除的记录应消失，保留附近位置。首屏和历史恢复分别核对，避免把第一屏缓存当作返回结果。

演练在临时目录创建三份独立数据，分别为 0014 快照、应用 0015 至 0017 的副本、从原快照恢复的副本。默认服务独立使用本机 Miniflare，不读取生产数据库或 Wrangler 凭据。当前和旧版 Worker 各有自己的测试库。旧版源码从本地 Git 提交 `22e5d05` 读取。

只把设备端口 18796 转发给测试服务。18797 留在主机，`GET /state` 可查看少量验收行。控制示例每次只修改传入字段。

```powershell
$control = 'http://127.0.0.1:18797/control'
Invoke-RestMethod $control -Method Post -ContentType application/json -Body '{"mode":"legacy"}'
Invoke-RestMethod $control -Method Post -ContentType application/json -Body '{"mode":"enabled","expired":null,"offline":false}'
Invoke-RestMethod $control -Method Post -ContentType application/json -Body '{"delayNext":{"path":"/api/user/community/preferences","ms":2500}}'
Invoke-RestMethod $control -Method Post -ContentType application/json -Body '{"dropNext":"/api/user/community/posts"}'
```

`disabled` 使用已迁移的新 Worker 并关闭入口。设 `expired` 为 `Alice` 或 `Bob` 模拟会话失效，设 `offline` 为 true 模拟断连。`dropNext` 在写入完成后断开响应，适合验证幂等重试。后台仅用 `http://127.0.0.1:18796/admin` 与脚本内测试口令。

## Android

普通模式和 `--full` 使用当前工作树。`--legacy` 使用 `22e5d05` 的 2.6.0 源码与 `3c79121` 中的验收入口和账号适配文件，避免依赖后续的社区包名和会话 API。需要两个提交都在本地历史中。跨版验收先安装旧包并写入未发送草稿，再用 `adb install -r` 覆盖安装新版验收包。


在仓库根目录运行，使用新的仓库外目录，环境变量 `ANDROID_HOME` 指向已有 SDK。工具复制构建所需的工作树文件，不带入根目录的签名配置。仅副本使用独立包名和固定回环地址，不能用作发布工程。源码删除或切换分支时使用新目录，以免旧文件残留。

```powershell
$out = 'D:\CalabiYauVoice-verify-1212\community-local\full'
python scripts/community/prepare.py --full $out
Push-Location $out
.\gradlew.bat :androidApp:assembleDebug
Pop-Location
$serial = 'emulator-5580'  # 先用 adb devices 核对只读测试实例
adb -s $serial shell cmd connectivity airplane-mode enable
adb -s $serial shell svc wifi disable
adb -s $serial shell svc data disable
adb -s $serial reverse tcp:18796 tcp:18796
adb -s $serial install -r "$out\androidApp\build\outputs\apk\debug\androidApp-debug.apk"
$app = 'com.nekolaska.calabiyau.acceptance'
$activity = "$app/com.nekolaska.calabiyau.MainActivity"
adb -s $serial shell am start -n $activity --es actor Alice --es theme light
adb -s $serial shell am start -n $activity --es actor Bob
adb -s $serial shell am start -n $activity --es actor guest
```

仅在断开外网的只读模拟器测试，全程保持飞行模式并关闭 Wi-Fi，使用 adb reverse 访问本地服务。完整入口保留主应用导航，在副本中关闭匿名统计、跳过本次自动检查更新，并将账号验证指向本机；无网络时首页资源可能无法加载。省略 `--full` 可直接进入社区，直达模式支持冷启动参数 `light`、`dark`、`amoled`。用 `python scripts/community/prepare.py --legacy <另一个新目录>` 可构建 2.6.0 留言板。两份副本使用同一个验收包名和本地调试签名，可以用 `install -r` 检查旧稿保留。正式签名升级仍需单独验证。

结束时移除该设备的反向转发并关掉自己启动的只读模拟器。模拟器镜像、本地快照和正式包均无需删除。

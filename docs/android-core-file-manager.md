# Android 文件管理、素材工具与应用更新

本页处理本机文件和系统安装任务。资源的查找、队列与文件校验见[资源下载](resource-download-implementation.md)；Wiki 离线资料见[缓存与网络](android-wiki-network.md#缓存与网络)。

## 文件管理

- `feature/tools/FileManagerState.kt` 管理目录请求、快照、选择、确认与提交状态；`FileManagerEffects.kt` 接入生命周期、IO 与回调；`FileManagerOperations.kt` 执行操作并复用 `FileManagerFileSystem.kt` 的文件系统校验。入口与展示在 `FileManagerScreen.kt` 和 `FileManagerComponents.kt`。
  `AndroidFileTools.isAndroidFileLink` 用原生 lstat 判断链接；JVM 测试注入对应的本机链接判断。
- 重命名只接受单个文件名，拒绝空名、`.`、`..`、斜线和控制字符；确认原文件/父目录/目标均在允许范围内，且不覆盖已有目标。
- 路径访问与修改使用 canonical 边界检查；字符串前缀只用于已验证路径的界面显示，不是访问控制。
- 删除只在管理根目录下执行，禁止删除根本身；递归时不跟随目录链接。
  不使用 chmod、shell rm 或权限绕过兜底，权限不足如实报错；部分失败也必须刷新列表。
- 文件选择模式不显示破坏性的管理操作。单选/多选限制同时覆盖点击、长按、全选和最终确认；
  只能确认存在、属于根目录内的普通文件，不能回调空列表或把目录计入所选文件。
- 目录选择栏独立于列表内容：空目录仍可确认；文件夹为空时也保留系统选择器入口。
  加载中、读取错误、提交中和目录快照不匹配时禁止确认。
- 根目录/子目录不存在或 listFiles 失败显示读取错误，不作为空目录，也不在浏览时悄悄重建被删除的子目录。
- 手动刷新和 ON_RESUME 都重新读取；外部新增、改名、删除可更新快照，并剔除已失效选择。
  每次读取使用独立请求，即使返回同一路径也丢弃旧请求的成功或失败。确认绑定当时的完整目标集合，刷新时任一目标消失，或类型、大小、修改时间、子项数、链接状态或规范路径变化，都撤销确认。执行前再核对条目；这些属性无法区分所有同名替换，也无法消除校验与实际写入之间的竞态。
- 重命名、列表读取、APK 信息读取、文件夹计数、大小/时间等元数据读取在 IO 执行。
  行组件使用已加载的元数据，不在重组中反复 listFiles。

### 空间统计与画廊

- 设置的「存储空间」在后台一次遍历下载树，同时求总大小、文件数和直属子目录用量。允许所选根目录本身为系统路径别名，但不跟随下层符号链接；离页取消后不继续统计后续条目。
- 根目录列举成功且确实为空时显示 `0 B · 0 个文件`；目录不存在或无法列举时显示「无法读取下载目录」。子目录列举失败或条目属性读取失败时保留已统计的文件数与字节数，标明统计不完整；受影响的子目录也标注已知用量或「用量未知」。主动跳过的链接和特殊文件不计为失败。
- 统计不完整时可直接重试；总览区分已统计用量和未知用量，隐藏需要完整分母的占比图，缓存明细仍可查看。
- 设置页将壁纸保存到可写的公共图片目录时，先写同目录、同扩展名的隐藏暂存文件，成功后原子替换；失败或取消保留原文件。保存提示跟随发起保存的壁纸，不复用于新壁纸。
- 两个图片画廊入口共用 `managedGalleryFiles`，既检查图片扩展名也排除目录。
- 文件画廊使用独立圆角弹窗和系统遮罩，保留弹窗内的分享反馈。全局沉浸式看图的黑色背景只用于全屏预览。
- 每次目录读取立即开始，超过 150 ms 才显示读取提示和骨架。切换目录或完成读取即取消本次提示，不延迟空态、错误或列表结果。

回归：`FileManagerStateTest` 覆盖请求、选择与确认失效，`FileManagerFileSystemTest` 覆盖路径、重命名、空目录、读取失败及符号链接。

## 文件与字幕操作

字幕导入仅在读到有效时间轴后替换编辑稿。ASS／SSA 允许从零开始，结束时间必须晚于开始时间；跳过坏行，无有效片段时保留原稿。删除最后一条字幕仍可撤销。导出偏移必须是有效整数，时间轴主按钮按当前格式打开导出确认，箭头只切换格式。

- 素材工具按编辑会话、预览、处理和[文件发布](#素材工具输出)分工。首页只持有默认目录和最近一次导出结果。每个工具页持有独立的 [任务入口](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ToolJobDsl.kt)，在点击时接收一次操作，忙碌期间不排队重放。`launchToolTask` 用于导入、编辑和切换历史；`launchToolJob` 只负责导出。`withToolIo` 把取消传到同步读写和编解码循环，预览单独随输入取消。
- 图片：[ImageEditSession](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageEditSession.kt) 管理各操作独立的选图、顺序和参数。取消选择保留原稿；重选同名素材也是新的一批，旧任务只能清理自己提交的那一批。页面重建只恢复轻量选项。预览和导出共用[裁剪和九宫格坐标换算](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageCropGeometry.kt)，九宫格只在图片实际显示范围内画线，不能整除的像素按整数边界分配；[ImageExporter](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ImageExport.kt) 接收点击时的参数、顺序和裁剪快照。
- 音频：[AudioToolsController](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioToolsController.kt) 协调导入、[编辑操作](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioProcessing.kt)和导出。[历史控制器](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioHistoryController.kt)在新副本回读成功后才改变当前版本、裁掉重做分支；解码失败保留原编辑内容。[播放与频谱](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioPreviewController.kt)只接收当前版本最近一次重绘，退出时仅停止本页持有的播放。

## 素材工具输出

编辑会话只借用用户选中的文件。文件和系统选择器 URI 共用 [PickedInput](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ToolFiles.kt)。工具目录名与文件后缀独立于界面语言，首页打开、分享或扫描媒体库均以实际发布路径为准。

- [ToolOutputBatch](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/ToolOutputTransaction.kt) 在目标目录暂存，编码全部成功才逐个占用新名称、用 `Os.rename` 发布。遇到同名文件自动加后缀；组内发布失败或检查到取消时回滚本组新文件。资源下载可按清单替换已知损坏文件，两种策略不可互换。
- 九宫格每张源图一组，GIF 拆帧每个源 GIF 一组。不同源文件独立提交。GIF 合成仅在 `finish` 成功后发布；隐私清理先处理私有副本。图片解码和输出先检查像素预算，拼图逐张绘制，极端宽高比 GIF 直接绘制到目标画布。预算是工程限额，不是真机峰值测量。
- 音频导入与处理使用[独立工作目录](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/tools/AudioWorkspace.kt)，结束、失败或取消后释放。历史副本归当前会话所有，按 24 步、256 MiB 裁剪并保留当前版本。只有显式导出才写入 `音频工具/导出音频`；编辑版文件名取原始素材主名和本次操作后缀，历史节点的临时名不参与命名。

定向回归见[工具测试](../androidApp/src/test/kotlin/com/nekolaska/calabiyau/feature/tools/)，实机条件见[设备清单](device-acceptance.md)。

## 更新提醒与安装

- `UpdateCheckSession` 统一处理启动和设置页的结果。成功检查后 24 小时内不重复启动检查；失败保留上次成功时间。启动与手动检查重叠时沿用同一请求，手动操作接管结果。
- `UpdateReminder` 按 `versionCode` 识别版本，旧清单缺少有效编号时用版本名。「一周后提醒」及常规关闭从关闭时起推迟同版本的自动提示；「跳过此版本」持续抑制该版本的自动提示。新版本在下次成功检查时可提示。设置页随时可手动检查，再次关闭已跳过的版本仍保留跳过选择。提醒记录与下载任务、安装标记分开保存。

`UpdateCheckSession` 由 Activity 的 ViewModel 持有。设置页接管检查后，即使玩家放弃手动操作，先前的启动结果也不会重复弹出。配置重建保留当前提示，进程结束后重新检查。`UpdateDialogContent.kt` 负责显示，`UpdateAvailableDialog.kt` 按版本和 URL 向系统 DownloadManager 核对已有任务。连续点安装只写一次记录并打开一次安装器；取消返回后可重试。

下载、重试或安装与浏览器入口同排，提醒选择另排。浏览器按钮有长按提示和读屏名称。下载期间显示进度与取消操作，暂停或失败的原因紧邻操作区。正文过长时单独滚动；横屏等高度不足的窗口改为整体滚动。用 `SettingsLayoutPreviews.kt` 的五种更新状态检查布局。

- 更新 APK 保存在应用私有外部目录。安装前将目标 versionCode、版本名和 APK 路径同步写入 SharedPreferences；下次启动由 PackageManager 确认已安装版本达到目标，且 DownloadManager 能排除该路径仍在下载时，才清理记录中的 APK 并移除对应任务记录。
  已达到安装版本时，无效或不归应用拥有的路径只丢弃安装记录；清理只消费自己读取的记录，不能抹掉并发登记的新安装任务。
  启动时还迁移清理旧版本遗留的 app-owned updater APK：必须满足文件名、APK 包名和 archive versionCode 均匹配；活跃下载、未来版本、外部/嵌套路径、非 updater 文件、其他包 APK，以及 DownloadManager 状态未知时保留。
  未安装（包括取消或安装失败）时保留 APK 以便重试。外部私有目录不可用时不再把内部 `filesDir` 错传给 DownloadManager。

回归：`UpdateCheckSessionTest` 检查提醒与手动接管，`UpdateDownloadOwnerTest` 检查下载任务归属，`UpdateApkCleanupTest` 检查清理条件。实际升级见[设备验收](device-acceptance.md#弱网浏览器与系统更新)。生成安装包和发布清单见[发布流程](release-version-checklist.md)。

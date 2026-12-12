# 桌面端实现说明

`desktopApp/` 是 Windows 客户端。窗口、系统对话框和本地媒体处理留在桌面模块；Wiki 查询、分类归并、下载完整性、立绘解析和部分媒体算法复用 `shared/`。正式网页工具有自己的[维护入口](../downloadPage/README.md)。

## 启动与窗口

- [`Main.kt`](../desktopApp/src/main/kotlin/Main.kt) 先给共享立绘仓库注入桌面查询，再创建主窗口。`NewDownloaderContent` 负责主界面与子窗口入口；[`MainViewModel`](../desktopApp/src/main/kotlin/viewmodel/MainViewModel.kt) 通过 `StateFlow` 暴露搜索、选择、下载及进度，并在初始化时发起默认搜索。
- [`AppState`](../desktopApp/src/main/kotlin/AppStore.kt) 跨窗口共享明暗主题和窗口背景设置。主窗口和大部分 [`StyledWindow`](../desktopApp/src/main/kotlin/ui/components/StyledWindow.kt) 子窗口使用 [`WindowsWindowFrame`](../desktopApp/src/main/kotlin/ui/components/WindowsWindowFrame.kt) 绘制标题栏。[`ComposeWindowProcedure`](../desktopApp/src/main/kotlin/jna/windows/ComposeWindowProcedure.kt) 与 [`SkiaLayerWindowProcedure`](../desktopApp/src/main/kotlin/jna/windows/SkiaLayerWindowProcedure.kt) 负责原生窗口消息；[`LayoutHitTestOwner`](../desktopApp/src/main/kotlin/jna/windows/LayoutHitTestOwner.kt) 区分标题栏空白和 Compose 控件。改动此处时检查拖拽、边缘缩放、系统菜单和 Windows 11 Snap Layout。
- 台词、平衡数据、Wiki 浏览器、创作者中心和素材工具均由主界面打开独立子窗口；关窗释放局部状态和所属任务。图片大图使用单独的 `ImagePreviewDialog`。窗口关闭时恢复其原生窗口过程，主窗口关闭结束应用；全局账号、图片缓存和播放器归进程所有。

## 搜索、台词与下载

处理顺序：主界面事件 → `MainViewModel` → [桌面 `WikiEngine`](../desktopApp/src/main/kotlin/data/WikiEngine.kt) → [共享 `WikiEngineCore`](../shared/src/commonMain/kotlin/data/WikiEngineCore.kt)。

- **关键词和分类**：文件关键词搜索合并前缀与全文结果；分类下载从角色组的全部分类种子展开。同一窗口的新搜索、模式或分类使旧请求不能再更新界面。只有成功的空结果显示为空；错误归属原请求，可在原处重试。
- **按文件名**：输入完整文件名批量查找，保留不同输入名指向同一 URL 的别名。重查时仅对未查完的项保留上次命中与勾选。分页、文件标识与命名规则见[双端资源下载](resource-download-implementation.md)。
- **预览和台词**：分类文件窗口由 [`FileSelectionDialog`](../desktopApp/src/main/kotlin/ui/components/FileSelectionDialog.kt) 管理；[`NativeVoiceWindow`](../desktopApp/src/main/kotlin/ui/screens/NativeVoiceWindow.kt) 复用共享台词查询，支持按章节定位、试听和导出 TXT。最近一次点击取得播放权；换查询或关窗只停止所属试听。立绘解析沿用共享 `PortraitRepository` / `PortraitLogic`。
- **请求边界**：搜索和分类等公共元数据使用无 Cookie 的共享请求策略。登录、写入与文件流使用各自的调用入口，平衡数据独立查询官网。具体缓存、限流与重试场景见[共享请求交接](handoffs/2026-12-05-native-request-search.md#请求策略公共元数据与文件传输分开)。

### 任务取消与文件完整性

- 主按钮、菜单和快捷键共用下载校验；开始时快照选项、选中文件和保存目录。主按钮或 Esc 可取消活动任务。取消后等待本批和清单收尾，再允许启动新任务。单项失败时继续处理其余可用文件，下载区显示实际数量和失败明细。
- 桌面端在下载目录使用 `.calabiyau-downloads.tsv` 保持资源名归属，并用长度与 SHA-256 核对本地已有文件。只有指纹匹配的完整文件才跳过；原子发布失败保留现有文件，已完成项可以在下一次发起同一下载时复用。清单字段、旧记录迁移及同名处理统一见[清单与完整性](resource-download-implementation.md#清单与完整性)。跨进程任务恢复提示由 Android 单独实现。
- WAV 转换与合并先写暂存结果；成功发布后，才按用户选择删除源文件。取消或失败可用保留的原件重试。共享下载与转换是两个提交环节，下载成功的文件不因后处理取消而消失。

## 登录与本地状态

- [`WikiCookieManager`](../desktopApp/src/main/kotlin/data/WikiCookieManager.kt) 规范化用户从浏览器导入的 Cookie，经 `WikiUserApi` 核对身份；Cookie 和当前账号仅存在进程内。档案编辑固定原账号，切号后作废旧窗口的提交资格，详见[后端客户端契约](user-system-backend.md#7-客户端契约要点)。
- [`AppPrefs`](../desktopApp/src/main/kotlin/util/AppPrefs.kt) 将保存目录、提示选项和最近的用户查询写入 `%APPDATA%\CalabiYauVoice\prefs.json`。窗口位置、主题、背景效果及当前搜索选择为运行时状态。

## 媒体与系统集成

- 图片预览加载失败可原位重试。滚轮以鼠标位置为中心缩放，静图和 GIF 的平移按图片等比适配后的实际宽高限位，窗口改变大小时重新约束偏移。缩回原比例或双击时恢复居中。切换图片地址会重置重试和菜单状态。

- [`AudioPlayerManager`](../desktopApp/src/main/kotlin/ui/components/AudioPlayerManager.kt) 是单实例播放器。音频按流解码，必要时降混；停止时撤销网络、关闭流与音频线路。批量 WAV 转换走 [`AudioConverter`](../desktopApp/src/main/kotlin/util/AudioConverter.kt)，部分本地媒体操作的取消要等当前阻塞调用返回。
- [`NativeFlacDecoder`](../desktopApp/src/main/kotlin/jna/flac/NativeFlacDecoder.kt) 使用 Windows x64 `libFLAC.dll`，加载前校验指纹。排查 Release 包时先核对 `appResources/windows-x64` 是否随包复制；开发时可查看 `calabiyau.libflac.path` 指定的路径。
- [`AssetToolsWindow`](../desktopApp/src/main/kotlin/ui/screens/AssetToolsWindow.kt) 集中图片、GIF、字幕、PCM 编辑和频谱工具。GIF 预览按预算决定动画或静态首帧，GIF 导出逐帧处理后原子发布。音频与频谱算法优先复用 `shared`；文件选择、拖放、打开目录和剪贴板由桌面模块衔接系统。

## 构建与验证

从项目根目录运行：

```powershell
.\gradlew.bat :desktopApp:run
.\gradlew.bat :desktopApp:test
```

- [`desktopApp/build.gradle.kts`](../desktopApp/build.gradle.kts) 是包版本、Windows MSI／EXE 格式、升级标识和打包资源的配置入口。涉及窗口依赖、本地 JAR／DLL 或 ProGuard 时，再用 `:desktopApp:createReleaseDistributable` 检查发布构建，并实际启动核对主窗口、子窗口和内嵌浏览器的开关。
- 搜索、分类选择与下载使用 `MainViewModelSearchTest`、`FileDialogSelectionTest`、`MainViewModelDownloadTest`；共享查询、精确文件名与指纹校验在 `:shared:jvmTest`。台词与音频、GIF、字幕回归可在[桌面测试目录](../desktopApp/src/test/kotlin/)按改动挑选。系统保存、音频输出等设备场景见[设备验收](device-acceptance.md#原生资源搜索与台词)。

## 历史审阅与窗口实验

日常维护以 `master` 的窗口实现为准，Tao 窗口迁移保留为分支实验。[桌面实现旧版快照](https://github.com/znzsofficial/CalabiYauVoice_GUI/blob/efef086418683c25467f77563fa0289d12e09d0f/docs/desktop-implementation-guide.md)保留原静态审阅、已修项、迁移取舍和实验验收记录。

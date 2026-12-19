# Android / Windows：请求与搜索优化交接

网页已上线：[按文件名批量下载](../releases/2026-12-04-web-search.md)（`7af9d94`）、[联网提速和冷却恢复](../releases/2026-12-05-web-network.md)（`608a421`、`15fb90e`）。原生端的查询、缓存与解析由 `shared` 实现，Android 和 Windows 各用自己的界面与现有文件队列。

本轮原生与网页复审针对加载中切页、冷却后重查、部分成功及试听归属。网页修订见[单独交接](2026-12-05-web-search.md)，原生修订随 [2.3.5](../releases/2.3.5.md) 交付。

本页保留复审与夹具。维护入口：[按文件名与角色台词](../resource-download-implementation.md#按文件名与角色台词)、[原生请求调度](../android-wiki-network.md#公共-wiki-请求与-567)、[平衡数据](../data-export.md#平衡数据)和 [Windows 窗口](../desktop-implementation-guide.md#搜索台词与下载)。

## 验收夹具

```text
香奈美语音-绝招BGM.mp3,香奈美语音-角色选择BGM.mp3,香奈美红皮选择角色音乐.mp3,香奈美红皮终极技能音乐.mp3,香奈美角色曲.mp3,香奈美角色曲伴奏.mp3
```

- `WikiExactFileLookupTest` 验证六个文件一批命中、输入顺序及分页错误。`PublicWikiMetadataTest` 用固定响应核对同键并发、取消、缓存与冷却。`WikiEngineCoreDownloadTest` 覆盖同 URL 别名、大小写碰撞、缺失项续跑及文件完整性。
- 本轮回归新增即时缓存命中后再次查找、冷却期间强刷与坏分页重试、部分落盘后的分类继续、取消合并保留源文件、迟到试听失效，以及新主表和旧对比各自的回退。命令和结果见 [2.3.5 发版前证据](../releases/2.3.5.md#发版前证据)。
- 首轮实现的固定夹具覆盖部分刷新、文件名碰撞、读取限额、冷却恢复、台词缺页回查、排名和趋势共用单赛季结果；计数见 [2.3.5 发布记录](../releases/2.3.5.md#发版前证据)。`NativeVoiceAndroidTest` 已编译，尚未在 Android 设备上运行。
- 固定响应另核对台词缓存有命中、缺项及被拒绝时的行为。本机匿名访问生产台词缓存接口一次返回 `403`，未重试；直连回退由固定响应验证。两端实际界面、系统保存与音频设备操作见[设备验收清单](../device-acceptance.md#原生资源搜索与台词)。

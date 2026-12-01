# 2026-12-01 网站发布：搜索页导览

- **上线范围**：[搜索页](https://wiki.nekolaska.vip/search/)增加可跳过、可重播的聚光灯导览。语音路径可勾选一条台词，选择保留到角色详情，由用户手动下载。手机气泡水平居中，横屏或缩放时按可见区域避让高亮控件。常规界面沿用中性功能名称与状态文案，操作提示集中在导览中。
- **依赖**：`adca030` 更新 Svelte 5.59.2、Vite 8.4.0 和 Iconify 3.0.5 等前端依赖，并将本地 Miniflare 使用的 `undici` 与 `sharp` 更新到修复版本。`6db07b9` 为导览提交，也是本次站点构建的源码版本。
- **部署**：`webPush` 构建并上传至 [Cloudflare Pages 生产部署](https://9ef467af.calabiyauwiki.pages.dev)。主域名搜索页返回新产物 `search-Ctu8ppW_.js` 和 `search-CHTlWHRH.css`。浏览器使用 Wiki 响应夹具验证了手机端首次展示、居中、跳过及重播。
- **验证**：`pnpm check` 无错误或警告，`pnpm test:search` 28 项通过；本地浏览器通过窄屏、横屏、缩放、台词勾选与存储禁用场景。依赖更新已通过平衡数据 6 项、本地 Worker 52 项测试及 npm 依赖审计（0 项报告）。
- **客户端**：仍为 Android 2.3.3（70）。主域名 `latest.json` 与仓库一致，版本 APK 的 HEAD 返回 `200`、4,296,868 字节。本次没有重建、上传 APK 或应用数据库迁移。

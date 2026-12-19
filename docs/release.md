# 发布与更新

## 分清三个安装渠道

| 渠道 | 应用 ID | 用途 |
| --- | --- | --- |
| 原版 | com.pocketmedia.tool | 历史 1.0 使用调试签名，保持原样 |
| 本地 Beta | com.pocketmedia.studio.beta | 个人试用，沿用本机测试证书 |
| 正式版 | com.pocketmedia.studio | 给朋友使用，必须长期保持相同的正式证书 |

安装新渠道不会自动迁移记录。已经保存到公共媒体目录的文件仍可通过系统相册或文件管理器查找。Beta 的调试签名仅用于本地测试，不能拿它签正式版。当前工作区的 private-signing/beta.keystore 已排除在 Git 和源代码包之外。清洁构建机没有这份文件时会生成自己的测试签名，CI 预览包不保证能覆盖本地 Beta。

## 2.5.0 正式版

[发布页](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.5.0)提供正式 APK、两份源码归档和校验文件。版本码从 20400 升至 20500。与 [2.4.0 正式版](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.4.0) 使用相同的应用 ID 和正式签名，可直接覆盖安装。签名证书的 SHA-256 指纹为下列值，后续兼容更新使用同一证书。

```text
612a1c3cc4128b52b70944a5762babeac28e74886f41f2dc27fcf6167ab9e0cf
```

发布构建在本地离线签名。私钥、密钥库和口令不得放入 Git、构建日志或分发附件。[编译与自行签名](source.md)只需要开发者自己的密钥。

## 每次更新

1. 修改 `gradle.properties` 的 `pocketVersion`，例如从 2.5.0 改到 2.5.1。版本码为主版本 × 10000 + 次版本 × 100 + 修订号。后两段分别为 0 至 99。保留旧标签和旧附件。
2. 核对代码和依赖的许可，重新归档[对应源码](source.md)。检查单元测试、Lint、正式构建和目标设备上的安装与导出。确认 GitHub 发布使用的提交包含与 APK 一致的源码。
3. 在可信的签名环境中核对应用 ID、版本号、证书指纹和 16 KB 对齐。先在草稿中上传签名 APK、应用源码、依赖源码和 `SHA256SUMS`。确认附件后发布独立的正式版本，并设为 Latest。
4. 用未登录的浏览器或客户端核对最新正式版 API、发布页、下载、校验和与签名。用旧版检查启动弹窗、手动更新和系统安装。Beta 与正式版分别保留处理记录。同一正式版渠道要验证覆盖安装后保留偏好、处理历史和已导出的文件。
5. 如需修复问题，修复后使用更高的版本号发布。Android 通常不能直接覆盖降级，保留用户数据。

仓库的普通构建检查不会发布正式包。可选的手动云端签名工作流需要另行配置签名环境和对应源码附件。本次正式发布使用本地签名，未向 CI 上传私钥。

## Beta 更新

[2.3 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.3.0-beta) 使用版本码 20300。继续使用同一 Beta 包名及本机测试签名，支持从 2.2 Beta 覆盖安装。升级时保留已保存的导出记录，选中的输入和未提交的参数只存在于本次会话。预发布不取代正式版入口。

从 [2.1 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.1.0-beta) 更新到 [2.2 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.2.0-beta) 时，下载预发布页的 APK 直接覆盖安装。包名和签名不变，版本码从 20100 升到 20200，桌面名称改为「格式转换 Beta」。保留旧版下载链接，旧包通常无法覆盖已安装的高版本。

## 2.1 及以后版本的启动检查

分享 [固定发布页](https://github.com/BiancaAttagina/PocketMediaTool/releases/latest) 即可。发布后核对页面确实指向新版。GitHub 的 latest 标签曾用于 1.0 构建，旧包不会出现新功能。请使用形如 vX.Y.Z 的正式 Release，附件名须为 `PocketMediaTool-vX.Y.Z.apk`，单纯推送源码或创建预发布不会触发弹窗。

Beta 和正式版默认在启动或回到前台时通过 HTTPS 查询 GitHub Releases 最新正式版，连续 60 秒内避免重复检查。自 2.4 起，若接口返回 403、429 或 5xx，则通过同一仓库的最新正式发布页核对标签和对应 APK，检查时不下载文件。2.3 及更早版本遇到接口限流时，可以稍后再试或直接从发布页下载。只在首页或设置中显示弹窗。断网、超时和旧版标签不会打断编辑。手动检查可以查看已跳过的版本。跳过某一版也会抑制该版本后续的每日通知。「稍后」不会永久忽略新版。用户点击下载才打开固定仓库下相应版本的 APK 地址，系统浏览器和安装器负责后续步骤，应用不会请求静默安装权限。

正式版要求版本码递增，Beta 可提示同号正式版，两者独立安装。若要给朋友长期使用，首次就应分发固定签名的正式版。GitHub 被阻断、接口限流、系统通知限制或手机厂商安装策略均可能影响体验。发布前需在真实网络和目标手机上复测。

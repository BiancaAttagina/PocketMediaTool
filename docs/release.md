# 发布与更新

## 分清三个安装渠道

| 渠道 | 应用 ID | 用途 |
| --- | --- | --- |
| 原版 | com.pocketmedia.tool | 历史 1.0 使用调试签名，保持原样 |
| 本地 Beta | com.pocketmedia.studio.beta | 个人试用，沿用本机测试证书 |
| 正式版 | com.pocketmedia.studio | 给朋友使用，必须长期保持相同的正式证书 |

安装新渠道不会自动迁移记录。已经保存到公共媒体目录的文件仍可通过系统相册或文件管理器查找。Beta 的调试签名仅用于本地测试，不能拿它签正式版。当前工作区的 private-signing/beta.keystore 已排除在 Git 和源代码包之外。清洁构建机没有这份文件时会生成自己的测试签名，CI 预览包不保证能覆盖本地 Beta。

## 第一次正式分发前

1. 确认源码和依赖许可。FFmpegKit Full GPL 8.1.9 的 [Maven 元数据](https://repo.maven.apache.org/maven2/dev/ffmpegkit-maintained/ffmpeg-kit-full-gpl/8.1.9/ffmpeg-kit-full-gpl-8.1.9.pom) 标明 GPLv3。确认项目权属和所选许可，核对所有打包组件、完整对应源码和构建脚本，并为接收者提供与二进制匹配的源码途径。可参考 [GPLv3 第 6 节](https://opensource.org/license/GPL-3.0) 和 [FFmpegKit 上游](https://github.com/ffmpegkit-maintained/ffmpeg)。本次没有替项目所有者授予新的许可。应用内列出了主要组件的许可文本，单凭这些文本不能确认已满足分发条件。
2. 在个人可信环境创建并加密备份专用 PKCS12 签名库。别名必须为 pocket，密钥和签名库共用一个强密码。不要在聊天、源码、日志或命令参数中粘贴密码。使用 keytool 交互输入。签名密钥丢失后，已安装的用户可能无法直接升级。参照 [Android 应用签名](https://developer.android.com/studio/publish/app-signing)。
3. 配置 GitHub 仓库的 android-release 环境，仅允许 main 发布，并尽可能启用人工审核。将签名库的 Base64 放入环境 Secret `POCKET_KEYSTORE_B64`，密码放入 Secret `POCKET_STORE_PASSWORD`。将证书的 SHA-256 指纹存入环境变量 `POCKET_CERT_SHA256`，使用 64 位小写十六进制，不带冒号。Base64 不是加密，不能提交到仓库。签名私钥不得交给试用者。
4. 通过真机验收，检查不同厂商设备的安装、通知、后台运行、低存储、长视频、真实相机原片和新版覆盖。确认将要发布的源码和 APK 一致。仓库为公开仓库，创建 Release 后任何人都可能下载。

```sh
keytool -genkeypair -alias pocket -keyalg RSA -keysize 4096 -validity 12000 -storetype PKCS12 -keystore "$HOME/pocket-release.p12"
keytool -exportcert -keystore "$HOME/pocket-release.p12" -alias pocket | shasum -a 256
```

## 每次更新

1. 在 Beta 分支修复问题并补回归测试。修改 gradle.properties 的 pocketVersion，例如从 2.0.0 改到 2.0.1。版本码自动计算为主版本 × 10000 + 次版本 × 100 + 修订号。后两段分别为 0 至 99。
2. 本地通过检查并试装后再合并。普通推送和拉取请求只做检查与构建。没有发布密钥时 Release 产物为未签名 APK，不可直接安装。
3. 确认要公开发布后，在 GitHub Actions 选择 Android checks and release，手动从 main 运行，并填入与版本号对应的标签，如 v2.0.1。留空只做检查。工作流核对应用 ID、版本号、历史版本、16 KB 对齐、签名证书。旧版本不删除。
4. 检查 Release 的源码、公告、PocketMediaTool-v2.0.1.apk 和 SHA256SUMS，先用上一正式版测试覆盖安装。在手机上核对启动弹窗、版本说明、下载链接与系统安装确认。单独启用每日提醒的用户还可能收到本地通知。没有第三方推送服务器，也不会自动下载和安装。
5. 有问题时保留旧构建和错误记录，基于已验证的版本修复并用更高的版本号再次发布。已安装高版本的用户通常不能直接覆盖降级，切勿要求用户先清数据。

## Beta 更新

[2.3 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.3.0-beta) 使用版本码 20300。继续使用同一 Beta 包名及本机测试签名，支持从 2.2 Beta 覆盖安装。升级时保留已保存的导出记录，选中的输入和未提交的参数只存在于本次会话。预发布不取代正式版入口。

从 [2.1 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.1.0-beta) 更新到 [2.2 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.2.0-beta) 时，下载预发布页的 APK 直接覆盖安装。包名和签名不变，版本码从 20100 升到 20200，桌面名称改为「格式转换 Beta」。保留旧版下载链接，旧包通常无法覆盖已安装的高版本。

## 2.1 及以后版本的启动检查

分享 [固定发布页](https://github.com/BiancaAttagina/PocketMediaTool/releases/latest) 即可。发布后核对页面确实指向新版。GitHub 的 latest 标签曾用于 1.0 构建，旧包不会出现新功能。请使用工作流创建的 vX.Y.Z 正式 Release，附件名须为 `PocketMediaTool-vX.Y.Z.apk`，单纯推送源码或创建预发布不会触发弹窗。

Beta 和正式版默认在启动或回到前台时通过 HTTPS 查询 GitHub Releases 最新正式版，连续 60 秒内避免重复检查。只在首页或设置中显示弹窗。断网、超时和旧版标签不会打断编辑。手动检查可以查看已跳过的版本。跳过某一版也会抑制该版本后续的每日通知。「稍后」不会永久忽略新版。用户点击下载才打开固定仓库下相应版本的 APK 地址，系统浏览器和安装器负责后续步骤，应用不会请求静默安装权限。

正式版要求版本码递增，Beta 可提示同号正式版，两者独立安装。若要给朋友长期使用，首次就应分发固定签名的正式版。GitHub 被阻断、接口限流、系统通知限制或手机厂商安装策略均可能影响体验。发布前需在真实网络和目标手机上复测。

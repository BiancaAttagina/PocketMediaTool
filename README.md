# 格式转换

在安卓手机上处理照片、相机原片、视频和音频。媒体在本机转换，无需账号。打开时默认向 GitHub 检查正式版，可在设置关闭。

[下载 2.3 正式版 APK](https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.3.0/PocketMediaTool-v2.3.0.apk) · [发布说明、源码和校验文件](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.3.0) · Android 8.0 或更高版本，ARM64 处理器。

## 从哪里开始

首页底部切换「照片、RAW、视频、音频」。点操作会直接打开相应的文件选择器。也可先选文件再挑操作，或从相册和文件管理器分享进来。

| 类型 | 可直接选择的操作 | 保存位置 |
| --- | --- | --- |
| 照片 | 转换格式、压缩照片、调整尺寸、切分长图 | Pictures/PocketMedia |
| RAW | RAW 转换、提取机内照片 | Pictures/PocketMedia |
| 视频 | 转换格式、压缩视频、截取片段、分成多段、提取音频 | Movies/PocketMedia，提取的音频在 Music/PocketMedia |
| 音频 | 转换格式、压缩音频、截取片段、分成多段 | Music/PocketMedia |

返回首页会保留本次选中的文件与各项操作的设置，换类型后再回来可以接着处理。点文件名右侧的 × 可移除选择。重新选择文件会替换该类型的选择并重置对应参数。视频一次一个，其他类型一次最多 100 个。

点底部的导出按钮才会创建文件。结果页可以看进度、取消、打开或分享结果。左上角「处理记录」保留最近 30 条已结束记录，清空记录不会删除媒体。系统中断后请重新选择文件。

- **照片**可转为 JPEG、WebP、PNG 或 AVIF。动图只导出第一帧。AVIF 编码不可用时会回退到 WebP。尺寸调整保持比例，只缩小。切长图时可以预览切线和张数。
- **截取片段**保留指定时间范围，可以拖动起止点，或点时间输入秒数。批量音频试听首个文件。少数编码无法在设备上预览。快速截取和无损切分受关键帧限制。
- **分成多段**按每段时长、段数或大小处理。压缩目标和按大小分段都是估算值，实际大小以导出结果为准。工作期间请留足临时空间。

## RAW 曝光与颜色

选择「RAW → RAW 转换」会参考机内照片调整默认亮度。拖动照片下方的曝光滑杆可调节 −3 到 +3 EV，轻点 EV 数值归零。在「调整」中可以关闭自动亮度或更改白平衡。「风格」提供胶片、索尼和 LUT，输出格式、尺寸和拍摄信息归在「导出设置」。选好胶片、索尼风格或 LUT 后，可调整强度、点「看原图」对比或选「原色」移除风格。批量转换预览首张，导出时逐张处理。

想保留相机拍摄时的画面，选择「RAW → 提取机内照片」。内嵌 JPEG 的分辨率取决于相机，RAW 曝光和风格设置不会应用到它。[原片兼容性、模拟方法与测试范围](docs/raw-looks.md)

## 安装与更新

- **第一次安装正式版**　桌面图标名称为「格式转换」。它与原版 1.0、Beta 各自独立。无需卸载旧应用，旧记录和设置保留在原应用内。已导出到公共目录的文件可从系统相册或文件管理器查看。
- **从 2.1、2.2 或 2.3 Beta 切换**　在「设置 → 检查更新」查找正式版，点下载后按安卓提示打开并安装 APK。安装完成后使用「格式转换」图标。若只想更新测试版，可手动下载 [2.3 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.3.0-beta)。
- **后续更新**　正式版默认在启动时查询 GitHub 的[最新正式发布](https://github.com/BiancaAttagina/PocketMediaTool/releases/latest)。发现新版后可下载、稍后再看或跳过该版。设置中可关闭启动检查、手动检查或开启每日提醒。更新需要用户确认安装。
- 不需要开启全相册读取权限。Android 8 和 9 导出时需要写入权限。图片默认不复制拍摄位置和 EXIF。其他媒体可能自带元数据，分享前请检查。
- 反馈请提供版本、安卓版本、操作和报错。GitHub Issues 公开可见，避免上传原片和个人资料。

## 开发

使用 JDK 17、Android SDK 36、Build Tools 35.0.0、NDK 27.2.12479018、CMake 3.22.1。仓库包含 Gradle 8.13 Wrapper，首次构建需要联网。LibRaw 通过脚本下载并校验摘要。

```sh
bash scripts/prepare-native.sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

未配置个人签名时，正式构建输出 `app/build/outputs/apk/release/app-release-unsigned.apk`。本地试用可运行 `./gradlew assembleDebug`。在专用 Android 10+ ARM64 测试设备上运行 `./gradlew connectedDebugAndroidTest`。设备测试创建合成媒体并清理测试输出。界面截图位于 `app/build/previews/`。

[构建与对应源码](docs/source.md) · [2.0 历史审查](docs/audit.md) · [签名、分发与升级](docs/release.md) · [组件许可](app/src/main/assets/notices/)

## 许可

从 2.3.0 正式版起，项目自有代码按 [GNU GPL 第 3 版](LICENSE) 授权（GPL-3.0-only）。第三方代码和素材保留各自的许可、作者信息和版权声明。程序不附带任何担保。

# 格式转换

在安卓手机上处理照片、相机原片、视频和音频。媒体在本机转换，无需账号。打开时默认向 GitHub 检查正式版，可在设置关闭。

[下载 2.3 Beta APK](https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.3.0-beta/PocketMediaTool-v2.3.0-beta.apk) · [版本说明与校验文件](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.3.0-beta) · Android 8.0 或更高版本，ARM64 处理器。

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

- 测试版在桌面显示为「格式转换 Beta」。已安装 [2.2 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.2.0-beta) 或 [2.1 Beta](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.1.0-beta) 的用户可以直接下载安装上方的 2.3 Beta 更新，保留记录。原版 1.0、Beta 和新版正式版是三个独立应用，记录不互通。
- 从 2.1 开始，启动时只检查 GitHub 正式发布，预发布的 Beta 需手动下载。发现新正式版后可以查看说明、下载 APK、稍后再看或跳过此版。浏览器下载后由本人打开文件并确认安装。设置可关闭启动检查、手动检查或单独开启每日通知。[最新正式发布页](https://github.com/BiancaAttagina/PocketMediaTool/releases/latest) 可能仍指向 1.0。
- 不需要开启全相册读取权限。Android 8 和 9 导出时需要写入权限。图片默认不复制拍摄位置和 EXIF。其他媒体可能自带元数据，分享前请检查。
- 反馈请提供版本、安卓版本、操作和报错。GitHub Issues 公开可见，避免上传原片和个人资料。

## 开发

使用 JDK 17、Android SDK 36、Build Tools 35.0.0、NDK 27.2.12479018、CMake 3.22.1。仓库包含 Gradle 8.13 Wrapper，首次构建需要联网。LibRaw 通过脚本下载并校验摘要。

```sh
bash scripts/prepare-native.sh
./gradlew testDebugUnitTest lintBeta assembleBeta
```

测试包位于 `app/build/outputs/apk/beta/app-beta.apk`。在专用 Android 10+ ARM64 测试设备上运行 `./gradlew connectedDebugAndroidTest`。设备测试创建合成媒体并清理测试输出。界面截图位于 `app/build/previews/`。

[应用审查与验证](docs/audit.md) · [签名、分发与升级](docs/release.md) · [组件许可](app/src/main/assets/notices/)

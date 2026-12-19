# 口袋媒体工具 · PocketMediaTool

在安卓手机上处理照片、相机原片、视频和音频。媒体在本机转换，无需账号。可选的版本检查使用 GitHub。当前为 2.0 Beta，要求 Android 8.0 或更高版本及 ARM64 处理器。

## 从哪里开始

打开「工具箱」选择文件，也可以在相册或文件管理器中使用系统分享。导入后先核对文件和格式，点「开始导出」才会创建新文件。重选会替换当前选择。可批量选择同类文件，单次最多 100 个，视频一次一个。

| 工具 | 常用操作 | 保存位置 |
| --- | --- | --- |
| 图片 | JPEG、PNG、WebP、AVIF，限制大小、按比例或张数切长图 | Pictures/PocketMedia |
| RAW 显影 | 完整显影、内嵌预览、相机白平衡、半尺寸 | Pictures/PocketMedia |
| 视频 | 转 MP4、MKV、MOV、WebM，压缩、分段、提取音轨 | Movies/PocketMedia |
| 音频 | MP3、M4A、Opus、FLAC、WAV，调整采样率和声道、截取片段 | Music/PocketMedia |

从视频提取的音轨也存入 Music/PocketMedia。压缩目标和按大小分段都是估算值，完成后请检查实际大小。无损切分受关键帧限制，精确截取时请关闭快速无损切分。动图仅取首帧。AVIF 不受支持时可回退到 WebP，RAW 兼容性取决于相机和编码。

「任务」可查看进度、取消单个任务、打开或分享结果。最近 30 条已结束任务保存在本机。清空记录不会删除媒体。被系统中断后需要重新选文件。工作期间请留足临时空间。

## 安装与更新

- 测试版在桌面显示为「口袋媒体 Beta」，与旧版和正式版各自独立，记录不互通。旧版 GitHub 的 latest 标签可能仍指向 1.0，不能用它更新新版。
- 正式版使用固定签名。设置里可手动检查更新，或开启每日检查与通知。由系统浏览器打开发布页，安装须经本人确认。系统省电和网络状况会影响提醒时间。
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

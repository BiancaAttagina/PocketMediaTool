<h1 align="center">PocketMediaTool</h1>
<p align="center">
  <strong>安卓音视频与图片转换器</strong><br>
  压缩长录音、从视频提取音频，或把相机 RAW 转成 JPG。<br>
  文件在手机上处理，可离线使用，无需账号。
</p>
<p align="center">
  <strong><a href="https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.5.0/PocketMediaTool-v2.5.0.apk">下载 Android APK</a></strong>
  · <a href="docs/guide.md">使用指南</a>
  · <a href="docs/README.en.md">English</a>
</p>

<p align="center">
  <img src="docs/screenshots/audio.png" width="31%" alt="音频主页，可转换格式、压缩录音、截取片段或分段">
  <img src="docs/screenshots/photos.png" width="31%" alt="照片主页，可转换图片、缩小尺寸、切分长图或处理 RAW 原片">
  <img src="docs/screenshots/video.png" width="31%" alt="视频主页，可转换格式、压缩、剪切或提取音频">
</p>

适用于 **Android 8.0 及以上的 ARM64 手机**。安装后，桌面上的应用名是「格式转换」。已安装正式版可在「设置 → 检查更新」中升级。[最新正式版与校验文件](https://github.com/BiancaAttagina/PocketMediaTool/releases/latest)

## 能做什么

| 想做的事 | 在哪里操作 |
| --- | --- |
| 把一段长录音压到 20 MB 以内 | **音频 → 压缩音频**。可选 M4A、MP3 或 Opus，导出前查看预计大小和码率。 |
| 转换或剪短录音 | **音频**。支持 MP3、M4A、Opus、FLAC、WAV，可截取一段或拆成多个文件。 |
| 把照片转成 JPG，或把长截图切成多张 | **照片**。可导出 JPEG、PNG、WebP、AVIF，也能压缩图片或等比缩小。 |
| 把索尼 ARW 转成 JPG | **照片 → RAW 原片**。可提取相机内嵌的 JPEG，或调整曝光、白平衡和色彩后导出。[RAW 使用说明](docs/raw-looks.md) |
| 压缩视频，或只留下声音 | **视频**。可转换 MP4、MOV、MKV、WebM，剪切或分段。点「提取音频」可将视频转为 MP3。 |

## 试一次录音压缩

1. 打开「音频 → 压缩音频」，选择一段录音。
2. 拖动滑杆或点数字输入大小上限。先看预计大小和声道，再点「导出 M4A」。若上限过小，可直接采用建议值。
3. 可以切换到其他应用，或返回首页添加任务。完成后，在「处理历史」点「打开文件夹」或「分享」。

实测一段 **3 小时、216 MB 的 MP3**，选择 20 MB 上限后得到 **19.49 MB 单声道 M4A**，选择 50 MB 后得到 **48.98 MB 立体声 M4A**。两份录音都保留了完整时长。[查看测试条件与截图](docs/guide.md#实测长录音)

只有「压缩音频」按每个文件的大小上限检查，超限就重试，仍然超限则不保存。照片、视频和按大小分段显示的是估算值。

应用默认在打开时向 GitHub 检查更新，可在设置中关闭。[权限和隐私说明](docs/guide.md#隐私与反馈)

## 作者与反馈

作者和维护者是 [@BiancaAttagina](https://github.com/BiancaAttagina)。如果某个格式无法转换，欢迎[反馈问题](https://github.com/BiancaAttagina/PocketMediaTool/issues/new/choose)。请附上手机型号、系统和应用版本、输入格式与操作步骤。反馈内容公开可见，请勿上传私人录音或照片。

应用使用 Kotlin 和 Jetpack Compose 开发，音视频处理使用 FFmpeg，RAW 解码使用 LibRaw。项目自有代码按 [GPL-3.0-only](LICENSE) 授权。

[从源码构建](docs/source.md) · [第三方许可](app/src/main/assets/notices/) · [发布与签名](docs/release.md)

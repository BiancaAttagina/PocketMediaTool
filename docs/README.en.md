<h1 align="center">PocketMediaTool</h1>
<p align="center">
  <strong>Offline audio, video and image converter for Android</strong><br>
  Compress a recording to fit an upload limit, extract audio from video or convert camera RAW files to JPEG.<br>
  Files stay on your phone. No account required.
</p>
<p align="center">
  <strong><a href="https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.5.0/PocketMediaTool-v2.5.0.apk">Download APK</a></strong>
  · <a href="https://github.com/BiancaAttagina/PocketMediaTool/releases/latest">Latest release and checksums</a>
  · <a href="../README.md">简体中文</a>
</p>

<p align="center">
  <img src="screenshots/audio.png" width="31%" alt="Audio tools for converting, compressing, trimming and splitting recordings">
  <img src="screenshots/photos.png" width="31%" alt="Image conversion, resizing, long screenshot splitting and camera RAW tools">
  <img src="screenshots/video.png" width="31%" alt="Video conversion, compression, trimming and audio extraction">
</p>

**Android 8.0 or later · ARM64 phones.** The app uses Simplified Chinese. Look for **格式转换** on your home screen. To update an existing stable installation, go to 设置 → 检查更新.

## Choose a file type

| Tab | What you can do |
| --- | --- |
| **音频** · Audio | Convert recordings to MP3, M4A (AAC), Opus, FLAC or WAV. Trim, split or compress audio to a file size limit. |
| **照片** · Photos | Convert images to JPEG, PNG, WebP or AVIF. Compress, resize or split a long screenshot. |
| **照片 → RAW 原片** · Camera RAW | Convert Sony ARW and other supported RAW files to JPG. Extract the embedded preview or adjust exposure, white balance and color. |
| **视频** · Video | Convert to MP4, MOV, MKV or WebM. Compress, trim or split video. Use 提取音频 to extract audio as MP3. |

## Fit a recording into 20 MB

1. Open 音频 → 压缩音频 and select a recording.
2. Set the limit with the slider or tap the number to enter a precise value. Check the estimated size and channel count before tapping 导出 M4A.
3. Switch apps or queue another task. In 处理历史, choose 打开文件夹 to open the output folder or 分享 to share the file.

A three-hour, 216 MB MP3 test recording produced a **19.49 MB mono M4A** with a 20 MB limit and a **48.98 MB stereo M4A** with a 50 MB limit. Both files decoded to the full three hours. Results depend on the input and settings.

Only audio compression enforces a per-file limit. The app checks the final byte count and retries at a lower bitrate if necessary. If it still cannot fit the recording, it reports a failure without saving an oversized file. Image, video and split sizes are estimates.

## Privacy and support

Media processing works offline. By default, the app contacts GitHub on launch to check for updates. Disable this in 设置 → 打开时检查更新. Some devices may require manual navigation to the output directory under Music, Pictures or Movies.

Created and maintained by [@BiancaAttagina](https://github.com/BiancaAttagina). [Report an issue](https://github.com/BiancaAttagina/PocketMediaTool/issues/new/choose) with your device model, Android and app versions, file formats and steps to reproduce. Issues are public. Please keep personal media private.

Built with Kotlin, Jetpack Compose, FFmpeg and LibRaw. The application code is licensed under [GPL-3.0-only](../LICENSE). [Build instructions in Chinese](source.md) · [Third-party notices](../app/src/main/assets/notices/)

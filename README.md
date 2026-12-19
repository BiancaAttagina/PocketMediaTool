# 口袋媒体工具 (PocketMediaTool)

纯本地离线运行的安卓媒体处理小工具（仅供自用与亲友分发，不上架商店）。

## 核心功能
- **图片**：JPEG / PNG / WebP / AVIF 格式转换、长图切片、保留/去除 EXIF（可选 GPS）、二分画质 + 自动缩放实现 **≤ 目标大小**。
- **RAW → JPEG**：基于 **LibRaw 0.22.3**（JNI 原生编译），支持索尼 `.ARW`、小米 `.DNG` 及常见相机 RAW；提供「完整显影（自动亮度/反差优化 + 方向旋正）」和「极速提取内嵌 JPEG 预览」双模式；遇不支持的新版 DNG 时自动尝试系统 `ImageDecoder` 兜底；输出可直通 **≤ 目标大小** 管线。
- **视频**：格式转换（MP4 H.264/H.265、MKV、MOV、WebM、提取音频）、**2-pass ≤ 目标大小**压制（可先尝试 Media3 硬件加速）、以及按时间段/时长/份数/估算大小分段切分（无损 `-c copy` 或帧级精确重编码）。
- **音频**：MP3 / AAC(M4A) / Opus(OGG) / FLAC / WAV 互转、采样率与声道调整、**≤ 目标大小**压缩与分段切分。

## 云端自动打包
本项目已配置 `.github/workflows/build-apk.yml`。推送到 GitHub `main` 分支后，GitHub Actions 会自动拉取 `LibRaw 0.22.3` 源码、编译 `arm64-v8a` APK，并自动发布到仓库的 **Releases → latest** 中，点击即可下载安装。

> 输出目录：图片/RAW 保存至 `Pictures/PocketMedia`，视频保存至 `Movies/PocketMedia`，音频保存至 `Music/PocketMedia`。

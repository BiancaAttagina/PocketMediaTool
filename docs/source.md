# 格式转换 2.5.0 的源代码

本版应用自有代码按 [GPL-3.0-only](../LICENSE) 发布，保留上游作品原有的许可和署名。自原版 1.0 以来，本项目重写了 Android 操作界面、文件和任务管理，调整了 RAW 曝光、媒体转换、预览和更新逻辑。第三方代码和构建工具的版权归各自作者所有。

在 [2.5.0 发布页](https://github.com/BiancaAttagina/PocketMediaTool/releases/tag/v2.5.0) 可直接下载以下文件。

- [应用源代码](https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.5.0/PocketMediaTool-v2.5.0-source.zip)包括 Kotlin、原生桥接代码、资源、测试、Gradle Wrapper 和构建脚本，对应 Git 标签 `v2.5.0`。
- [依赖源代码](https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.5.0/PocketMediaTool-v2.5.0-dependency-sources.zip)包括下列上游版本的源文件、构建脚本、摘要与许可。压缩包内的 `INDEX.json` 记录组件来源，`SHA256SUMS` 对应包内文件。
- [下载校验文件](https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.5.0/SHA256SUMS)后，在存有 APK 和两份源码归档的目录运行 `shasum -a 256 -c SHA256SUMS`。

## 从源代码构建

将两份 ZIP 解压到同一个目录。准备 JDK 17、Android SDK 平台 36、Build Tools 35.0.0、NDK 27.2.12479018 和 CMake 3.22.1。将 `ANDROID_HOME` 和 `JAVA_HOME` 指向对应安装目录。下面以 macOS 或 Linux 为例。第一次构建仍会从 Gradle、Google Maven 和 Maven Central 获取构建工具和已编译的依赖。

```sh
cd PocketMediaTool-v2.5.0
mkdir -p app/src/main/cpp/libraw
tar -xzf ../PocketMediaTool-v2.5.0-dependencies/LibRaw-0.22.3.tar.gz --strip-components=1 -C app/src/main/cpp/libraw
./gradlew testDebugUnitTest lintRelease assembleRelease
```

也可以在干净的 Git 检出中运行 `bash scripts/prepare-native.sh` 获取并校验同一版 LibRaw。未提供个人签名时，正式构建位于 `app/build/outputs/apk/release/app-release-unsigned.apk`。使用 `./gradlew assembleDebug` 可以直接测试自己的修改。修改后重新打包请用自己的密钥签名。若希望与原应用并存，请同时更换应用 ID。

在专用 Android 10 及以上的 ARM64 测试设备上运行 `./gradlew connectedDebugAndroidTest`。设备测试创建合成媒体并清理测试输出。界面截图位于 `app/build/previews/`。另见[签名、分发与升级](release.md)及[早期版本审查](audit.md)。

## 对应组件

- [LibRaw 0.22.3](https://github.com/LibRaw/LibRaw/tree/0.22.3) 使用 LGPL 2.1 许可选项。可直接替换上述目录中的源码，使用 [CMake 配置](../app/src/main/cpp/CMakeLists.txt) 重新链接原生库。
- [FFmpegKit 8.1.9 Full GPL](https://github.com/ffmpegkit-maintained/ffmpeg/tree/v8.1.9-lts-android) 使用 Maven 坐标 `dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.9`。归档保留 Android 8.1 LTS 分支的构建脚本、补丁、Java 与原生源文件、相关工作流和许可，去除了与本版无关的 6.0、7.1 目录。底层 FFmpeg 版本为 `n8.1.3`。所用上游版本和归档路径可在 `INDEX.json` 的 `native` 节查找。
- 在 Linux 上重新编译 FFmpegKit 时，使用归档中 `.github/workflows/build-81-free-full-gpl.yml` 记录的构建依赖、NDK r27c 和参数。各原生组件可按 `android-8.1-lts/scripts/source.sh` 中的名称放在 `android-8.1-lts/src/<名称>` 下，或让脚本克隆对应的标签或提交。在 `android-8.1-lts` 运行下列命令。重新构建的 AAR 可放在 `app/libs/` 下，在 [app/build.gradle.kts](../app/build.gradle.kts) 用本地 AAR 替换上述 Maven 依赖并显式引入 `com.arthenica:smart-exception-java:0.2.1`。
- `android-libraries/` 收录正式运行时依赖的 POM 和源码 JAR。`com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava` 只有元数据，没有实现代码。另附 AndroidX Graphics Path 1.0.1 的原生源码及 Android NDK 的工具链声明。系统 SDK、编译器、平台库、私钥和私人媒体文件不在归档中。

```sh
./android.sh --full --enable-gpl --enable-android-media-codec --enable-android-zlib \
  --disable-lib-gnutls --disable-lib-tesseract --disable-lib-leptonica \
  --disable-lib-srt --disable-lib-chromaprint \
  --disable-arm-v7a --disable-arm-v7a-neon --disable-x86
```

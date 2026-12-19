# 2.1 Beta · RAW 显影与风格

## 选择起点

- **机内预览**适合保留拍摄时看到的画面。读取 RAW 内嵌 JPEG，按该图实际尺寸展示，按所选输出设置重编码，避免直接带出原始 EXIF。预览图可能较小、已裁剪或设置了黑白效果。无可用预览时回退到显影并记录原因。
- **完整显影**通过 LibRaw 或可用的系统解码器生成图像。默认原色，可选相机白平衡和自动亮度。屏幕用半尺寸解码生成缩略图，导出默认全尺寸，细节、明暗和机内取景范围可能有差异。比较按钮仅改变显示，导出仍使用所选风格。
- **索尼 → 跟随相机**逐张读取 Sony ARW 中的创意外观或创意风格名称。已知名称套用对应的模拟风格，未知时用原色并在结果中提示。也可手选 ST、PT、NT、VV、VV2、FL、FL2、FL3、IN、SH、BW、SE。选择原色可移除调色，设置强度可在原色和效果之间混合。

## 精度与来源

[索尼创意外观](https://helpguide.sony.net/ilc/2420/v1/en/contents/0411B_creative_look.html)、[索尼图片配置文件 PP](https://helpguide.sony.net/di/pp/v1/en/contents/TP0000909106.html) 和 [Adobe Camera Matching](https://helpx.adobe.com/si/lightroom/desktop/edit-photos/edit-photos.html) 有不同的含义。读取最多 2 MiB TIFF 头部，通过 ExifIFD、MakerNote 找到 0xB020 字段，参考 [Sony 标签定义](https://github.com/exiftool/exiftool/blob/master/lib/Image/ExifTool/Sony.pm)。只识别部分文件记录的名称。未实现 PP 槽位、用户自定义参数、Log 转换、厂商原厂显影算法或 DCP/XMP 配置文件。索尼模拟采用自行设计的曲线，不能保证与机内、Imaging Edge 或 Lightroom 等同。

哈苏自然和徕卡经典移植自 [Hncs 的 MIT 许可代码](https://github.com/songjiun10-collab/Hncs/tree/513567c2b0eb44c159ebac74b0491bdcf823c377)，见 core/curve.py 和 brands 下对应品牌的 look.py。保留 Lab 亮度曲线及其参数，省略局部直方图均衡，用 33 阶三维表实现。哈苏曲线提升中暗部，徕卡曲线主要收敛高光、略抬黑位。它们是第三方近似效果，未做色卡校准。[MIT 声明](../app/src/main/assets/notices/Hncs-MIT.txt)随安装包提供。暖调负片、日光反转、银盐黑白为独立创作的风格。

## 自定义 LUT

在完整显影下选择 LUT，导入一份有使用权的 sRGB 三维 .cube 文件。支持 2 至 65 阶、红色通道变化最快、0–1 输入域、大小不超过 16 MiB。导入先检查维度、行数与有限数值，再用三线性插值调色。表仅用于当前编辑和本次任务，不会写入历史记录。文件无法自动判断所需色彩空间，避免使用为 S-Log 或其他特定输入设计的表。

## 本次验证

测试使用 [raw.pixls.us](https://raw.pixls.us/) 条目 6928 的 CC0 索尼 ILCE-7M4 无压缩 ARW。SHA-256 为 `626e1f3235e28f2c642814e0aefad404ea767c06943934db87d2b0072ba8e8b9`。原片未打入应用。Android 15 ARM64 模拟器识别 Vivid，导出 VV 鲜艳 7028 × 4688、机内 JPEG 7008 × 4672。用系统文件选择器导入一份红蓝互换的 2 阶 LUT，导出并重新读取 JPEG，核对通道变化和原片摘要。其他机型、压缩方式、定制参数和真机性能仍需实际样本。

启动弹窗使用模拟新版测试，已检查稍后、跳过、手动重查和下一版提示。实际 GitHub 接口返回旧的 latest 标签，不会触发升级。线上发布、由浏览器下载新正式版和同签名正式版覆盖安装仍待发布验证。

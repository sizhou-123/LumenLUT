# Android M1 色彩与显影核验

本机 Native 与 Windows Python 参考进行 JPEG 编码前对照，恒等 LUT 和非恒等 LUT 各 4680 组。报告见 dist/android-m1。C++ CTest 验证解析错误、尺寸、非有限数值、范围、未知空间和 0 强度基准。

LibRaw 0.21.4 的 src/tables/colorconst.cpp 明确提供 D65 XYZ 矩阵和白点，src/postprocessing/postprocessing_utils_dcrdefs.cpp 的 output_color=5 使用该矩阵。无需对结果再施加相机 RGB 到 XYZ 矩阵，也不应因 ICC PCS 常用 D50 就对这里额外执行 D50 转换。

raw_decoder.cpp 对齐既有 rawpy 设置。相机白平衡、黑电平扣除和传感器白电平缩放仍参与显影，关闭的是自动提亮和动态 maximum 调整。输出在 16 位表示范围裁切，后续 EV 不能恢复已裁切信息。M2 若需要更宽的曝光余量，应先设计并验证曝光预缩放，不能静默更改此基线。

真实 ILCE-7CM2 DSC01921.ARW 的 7040×4688×3 XYZ16 与 rawpy 完全一致，最大码值误差 0，源 SHA-256 未变。该样本 flip=0，本轮未实测旋转方向样本。代码沿用 LibRaw 自动方向，导出 EXIF Orientation=1 的端到端检查归入 M2。

本阶段完成本机 Native 验证和 Android 交叉编译。手机运行、SAF、相册导出和实际耗时为 UNVERIFIED_ON_HARDWARE。未进行手机硬件性能推断。

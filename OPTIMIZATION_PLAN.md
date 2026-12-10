# 图像管线优化计划（2026-12-04）

## 本轮：0.3.11

状态：以下四步已完成本地实现与验证；安装包和验收记录见 `dist/android-0.3.11-pipeline/`。真机验收尚未进行。

1. 预览直接返回内存像素，移除临时 JPEG 编码、磁盘写入和再次解码。仅预览改用无损中间数据，最终导出仍为原有 JPEG 管线。
2. 先显示 800 边长快速预览，再替换为 1600 边长精细预览。RAW 快速阶段使用半尺寸显影；精细和导出继续原有 AHD。缓存键隔离快速与精细结果，旧任务取消后不能覆盖新照片或新参数。
3. 像素调色分块并行，最多四线程；JPEG 编码保持按行顺序。临时块内存有上限，取消和错误必须收回全部工作线程。
4. 验证：原有单元及界面测试；真实 RAW 和 JPEG 导出逐字节对照；新预览颜色、方向、分级缓存和取消测试；同机前后计时；生成可安装 APK。

备份：`E:\song lutstudio\pipeline-work-20261204\before`。
手机实际流畅度、发热和峰值内存需要真机验收，电脑计时不能替代。

## 后续独立阶段

- GPU 调色：保留 CPU 回退，先验证四面体 LUT 插值和颜色一致性，再接入预览与导出。
- 局部高清：放大后仅生成当前视窗细节，限制纹理及缓存占用。
- 高光与饱和度：增加独立可选的新处理模式；旧预设沿用原算法，避免静默改变照片风格。

参考（官方资料，上一轮已核对）：

- [RawTherapee：快速预览和缓存](https://rawpedia.pixls.us/preferences/)
- [darktable：缓存、分块和局部处理管线](https://github.com/darktable-org/darktable/blob/master/dev-doc/pixelpipe_architecture.md)
- [Lightroom：显示、处理与导出 GPU 加速](https://helpx.adobe.com/lightroom-classic/desktop/technical-support/technical-issues/gpu-issues/lightroom-gpu-faq.html)

## 后续色彩算法升级蓝图（2026-12-07）

- 完整方案与分阶段路线图见 [docs/color-pipeline-upgrade-plan.md](docs/color-pipeline-upgrade-plan.md)（阶段 A～D，待启动）。

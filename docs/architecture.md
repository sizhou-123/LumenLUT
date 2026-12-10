# Phase 0 数据契约与架构

当前产品主线是 Android 本地照片 LUT 成片：Creators’ App 导入后，用户手动选择 ARW/JPEG 和 CUBE，调整并导出完整分辨率 JPEG。Windows 相机闭环及下方共享契约作为历史成果保留；Android 首版不包含相机直连、FTP 或自动监听。双方复用 `shared/` 下的色彩契约和黄金向量。

## 交换格式

全部文档使用 UTF-8、整数 `schema_version: 1`、带时区的 RFC 3339 时间和 Draft 2020-12。Schema 的绝对 ID 用于本地注册和引用解析。Python 校验器只从 `shared/` 加载，移动端接入时也应预注册这 4 个 Schema 与相机参数档，离线解析引用。校验接收的 JSON 时拒绝重复键和非有限数值。

| 契约 | 数据及语义 |
| --- | --- |
| `recipe.v1.json` | 源 LUT 的 SHA-256、明确的输入输出色彩空间、机身参数、白平衡及拍摄设置。PP 和 Creative Look 二选一。离线候选使用 `NONE` / `OFFLINE`，校准结果带会话 ID、来源和统计指标。 |
| `calibration_session.v1.json` | 一组同帧 ARW 与机内 JPEG 的摘要、实际 ISO/快门/光圈、目标与直出 Lab 样本及采样来源。Lab 使用 D65 白点，色卡分支要求 24 个样本。同一会话内的样本 ID 唯一。文件哈希和同帧关系由后续采集及导入流程验证。 |
| `surrogate_model.v1.json` | PP 与 Creative Look 独立模型。包含特征顺序、均值、尺度、有效域、RBF 系数、权重、输出偏置和残差方差。特征/输出名称在各自列表唯一，边界顺序和矩阵形状由语义校验补充。 |
| `camera_capability.v1.json` | Windows CrSDK 和 Android USB PTP/SDIO 复用格式。记录固件、传输方式、数据来源、属性读取能力、写入能力、写入回读结果，以及可选的逐 Gamma ISO 列表。 |

## 相机参数

- `camera_profiles/ilce_7cm2.json` 的 `$defs` 定义两个互斥参数空间及通用静态拍摄条件。`x-camera` 记录搜索和设备探测规则。
- PP 允许 PP1–PP11 作为项目候选。Sony 帮助手册的预设示例跳过 PP7–PP9，上机前须核实实际槽位。静态配方拒绝 PPLUT 与 S-Log2。Log/HDR 候选需显式启用，HLG 独立处理 Black Gamma 与 Color Mode。Knee Manual Slope 为 +5 表示关闭 Knee。
- Creative Look 要求 PP 关闭。BW/SE 配方省略 Saturation，DRO 归 Creative Look 管理。契约可保存符合格式的固件新增 Base Look 字符串，应用前必须查验当前机身能力。
- 白平衡微偏和 Knee Point 采用总规范的标称步长。能否应用以机身探测步进为准。手册公开了 Gamma 与 ISO 联动，ISO 数值由实测记录提供。后续优化器使用实测交集，或逐次切换后重验实际 ISO 和曝光。
- 真实写入必须绑定当前连接的 A7C II 和固件。只对 `HARDWARE_VERIFIED` 数据中已回读匹配的 `VERIFIED_WRITABLE` 属性开放自动写入，写入前仍须先保存快照，写后再次回读。未确认、只读或不支持的属性进入手动引导。测试中构造的能力文档只验证结构。

## 模型读取约定

先按 `features` 的顺序用 `(x - mean) / scale` 标准化。每个中心按标准化特征顺序存储，形状为 `中心数 × 特征数`。对中心 `c` 计算 `exp(-kernel_gamma × ||x - c||²)`。每行权重对应一个中心，每列对应一个输出。用激活值乘列权重后求和，再加对应输出的 `bias`。越界判断以标准化前的特征为准。每个输出记录残差方差作为不确定度的输入，越界时提示补充实拍。

## 黄金数据

- `identity_17.cube` 是 RGB 分量保持不变的 17³ 合成 LUT，红轴变化最快。生成器和测试固定 LF，以便 Windows 与 Android 使用同一 SHA-256。
- `color.v1.json` 包含解析可得的中性灰 XYZ/Lab 值，以及 Sharma、Wu、Dalal 发表的 CIEDE2000 测试数据子集。Phase 1 用这些参考值测试实际色差算法。
- `surrogate_model.sample.json` 及预测向量是人工构造的 RBF 数值样例。校准与能力样例标为 `SIMULATED`。

## 资料

- [Sony A7C II Picture Profile](https://helpguide.sony.net/ilc/2360/v1/en/contents/0412D_picture_profile.html)
- [Sony A7C II Creative Look](https://helpguide.sony.net/ilc/2360/v1/en/contents/0411B_creative_look.html)
- [Sharma 等人的 CIEDE2000 补充测试数据](https://hajim.rochester.edu/ece/sites/gsharma/ciede2000/)
- [JSON Schema Draft 2020-12](https://json-schema.org/draft/2020-12)


## Android M2 本地照片成片主线

Creators’ App 导入后，MainActivity 通过 SAF 将文件交给 SafImporter/LocalFiles。RequestGate 与 Native 任务标识共同控制取消和结果发布。Native image_pipeline 复用 color_core、raw_decoder 和 libjpeg-turbo，统一预览和全图渲染，按行编码 JPEG。ExifInterface 补充导出元数据，AlbumWriter 经 publishPendingImage 执行 MediaStore 创建、写入、发布或回滚。CUBE 持久保留，照片工作副本按 Activity 会话隔离和清理。旧 Windows 配方及相机控制架构作为已有功能保留。

## Android M3 编辑与反馈

保留 Gemini 灰色暗室布局。MainActivity 在 UI 线程快照渲染参数，单工作线程复用 M2 Native 渲染函数；滑块松手立即刷新，停顿 400 ms 后自动刷新，开始导出/导入/取消及销毁 Activity 时撤销待执行刷新。RequestGate 和 Native 任务令牌继续阻止旧预览、进度和失败回调覆盖新任务。

每张照片首次预览额外生成长边 1600 的基础显影对比图：相机白平衡、零 EV、零 LUT 强度，始终输出正常 sRGB，JPEG 不重复加入曝光调整。对比图只按照片缓存，调整 LUT/曝光/白平衡不会改变基准，切换照片清除。Compose 提供按住/松开和按钮固定两种对比方式；两个预览均为缩小图，完整照片留在 Native 堆。

失败只在当前请求有效时发布中文提示和重试动作；重试复用该次操作的参数快照，用户更改参数、取消或切换操作后清除旧重试。保存显示 Native 处理与 MediaStore 写入两个阶段以及不定进度条，不伪造百分比。输出空间仅允许明确的 sRGB/Rec.709 Gamma 2.4 代码，JPEG/Log 组合禁止预览和保存。

`EditorInteractionTest` 与既有 `StorageIntegrationTest` 组成 6 项可编译设备测试；手机执行和系统选择器手工验收属于 M4。安装及范围见 [M3 说明](android-m3-install-and-acceptance.md)。

## Android 0.3.2 导出质量与源文件信息

SavedSession 向后兼容地增加 jpegQuality（95/98/100，缺失或非法值回退 95）；每个 LUT 的空间元数据继续独立保存。MainActivity 在导出开始时快照质量，经 Kotlin NativeCore/JNI 传入 ImageParameters，libjpeg-turbo 设置实际量化质量，预览固定 95。保存完成后读取 JPEG 尺寸与字节数，发布 ExportReceipt。

inspectSourceFile 使用有界缓冲区后台扫描 JPEG 段和熵编码区，记录首幅 JPEG 的 EOI 边界、SOF 尺寸和 MiCamEdit 标记，支持多扫描 JPEG，不读取整个文件到 JVM 数组。源信息使用独立 RequestGate，切图和 Activity 销毁会取消旧扫描/回调。照片/LUT 导入仍先经 SAF 制作私有暂存副本，再由 ImportLibrary.add 移入持久库，完整尾部数据随副本保留，导出只生成当前成片。


## Android 0.3.4 色调微调

`QuickTone` 提供自然、柔和、鲜明、黑白四组对比度/饱和度值，不改变当前 LUT、曝光或 RAW 白平衡。`MainActivity` 快照两个参数后传递 `NativeCore.renderFile` → JNI → `ImageParameters` → `adjustTone`，预览和完整尺寸导出共享此链路。原图比较保持中性参数。

`adjustTone` 在 LUT 混合后的 sRGB 编码域工作：对比度围绕 0.5 缩放，再以 0.2126R + 0.7152G + 0.0722B 为灰度中心调整饱和度，最后 clamp。两个参数为 1 时直接返回原像素，保持旧版默认出图逐字节一致。对比度有效范围 0.5–1.5，饱和度 0–2；Native 拒绝 NaN/无限值/越界输入，会话加载采用中性默认和限幅。重置恢复调色参数但保留文件、LUT 空间与导出质量。高光已裁切的信息无法通过这些控件恢复。

本机测试见 dist/android-0.3.4；JVM 44 项、Native CTest 1/1、真实 JPEG 三组完整尺寸输出及黑白预览已通过。手机未连接，设备测试 APK 仅编译，M4 未开始。

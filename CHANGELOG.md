# 更新日志（Changelog）

本文件记录 **光匣 · LumenLUT**（原 Sony LUT Studio）的关键版本演进。更细粒度的开发过程与单轮验证证据见 [PROJECT_STATUS.md](PROJECT_STATUS.md) 与 [PHASE_HANDOFF.md](PHASE_HANDOFF.md)。

---

## [0.9.2] - 2026-12-21 · 正式 Release 签名、视频核心调色/起止裁剪与照片 M3 工作流

### 正式签名与发布工程
- 版本号升级至 **`0.9.2`（`versionCode = 30`）**，切换为独立正式 Release Keystore（APK Signature Scheme v3 验证通过，证书与口令隔离于仓库外）。
- 固化内部完整包（`LumenLUT-0.9.2-release.apk`）与公开纯净开源包（`LumenLUT-0.9.2-opensource-release.apk`，`-PexcludeBundledLuts=true`）双轨构建；新增结构化真机验收表 [`docs/HARDWARE_VERIFICATION_MATRIX.md`](docs/HARDWARE_VERIFICATION_MATRIX.md)。

### 视频核心调色、起止裁剪与导出可靠性
- **独立精简视频单 Pass Shader**（`GpuShaders.VIDEO_COLOR_GLSL` / `VideoGl.kt`）：支持多品牌 Log 输入空间（sRGB + 7 种品牌 Log）与一级校色（LUT 强度、曝光、对比度、高光、阴影、饱和度、自然饱和度、色温、色调），沿用「单滑块 + 横向参数栏 + 逐项眼睛隐藏」，保证预览/播放与 MP4 导出逐帧一致（隐藏项导出不生效）。
- **视频起止时间裁剪**（`VideoTrimRange`）：新增双滑块起止裁剪条与区间循环预览，导出按裁剪区间重基准单调 PTS。
- **导出可靠性与音轨兜底**：支持进度条、取消与失败重试；非 AAC 音轨导出时自动转码为 AAC 保留声音，杜绝静默丢音轨。

### 照片端 M3 工作流（按确认排序）
1. **批量套用与批量导出**（`BatchPhotoExport.kt`）：支持多选照片串行导出当前调色/LUT，内置内存释放、实时进度、取消与失败清单。
2. **可开关 RGB 直方图 / 亮度波形**（`ImageScope.kt`）：预览工具条支持 `直方图 → RGB → 波形 → 关` 切换，后台降采样计算不卡滑块拖动。
3. **LUT 批量/ZIP 导入与预设 JSON 备份**（`PresetBackup.kt`）：支持多文件 `.cube` / `.zip` 批量导入（含路径穿越防护）与版本化 `schemaVersion = 1` 预设 JSON 导出/导入备份。

---

## [0.9.1] - 2026-12-20 · 光匣双线合流（照片 + 视频双模式与单滑块/眼睛隐藏 UI）

- 合流「光匣 · LumenLUT」全品牌 RAW/广色域/7 种 Log 引擎与视频模式、单滑块+逐项眼睛隐藏 UI（导出不生效）。

---

## [0.9.0] - 2026-12-20 · 光匣 · LumenLUT 更名与全品牌相机/手机适配

### 品牌升级
- 更名为 **光匣 · LumenLUT**（桌面名称中文「光匣」、英文「LumenLUT」），**保留原包名 `studio.sonylut.android`** 支持覆盖升级并保留用户已导入的 LUT 与个人预设。
- 导出相册目录与文件名前缀更新为 `Pictures/LumenLUT` 与 `LumenLUT_*`；更新首页、开屏动画、调色台默认标题与空状态文案，全面去除 Sony 专属限制表述。

### 全品牌相机与手机适配
- **全品牌 RAW 解码与 EXIF**：新增 `PhotoFormats.kt` 统一管理 25 种 RAW 扩展名与文件头魔数校验，支持佳能 CR2/CR3、尼康 NEF/NRW、索尼 ARW/SRF/SR2、富士 RAF、松下 RW2、奥林巴斯 ORF、徕卡/宾得/哈苏/适马/手机 DNG/PEF/3FR/X3F 等；导出 EXIF 写入真实 `raw.make` 品牌；修复 `ImportLibrary.validId` 支持带数字扩展名；缺失 `cam_xyz` 时安全回退相机白平衡并限幅 `linearScale`。
- **手机格式与广色域 JPEG**：新增 `PhotoTranscoder.kt` 支持 HEIC/HEIF/HIF/PNG/WebP 自动转码为标准 sRGB JPEG 并保留 EXIF；支持无扩展名 URI 文件头嗅探；C++ 原生解码移除 sRGB-only 限制，支持 **Display P3 / Adobe RGB (1998)** ICC 自动转 sRGB。
- **7 种新增品牌 Log 色彩空间（C++ / GLSL 同步）**：新增 Canon Log 2/3、Nikon N-Log、Fujifilm F-Log / F-Log2、Panasonic V-Log、Apple Log，修复 `renderV2` 与 GPU Shader 中硬编码 S-Log3 的缺陷；保留原有 `v1` 索尼管线零回归（4680 组参考色块最大误差 `8.79676755e-10`）；输入空间条改为横向可滚动胶囊芯片。
- **系统相册分享/打开**：Manifest 新增 `singleTop` 与 `ACTION_SEND` / `ACTION_VIEW`，支持从手机相册或文件管理器直接分享/打开照片进入调色台。

---

## [0.8.2] - 2026-12-14 · Android 调色精度

- 调高饱和度时，沿 OKLab 色相方向缩小超出显示范围的色度，减少蓝紫等高饱和颜色偏色。主预览、柔光底图、局部蒙版和原生导出使用同一套映射。
- 修复高光滚降从关闭到极低强度时白色突然变暗的问题。默认档和 25% 以上的曲线保持原样。
- 让 RAW 加速表沿 RGB 轴采样，超出范围的颜色使用原始 XYZ 数据精算。颜色变化快的地方按需精算。JPEG 导出按工作线程复用相同输入色的计算结果。
- 保留 V1 路径。已有 V2 配方在高饱和区域和低强度高光滚降下会有变化。详见[验证记录](docs/android-0.8.2-precision.md)。

## [0.8.1] - 2026-12-09 · 阶段 D-1 深度审查修复与开源准备

### 修复与优化
- **GPU 离屏防崩与首次报错捕获**（`GpuPreviewController.kt`）：完善 `compileShader` / `linkProgram` 错误降级控制，为每个 FBO 校验 `GL_FRAMEBUFFER_COMPLETE`，并在首次启用柔光/红晕时捕获首帧 GL 错误。
- **GPU 缓存粒度拆分**（`GpuRenderState.kt`、`GpuPreviewController.kt`）：拆分 `GpuGradedSmallKey` 与 `GpuGlowKey`，拖拽柔光/红晕强度滑杆时直接复用离屏金字塔，不再整树重算。
- **缩图防闪烁降采样**（`GpuShaders.kt`、`GpuPreviewController.kt`）：`GLOW_GRADED_FRAGMENT_SHADER` 在离屏缩小倍比 > 1.5 时启用线性光空间 2×2 盒式平均。
- **C++ 导出对齐与单测补强**（`image_pipeline.cpp`、`phase_d_tests.cpp`）：统一 `renderImage()` 与瓦片/GLSL 像素中心坐标 `(x + 0.5) / w`，强制 `srgb.icc` 实测并校验多方向 EXIF 输出宽高。
- **氛围 UI 与历史栈细节**（`FilmEffectsPanel.kt`、`StudioEditor.kt`、`MainActivity.kt`）：离散类型/档位切换通过 `history.seal()` 独立入栈，放宽「重置氛围」启用条件。
- **开源仓库适配**：支持 `-PexcludeBundledLuts=true` 构建无内置 `.cube` 的公开发行版，缺失内置清单时安全降级并提示用户导入本地 `.cube`。

---

## [0.8.0] - 2026-12-09 · 阶段 D-1 胶片氛围滤镜（柔光 / 红晕 / 颗粒）

### 新增功能
- **C++20 光学柔光引擎**（`film_effects.h/.cpp`）：基于线性光域软膝高光提取与 5 级 13-tap Jimenez 降采样 / 9-tap Tent 上采样金字塔，支持 **关闭 / 黑柔 Black Mist / 白柔 White Mist / 暖黑柔 Warm Black Mist**（`1/8 · 1/4 · 1/2 · 1` 档位与范围/阈值/暖色偏色微调）。
- **独立胶片红晕（Halation）**：4 级红橙色散金字塔与强光灯芯保白保护，可与柔光自由叠加。
- **物理胶片颗粒（Film Grain）**：各向同性双八度颗粒 + 钟形明度密度包络 + 可选低饱和色彩颗粒，CPU 与 GLSL 使用逐位同构 `uint32` PCG 整数哈希。
- **OpenGL ES 3.0 离屏金字塔**：支持 `GL_RGBA16F` FBO 并在不支持时自动降级 `GL_RGBA8` + Reinhard HDR 编解码；未开启柔光/红晕时零额外 Pass。
- **「氛围」分页 UI**：扩展为 `色彩 / 色调 / 局部 / 氛围 / 白平衡 / 导出` 6 分页，完整接入会话持久化、个人预设、撤销重做与自动重置。

---

## [0.7.1] - 2026-12-09 · GPU 首帧同步死锁修复

### 修复
- 新增 `GpuPreviewLifecycle` 解耦参数推送（`shouldPushUniforms`）与首帧绘制回调，彻底解决 `0.7.0` 调色后预览画面冻结的循环死锁。
- 初始化阶段为纹理槽分配 1×1 合法占位纹理并增强 `EGL_CONTEXT_LOST` 自动 CPU 回退守卫。

---

## [0.7.0] - 2026-12-09 · 阶段 C（GPU 实时预览 / 烘焙导出 / 高清瓦片 / 开屏动画）与阶段 B 审查修复

### 新增与优化
- **OpenGL ES 3.0 GPU 实时预览**（`gpu/*`）：全量调色 + 8 层蒙版在 GPU 实时渲染，异常时自动回退 CPU 路径。
- **3D LUT 合并烘焙导出提速**（`baked_lut.h/.cpp`）：`33³`/`49³`/`65³` 感知立体表 + 65536 项 RAW16 shaper + 多线程取消感知烘焙。
- **视口 ROI 高清局部瓦片**（`ViewportTile.kt`、`image_pipeline.cpp`）：缩放 ≥ 1.75× 时裁剪渲染可见高清切片。
- **无干扰看图界面与光学开屏**：中性暗底衬托照片、独立 `36dp` 看图工具条、全屏暗室，以及 Sony α 光圈 × 3D 棱镜开屏动画。
- **阶段 B 深度修复**：修正 LibRaw 高光重建缩放冲突、S-Log3 滚降遗漏、导向滤波亮度与场景反复分析漂移等问题。

---

## [0.6.0] - 2026-12-07 · 阶段 A 修复与阶段 B（宽容度 + 智能场景分区蒙版）

### 新增与优化
- **双模式架构（`v1 经典` / `v2 进阶`）**：`v1` 严格零回归；`v2` 启用 Bradford 线性空间白平衡（含 JPEG 白平衡）、ACES 色域压缩、AgX 高光滚降、Sigmoid S 曲线、OKLab 自然饱和度/色彩密度与三组记忆色 HSL。
- **智能场景自动分区与渐变蒙版**：3 通道彩色导向滤波 + 320px 场景分析（地平线测地线天空、EM 主体、粗糙度抑制肤色、微观纹理植被、分位数高光/暗部）+ 线性/径向渐变（最多 8 层），支持边缘柔和（Feather）与显区高亮。
- **构建与 CI 优化**：引入 `ccache/sccache`、PCH 与 3-Job 并行 GitHub Actions CI。

---

## [0.3.11] - 2026-12-04 · 图像管线优化

- 移除预览临时 JPEG 磁盘读写，改为内存直传 Bitmap，采用 800→1600 两级预览与最多 4 线程分块导出。

---

## [0.3.5 - 0.3.10] - 2026-12-03 · 交互打磨与创作工具

- **0.3.10**：支持内置 LUT 安装账本与「恢复内置」逻辑。
- **0.3.9**：60 步撤销/重做、个人预设保存/套用、滑动对比、LUT 收藏/改名/分类/搜索。
- **0.3.8**：切换照片/LUT 自动重置参数与缩放，防止参数误串。
- **0.3.7**：Native `-O2`、ARM64 libjpeg-turbo SIMD 与 `pipeline_cache` 底图/LUT 缓存。
- **0.3.6**：1～8 倍双指缩放、双击放大与全屏沉浸暗室预览。
- **0.3.5**：照片预览与参数调节上下/左右分区，固定预览画布。

---

## [0.1.0 - 0.3.4] & [Phase 0 - Phase 3] - 2026-11 ~ 2026-12

- **Android 0.3.0 - 0.3.4（M1～M3）**：打通 LibRaw + libjpeg-turbo + sRGB ICC + MediaStore 导出、SAF 私有库、长按对比、JPEG 质量选择及基础色调微调。
- **Phase 0 - Phase 3（桌面端与共享契约）**：完成 4 份 JSON Schema、A7C II 参数档、Python LUT 离线分析引擎、Sony CrSDK C++20 通信桥及闭环校准优化器。

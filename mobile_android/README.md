# Sony LUT Studio Android（`0.8.2` / `versionCode 27`）

[0.8.2 调色精度与本机验证](../docs/android-0.8.2-precision.md)

Android 端面向 Sony α 摄影师（如 A7C II 经 Creators' App 导入手机后的本地成片流程）提供离线 16-bit RAW / JPEG 显影、四面体 3D LUT 套色、智能场景分区蒙版、光学柔光/胶片红晕/物理颗粒渲染、OpenGL ES 3.0 GPU 实时预览及全尺寸相册导出。

> 真实 Android 硬件交互、GPU 实机帧率、SAF 选择器与相册写入目前状态为 **`UNVERIFIED_ON_HARDWARE`**（本机 JVM、Paparazzi 截图、Native CTest 与签名/符号检查已全量通过，真机待实测）。

---

## 功能概览

### 1. 六大工作区面板

| 分页 | 核心能力 |
| :--- | :--- |
| **色彩** | 导入/切换照片与 `.cube` LUT、指定输入（`sRGB` / `S-Log3 S-Gamut3.Cine`）与输出（`sRGB` / `Rec.709`）空间、LUT 强度（`0%–100%`）、处理管线版本切换（`v1 经典` / `v2 进阶`）、个人预设管理与 LUT 收藏/分类整理 |
| **色调** | 线性曝光（EV）、对比度（`v2` 为胶片 Sigmoid S 曲线）、饱和度（`v2` 为 OKLab 自然饱和度与色彩密度）、局部高光 / 阴影（`O(N)` 彩色导向滤波）、快调风格（自然 / 柔和 / 鲜明 / 黑白）及肤色橙 / 天空蓝 / 植物绿三组记忆色 HSL |
| **局部** | 最多 8 层局部蒙版：支持自动场景识别（**天空、主体、肤色、植被、高光区、暗部区**）与手动**线性渐变 / 径向渐变**；每层独立控制曝光、对比度、饱和度、高光、阴影、冷暖、色调、边缘柔和（Feather）、反转与显区高亮预览 |
| **氛围** | 仅在 `v2 进阶` 生效：光学柔光滤镜（关闭 / 黑柔 Black Mist / 白柔 White Mist / 暖黑柔 Warm Black Mist，支持 `1/8 · 1/4 · 1/2 · 1` 物理档位与范围/阈值/暖色微调）、独立胶片红晕（Halation）、物理胶片颗粒（含可选色彩颗粒） |
| **白平衡** | 支持 **RAW 与 JPEG** 线性空间色温（2000–10000 K）与色调微调（`v2` 使用 Bradford 色适应矩阵，RAW 保留相机白平衡模式） |
| **导出** | JPEG 质量选择（`95 / 98 / 100`，`4:4:4` 无色度抽样）、源文件规格与 MiCamEdit 尾部信息扫描、全尺寸保存至系统相册 `Pictures/SonyLUTStudio`（MediaStore pending 事务 + sRGB ICC + EXIF 复制）与导出回执 |

### 2. 看图、对比与创作辅助

- **看图工具条与手势**：单指拖动、双指缩放（`1×–8×`）、双击放大/复原、长按看原图、固定对比按钮、可拖拽竖线**滑动对比**、全屏沉浸暗室预览。
- **视口高清局部瓦片（Stage C2）**：放大 ≥ `1.75×` 且原图分辨率高于 1600px 预览图时，按可见 ROI 裁剪渲染高清局部切片。
- **60 步撤销 / 重做**：合并连续滑动手势，支持离散开关封口与分支覆盖；切换照片或 LUT 时自动恢复默认调节并重置缩放，防止参数误串。
- **光学开屏动画**：支持 API 29–30 零闪白过渡、API 31+ 动态光圈矢量图标及 Compose `OpticalSplashOverlay`（点击可跳过，与会话恢复并行）。

---

## 代码模块结构

```text
mobile_android/app/src/main/
├── java/studio/sonylut/android/
│   ├── MainActivity.kt              # 主控编排、请求令牌门控 (RequestGate)、会话/历史/导出调度
│   ├── StudioEditor.kt              # 自适应竖/横屏编辑器、6 分页栏与无干扰看图工具条
│   ├── StudioDesignSystem.kt        # 通透极简风色彩系统、OpticalDialSlider 与定制图标
│   ├── FilmEffectsPanel.kt          # 「氛围」面板（柔光 / 红晕 / 颗粒）
│   ├── LocalMaskPanel.kt            # 「局部」8 层智能分区与渐变蒙版面板
│   ├── ImportedLibraryPanel.kt      # 照片与 LUT 私有库管理、收藏/分类/搜索/恢复内置
│   ├── PhotoPreview.kt              # 预览画布、滑动对比、缩放/平移与全屏暗室
│   ├── NativeCore.kt                # 16 个 JNI 原生接口声明
│   ├── ImportLibrary.kt             # SAF 流式导入、私有库账本、内置 LUT 按需安装
│   ├── CreativeSettings.kt          # SavedSession、PersonalPreset 持久化与兼容性回退
│   ├── CreativeTools.kt             # 60 步 EditHistory 撤销/重做栈
│   ├── AlbumWriter.kt               # MediaStore pending 写入、回滚与 EXIF 元数据复制
│   ├── SplashScreenOverlay.kt       # 光学光圈 × 3D 棱镜开屏动画
│   └── gpu/
│       ├── GpuPreviewController.kt  # GLSurfaceView ES 3.0 渲染循环、RGBA16F/RGBA8-HDR 降级与 5 级离屏金字塔
│       ├── GpuShaders.kt            # 四面体 3D LUT、Bradford WB、OKLab、蒙版及 Jimenez/Tent 柔光着色器
│       ├── GpuRenderState.kt        # GpuPreviewLifecycle 与细粒度缓存键 (GpuGlowKey / GpuGradedSmallKey)
│       ├── GpuPreviewSurface.kt     # Compose 与 GLSurfaceView 桥接视图
│       └── ColorMath.kt             # 矩阵与色温转换辅助
└── cpp/
    ├── jni_bridge.cpp               # 16 个 JNI 导出符号与任务取消桥接
    ├── image_pipeline.cpp/.h        # 解码缓存、800→1600 预览、ROI 瓦片、分块多线程全尺寸导出
    ├── color_core.cpp/.h            # v1 基准管线 + v2 线性白平衡/色域压缩/Sigmoid/OKLab/AgX/HSL
    ├── raw_decoder.cpp/.h           # LibRaw 0.21.4 解码（v1 XYZ16 / v2 高光重建与动态余量）
    ├── guided_filter.cpp/.h         # O(N) 彩色导向滤波
    ├── scene_masks.cpp/.h           # 320px 测地线天空/EM 主体/肤色/植被/分位数高光阴影识别
    ├── baked_lut.cpp/.h             # 33³/49³/65³ 合并烘焙 LUT 加速全尺寸导出
    ├── film_effects.cpp/.h          # 黑柔/白柔/暖黑柔、灯芯保白红晕、PCG 确定性钟形颗粒
    └── pipeline_cache.cpp/.h        # LUT 与预处理底图缓存
```

---

## 构建与测试

### 开源公开版（不含第三方内置 `.cube`）

```bash
cd mobile_android
gradle :app:testDebugUnitTest :app:verifyPaparazziDebug :app:assembleDebug -PexcludeBundledLuts=true
```

### 本地携带自定义内置 LUT 构建（可选）

将 `.cube` 文件与 `index.tsv` 放入 `app/src/main/assets/bundled-luts/`（参考该目录下 `README.md`），然后运行：

```bash
cd mobile_android
gradle :app:testDebugUnitTest :app:verifyPaparazziDebug :app:assembleDebug
```

若仅需在真机安装调试包，可使用 `-PabiFilter=arm64-v8a` 跳过 `x86_64` ABI 编译以缩短构建耗时。更多跨平台环境说明见 [构建与测试指南](../docs/BUILD_AND_TEST.md)。

---

## 第三方开源许可

详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)：
- **LibRaw 0.21.4**（`CDDL-1.0`）：源码位于 `third_party/LibRaw/`，许可文本同步打包至 `app/src/main/assets/licenses/`。
- **libjpeg-turbo 3.0.4**（`IJG / BSD / zlib`）：源码位于 `third_party/libjpeg-turbo/`，许可文本同步打包至 `app/src/main/assets/licenses/`。
- **AndroidX / Kotlin / Jetpack Compose**（`Apache-2.0`）、**JUnit 4.13.2**（`EPL-1.0`）。

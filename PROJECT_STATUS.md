# 光匣 · LumenLUT 项目状态

## 光匣 · LumenLUT v0.9.2（正式 Release 签名 + 视频核心调色/起止裁剪 + 照片 M3 工作流 · `versionCode 30`）· 2026-12-21

- **正式 Release 签名与双轨构建**：
  - 升级版本号至 **`0.9.2` / `versionCode = 30`**（包名保持 `studio.sonylut.android`）；
  - 接入仓库外独立正式 Release Keystore（`E:\song lutstudio\signing\lumenlut-release.jks`，证书 SHA-256 `e86039e73762367eb3ba83eaff2308225d2f470e74a44ea4a43d2c0f38308b32`），`apksigner` v3 签名校验通过，`.gitignore` 增加 `*.jks / *.keystore / *.p12 / signing.properties` 隔离；
  - 产出双轨正式签名包：内部完整包 `dist/android-0.9.2-lumenlut/LumenLUT-0.9.2-release.apk`（`30.74 MiB`，含 11 份本地 LUT）与公开纯净开源包 `dist/android-0.9.2-lumenlut/LumenLUT-0.9.2-opensource-release.apk`（`23.57 MiB`，`0` 份 `.cube`），均含 `arm64-v8a` + `x86_64` 双 ABI；
  - 新增结构化真机验收表 [`docs/HARDWARE_VERIFICATION_MATRIX.md`](docs/HARDWARE_VERIFICATION_MATRIX.md)。
- **视频核心调色 + 起止裁剪 + 导出可靠性**（`VideoGrading.kt`、`GpuShaders.VIDEO_COLOR_GLSL`、`VideoGl.kt`、`VideoPreview.kt`、`VideoExport.kt`、`VideoEditor.kt`）：
  - 抽离视频独立精简单 Pass OES 着色器（不引入照片端蒙版/引导图/瓦片），支持 **多品牌 Log 输入空间**（sRGB + 7 种品牌 Log）与 **一级校色**（LUT 强度、曝光、对比度、高光、阴影、饱和度、自然饱和度、色温、色调），沿用「单滑块 + 横向参数栏 + 逐项眼睛隐藏」，预览、播放与 MP4 导出逐帧一致（隐藏项导出不生效）；
  - 新增 **视频起止时间裁剪**（`VideoTrimRange` + 双滑块裁剪条，预览在裁剪区间内自动循环，导出按区间裁剪并重基准单调 PTS）；
  - 补强导出可靠性：进度条/取消/失败重试，**非 AAC 音轨自动转码为 AAC 保留声音**（禁止静默丢音轨）；
  - 补齐纯 Kotlin CPU 参考实现 `VideoColorReference`，覆盖全部 9 种色彩空间往返、单调性与眼睛隐藏单测。
- **M3 照片端三项工作流（按已确认排序）**：
  1. **批量套用与批量导出**（`BatchPhotoExport.kt`）：「导出」页新增批量队列弹窗，支持全选可用/清空、按当前生效参数（隐藏项不生效）串行导出至 `Pictures/LumenLUT`（逐张释放临时文件防 OOM）、实时进度、取消与失败清单；
  2. **可开关 RGB 直方图 / 亮度波形**（`ImageScope.kt`）：预览工具条新增 `直方图 → RGB → 波形 → 关` 开关（默认关闭，后台降采样计算不卡拖动，含高光/暗部裁切提示）；
  3. **LUT 批量/ZIP 导入与预设 JSON 备份**（`PresetBackup.kt`、`CreativeTools.kt`）：支持多文件 `.cube` 及 `.zip`（含路径穿越防护）批量导入；支持版本化 `schemaVersion = 1` 个人预设 JSON 导出/导入备份（完整保留 `hiddenParams`、按 `lutId`/`lutName` 自动回退匹配、忽略未知未来字段）。
- **全量验证**：
  - Native CTest **7/7** 通过（`25.48s`）；
  - Android JVM 单元测试 + Paparazzi 截图验证 **145/145**（0 失败 / 0 错误 / 0 跳过），已目视核查 4 张新增渲染图（`videoGradingPanelWithTrimAndHidden`、`photoEditorWithHistogramScope`、`photoEditorWithWaveformScope`、`exportTabWithBatchCard`）；
  - `aapt2` 与 `apksigner verify` v3 正式签名校验通过；
  - **UNVERIFIED_ON_HARDWARE**：本机无真机连接，实机验收项见 `docs/HARDWARE_VERIFICATION_MATRIX.md`。

## 光匣 · LumenLUT 更名与全品牌相机/手机适配（Android 0.9.0 / versionCode 28）· 2026-12-20

- **品牌更名与覆盖升级**：软件显示名称更名为 **光匣 · LumenLUT**（中文桌面图标「光匣」、英文「LumenLUT」），**保留原包名 `studio.sonylut.android`** 以便老用户覆盖升级并完整保留已导入 LUT、照片库和个人预设；导出相册目录与文件名前缀改为 `Pictures/LumenLUT` 与 `LumenLUT_*`。
- **全品牌相机与手机 RAW 兼容**：前端统一收口到 `PhotoFormats.kt`（支持 `ARW/SRF/SR2/CR2/CR3/CRW/NEF/NRW/RAF/RW2/RAW/ORF/DNG/PEF/3FR/FFF/SRW/X3F/IIQ/RWL/ERF/DCR/KDC/MRW/MOS`），`ImportLibrary.validId` 放宽支持带数字扩展名（如 `.cr2/.cr3/.rw2/.3fr/.x3f`）；`raw_decoder.cpp` 新增 `make` 字段写入真实相机/手机品牌 EXIF，缺失 `cam_xyz` 时安全回退相机白平衡并将 `linearScale` 限幅至 `[1, 16]`；`MainActivity.kt` 全部 12 处 `arw` 判断改为 `PhotoFormats.isRawFile(...)` 并对 `ExifInterface` 加异常保护。
- **手机常见格式与广色域支持**：支持导入 **HEIC / HEIF / HIF / PNG / WebP**（通过 `PhotoTranscoder.kt` 基于 `ImageDecoder` 转标准 sRGB JPEG 并保留关键 EXIF 与归一化方向）；支持无扩展名 URI 文件头魔数嗅探；C++ `image_pipeline.cpp` 移除 `"Only sRGB JPEG profiles are supported"` 硬报错，内置 **Display P3 / Adobe RGB (1998)** ICC 自动转 sRGB（预览、导出、局部瓦片三路一致）。
- **多品牌 Log 输入色彩空间（C++ 与 GLSL 同步）**：在保留原有 `0=sRGB`、`1=Sony S-Log3 / S-Gamut3.Cine`、`2=Rec.709 / Gamma 2.4` 逐比特不变的前提下，新增 `3=Canon Log 2`、`4=Canon Log 3`、`5=Nikon N-Log`、`6=Fujifilm F-Log`、`7=Fujifilm F-Log2`、`8=Panasonic V-Log`、`9=Apple Log`（公式与 D65 矩阵经项目 `.venv` `colour 0.4.6` 核对）；修复 `color_core.cpp` 的 `renderV2` 与 `GpuShaders.kt` 的 `evalV2ColorAt` 中硬编码 S-Log3 的缺陷；调色台输入空间条升级为横向可滚动单排胶囊芯片。
- **系统相册分享/打开集成**：`AndroidManifest.xml` 增加 `singleTop` 与 `ACTION_SEND` / `ACTION_VIEW` intent-filter；`MainActivity.kt` 支持从其他相册或文件管理器分享/打开照片后直接导入并进入调色台（跳过开屏）。
- **去 Sony 化界面文案**：更新首页标题（`光匣 · LumenLUT`）与副标（`RAW / HEIC / JPEG / PNG`）、开屏动画（`RAW · LOG` / `LumenLUT` / `光匣 · RAW / PHOTO / 3D LUT`）、编辑器默认标题、空状态提示与导出目录说明。
- **全量验证**：
  - Native CTest **7/7** 通过（含新增 7 种品牌 Log 空间往返/色域压缩/渲染与 Display P3 / Adobe RGB ICC JPEG 端到端测试）；
  - `v1` 4680 组参考色块最大绝对误差 `8.79676755e-10`（`< 1e-4`，零回归）；
  - Android 全量构建与测试（`build_android_fast.ps1 -Mode full`）：JVM 单元测试 + `:app:verifyPaparazziDebug` 共 **108/108**（0 失败 / 0 错误 / 0 跳过，63.892s）；已目视检查 8 张关键快照（`importHome`、`fullAtelierWithLutFilmstrip`、`splashAct3WordmarkReady`、`xiaomiSourceAndExportReceipt`、`smallScreenWithLargeText`、`landscapeWithPreview`、`selectedRaw`、`emptyEditor`）；
  - `apksigner` v2 签名校验通过（1 个签名者），`arm64-v8a` 与 `x86_64` 的 `libsony_lut.so` 均导出全部 **16** 个 JNI 符号。
- **交付**：`dist/android-0.9.0-lumenlut/LumenLUT-0.9.0-debug.apk`（**35.47 MiB**，`37,192,746` 字节，SHA256 `0639ff8f6e96da3090fdfd273d5a1feefa9041d7270c86914d063800cbf3eca1`）及 `LumenLUT-0.9.0-androidTest.apk`（**2.67 MiB**，`2,802,286` 字节，SHA256 `21cdbca2dae75373b8cff9d1adccb2e51a41eff04ec36598336b35cac12f8d49`），同目录含 `vectors-report.json`、`build.log` 与预览图。
- **UNVERIFIED_ON_HARDWARE**：本机无真机连接，各品牌手机实机分享/打开、HEIC 转码耗时、多品牌真实 RAW 样片解码与 GPU 实时帧率仍待真机实测验收。

## Android 0.8.2 本地调色优化 · 2026-12-14

版本号 27。GitHub 公开包在 `dist/github-release-v0.8.2/SonyLUTStudio-0.8.2-debug.apk`，不附带第三方 LUT。本轮改动覆盖 V2 色域映射、较低强度的高光滚降、RAW 和 JPEG 加速表，未改桌面端。原生 7 组、V1 向量 4,680 组和 Android 本地 101 项测试通过。详见[调色验证与耗时对照](docs/android-0.8.2-precision.md)。尚未在手机上实测。

## 阶段 D-1 深度审查修复（Android 0.8.1 / versionCode 26）· 2026-12-09

- **范围与约束**：针对 `0.8.0` 阶段 D-1 深度审查发现的 6 项问题集中修复并升级 Android 至 `0.8.1 / versionCode 26`；未改动 `desktop_windows/`，所有变更仅保留在 E 盘主仓库与 D 盘工具链目录。
- **核心修复项**：
  1. **GPU 离屏初始化崩溃风险与首开 GL 错误漏检**（`gpu/GpuPreviewController.kt`）：为 `compileShader` / `linkProgram` / `buildProgramFromSources` 增加 `triggerFallbackOnErr` 控制，避免 `ensureGlowPrograms()` 多个 shader 编译失败时在已销毁上下文上继续调用 GL；`ensureGlowTargets()` 为每个 FBO 校验 `GL_FRAMEBUFFER_COMPLETE` 与 `glGetError()`；`drawFrame()` 通过 `mainNeedsGlowErrorCheck` 在用户后续首次开启柔光/红晕时同样捕获首帧 GL 绘制错误。
  2. **GPU 缓存粒度拆分**（`gpu/GpuRenderState.kt`、`gpu/GpuPreviewController.kt`）：拆出 `GpuGradedSmallKey`，并从 `GpuGlowKey` 中移除 `diffusionStrength` 与 `halationStrength` 连续浮点；拖拽强度滑杆时复用已生成的离屏降采底图与柔光/红晕金字塔，`renderGlowPyramid` 按需增量重绘子金字塔。
  3. **`GLOW_GRADED_FRAGMENT_SHADER` 缩图防点采样闪烁**（`gpu/GpuShaders.kt`、`gpu/GpuPreviewController.kt`）：新增 `uBaseTexelSize` 与 `uBaseDownsample2x2`，在离屏缩小倍比 > 1.5 时于线性光空间执行 2×2 盒式降采样平均，避免点光源/高光细线在缩图过程中丢失。
  4. **C++ 导出像素中心对齐与强制 ICC 单测**（`image_pipeline.cpp`、`phase_d_tests.cpp`）：修复 `renderImage()` 中 `applyFilmEffectsPixel` 改用与 `renderPreviewTile()`/GLSL 一致的像素中心坐标 `(x + 0.5) / outWidth`、`(y + 0.5) / outHeight`；修复 `phase_d_tests.cpp` ICC 路径改从 `__FILE__` 定位真实 `assets/srgb.icc` 并强制校验，增加 `orient=1/6/8` 导出 JPEG 宽高校验。
  5. **「氛围」UI 与撤销历史细节优化**（`FilmEffectsPanel.kt`、`StudioEditor.kt`、`MainActivity.kt`）：面板启用条件与其余面板对齐为 `state.canRender && !state.busy`；「重置氛围」按钮启用条件放宽至 `film != FilmEffectsState()`（可在参数非默认但强度为 0 时归位）；离散类型/档位 chip 切换传入 `key = null` 并在 `MainActivity` 中通过 `history.seal()` 独立入栈，同时避免 `key == null` 无谓重算 `guidedField`。
  6. **单元测试补强**：`PhaseDSettingsTest.kt` 补充 `EditHistory.seal()`、`GpuGradedSmallKey` 与 `GpuGlowKey` 强度拖拽复用/子键失效校验。
- **全量验证（全部在最终改动后实测通过）**：
  - Native CTest **6/6**（`19.87s`，含真实 `srgb.icc` 导出的 `phase_d_film_effects`）；
  - `v1` 4680 组黄金向量最大误差 `8.79676755e-10`（`< 1e-4`）；
  - Python 回归 **150 passed**（1 warning，`22.79s`）；
  - Android 全量构建与测试（`build_android_fast.ps1 -Mode full`）：JVM 单元测试 + `:app:verifyPaparazziDebug` 共 **101/101**（0 失败 / 0 错误 / 0 跳过）；
  - `apksigner` v2 签名校验通过（1 个签名者），`arm64-v8a` 与 `x86_64` 的 `libsony_lut.so` 均导出全部 **16** 个 JNI 符号。
- **交付**：`dist/android-0.8.1-phase-d-fix/SonyLUTStudio-0.8.1-debug.apk`（**34.9 MiB**，`36,590,223` 字节，SHA256 `2bf00354dd8cc2c28d7512a5a3765ac558c8e725e7201dee48d39c38c4f3ac71`）与 `SonyLUTStudio-0.8.1-androidTest.apk`（**2.67 MiB**，`2,802,286` 字节，SHA256 `3acade75dd1e08619610c42cb6214ab1e9555b9d6feaf6b6e6590a39207e395b`），以及 `vectors-report.json` 与 `build.log`。
- **UNVERIFIED_ON_HARDWARE**：当前无真机连接，手机端 GPU 离屏 2×2 降采样与缓存增量帧率、首次开启柔光/红晕的驱动行为及实拍真机导出耗时尚待真机验证。

## 阶段 D-1（光学柔光黑柔/白柔/暖黑柔、胶片红晕与物理颗粒 · Android 0.8.0 / versionCode 25）· 2026-12-09

- **核心交付与范围**：按用户要求集中落地 Android 端胶片氛围滤镜（暂不做 PC 端，阶段 D-2 搁置，未改动 `desktop_windows/`）。所有新增与改动保持在 E 盘项目目录及 D 盘工具链目录。
- **C++ 原生光学与颗粒引擎**（`film_effects.h/.cpp`、`image_pipeline.h/.cpp`、`jni_bridge.cpp`）：
  - **光学柔光滤镜**（**关闭 / 黑柔 Black Mist / 白柔 White Mist / 暖黑柔 Warm Black Mist**）：线性光域二次软膝高光提取 + 5 级 13-tap Jimenez 降采样 & 9-tap Tent 上采样金字塔（按图像短边归一化尺度，保证 1600px 预览与 33MP 导出与放大局部瓦片一致）；支持 `1/8 / 1/4 / 1/2 / 1` 物理档位与强度、光晕范围、高光阈值及暖色偏色细调；黑柔采用暗部黑位保护与能量守恒压缩，避免暗部发灰与高光死白；白柔增加柔和微反差软化与克制暗部提亮；
  - **独立胶片红晕（Halation）**：4 级紧密/中距红橙色散金字塔 + 强光中心灯芯保白保护，可与柔光滤镜自由叠加；
  - **物理胶片颗粒（Film Grain）**：归一化图像坐标各向同性双八度颗粒 + 胶片光密度钟形明度包络（中间调显著、纯黑纯白衰减）+ 可选低饱和色彩颗粒，采用与 GLSL 逐位同构的无状态 `uint32` PCG 整数哈希；
  - **性能优化**：`film_effects.cpp` 引入 sRGB↔线性（4096 项）及颗粒钟形包络（1024 项）线性插值查表；本机 `phase_d_probe` 测速 `DSC01921.ARW`（7040×4688）全尺寸导出基准 `5292.28 ms -> 8318.05 ms`（叠加暖黑柔+红晕+颗粒三项全开仅 `1.57x` 开销，此为桌面主机耗时，非手机实测）。
  - **兼容与安全**：仅在 `v2 进阶` 生效，`v1 经典` 严格零回归；复用 `phaseBParams` 扩展为 24 项数组（向后兼容 13 项调用，原有 16 个 JNI 符号签名零变更）；修复 `useBaked && needGuided` 分支并入统一后润色收敛路径，确保全尺寸导出/局部瓦片/预览全路径一致。
- **OpenGL ES 3.0 GPU 实时管线升级**（`gpu/GpuRenderState.kt`、`gpu/GpuShaders.kt`、`gpu/GpuPreviewController.kt`）：
  - 新增按需 5 级离屏 FBO 光学金字塔（`GLOW_GRADED` + `GLOW_EXTRACT` + 13-tap `PYRAMID_DOWNSAMPLE` + 9-tap `PYRAMID_UPSAMPLE`），使用 `GpuGlowKey` 脏标记缓存（缩放/平移/原图对比/滑屏对比/调颗粒均不重算离屏金字塔）；
  - 启动时探测 `GL_RGBA16F` FBO 完整性，不支持时自动降级 `GL_RGBA8` + Reinhard HDR 编解码（`GpuHdrCodec`），任意异常自动触发 `triggerFallback` 回退 CPU；柔光与红晕均关闭时 0 额外 FBO/Pass。
- **UI 与持久化**（`PhaseDModels.kt`、`FilmEffectsPanel.kt`、`StudioEditor.kt`、`ImportLibrary.kt`、`CreativeSettings.kt`、`MainActivity.kt`）：
  - 新增独立 **「氛围」** 分页（6 分页栏：`色彩 / 色调 / 局部 / 氛围 / 白平衡 / 导出`，小屏大字体与标准屏均无换行/截断），延续通透极简风与 `OpticalDialSlider` 手感；
  - 完整接入 `SavedSession`、`PresetStore`（兼容缺少 `film.*` 的旧会话/旧预设）、60 步撤销重做、换照片/换 LUT 自动重置及全局重置。
- **全量验证**：
  - Native CTest **6/6**（含 `phase_d_film_effects`）；
  - `v1` 4680 组黄金向量最大绝对误差 `8.79676755e-10`（`< 1e-4`）；
  - Python 回归 **150 passed**（1 warning，20.21s）；
  - Android JVM 单元测试 **101/101**（含 `PhaseDSettingsTest`）+ `:app:verifyPaparazziDebug` 全通过（0 失败/0 跳过），已目视检查夜景与 `DSC01921.ARW` 对照图、`preview-editor.png`、`SmallStudioScreenshotTest` 与 `PhaseDScreenshotTest` 完整面板；
  - `apksigner` v2 签名校验通过，`arm64-v8a` / `x86_64` 均导出全部 16 个 JNI 符号。
- **交付**：`dist/android-0.8.0-phase-d/SonyLUTStudio-0.8.0-debug.apk`（**34.9 MiB**，SHA256 `6038f58a82cff96e2f6dfbe996249f1c0463143e969b8be4d18cf958d0b11326`）、`SonyLUTStudio-0.8.0-androidTest.apk`（**2.67 MiB**，SHA256 `3acade75dd1e08619610c42cb6214ab1e9555b9d6feaf6b6e6590a39207e395b`）、样张对照图（`comparisons/`）、UI 渲染图与 `vectors-report.json`。基线备份：`E:\song lutstudio\phase-d-work-20261209\before\`。
- **UNVERIFIED_ON_HARDWARE**：本机无真机连接，手机端 GPU 离屏金字塔帧率、EGL `RGBA16F`/`RGBA8-HDR` 实际驱动适配、真机 33MP 导出耗时与触控交互仍待真机实测验收。

## GPU 首帧同步死锁修复（Android 0.7.1 / versionCode 24）· 2026-12-09

- **问题根因与修复**：
  - 修复 `0.7.0` 调整任何调色参数后预览画面完全冻结的严重缺陷：`MainActivity.syncGpuUniforms()` 原先检查 `if (!gpuPreviewActive) return`，而 `gpuPreviewActive` 依赖 `gpuFrameDrawn == true`，但 `GpuPreviewController.drawFrame()` 又依赖 `latestSnapshot != null` 才能绘制并触发 `reportFrameDrawn(true)`，形成循环死锁；同时 `parameterChanged()` 回退 `render(false)` 后因 `edges.isEmpty()` 且 `preview != null` 跳过 CPU 渲染并再次调用无操作的 `syncGpuUniforms()`，导致预览永远卡在初始图。
  - 新增 `GpuPreviewLifecycle`（`gpu/GpuRenderState.kt`）将参数推送（`shouldPushUniforms`）与首帧绘制状态解耦；`MainActivity.kt` 改用 `shouldPushUniforms` 与 `isGpuLiveForCurrentAssets()` 驱动 GPU 参数/蒙版/缩放/撤销重做同步，并在 `onReadyChanged`、无表面兜底 CPU 回退及切换照片重置缩放上补齐守卫。
  - 加固 `GpuPreviewController.kt`：初始化时为 5 个纹理槽分配合法 1×1 / 1×1×1 占位存储避免严格 ES 3.0 驱动采样未完整纹理，检查纹理上传与首帧 `glDrawArrays` 的 `glGetError()` 及 `eglSwapBuffers` `EGL_CONTEXT_LOST` 并在异常时自动降级 CPU。
- **验证**：Android JVM 单元测试 **97/97**（含新增 `GpuPreviewLifecycle` 6 种初始化时序与边界测试，0 失败/0 跳过）+ `:app:verifyPaparazziDebug` 全量截图验证通过，`SonyLUTStudio-0.7.1-debug.apk`（**34.68 MiB**，SHA256 `2807c525f121a4dbdbad61cba418b71f56936a6607a954944329852f03aa0e6a`）已交付至 `dist/android-0.7.1-gpu-fix/`，`apksigner` 校验通过。
- **UNVERIFIED_ON_HARDWARE**：本机无真机连接，手机真机 GPU 实时调参、EGL 渲染和降级切换仍待安装新包实机验证。

## 阶段 B 深度审查修复与阶段 C（GPU 实时预览 / LUT 烘焙导出 / 视口高清瓦片）· 2026-12-09

- 当前 Android **0.7.0 / versionCode 23**。
- **阶段 B 审查修复（6 项）**：
  - `raw_decoder.cpp`：移除 `highlightRecovery == true` 时与 `LibRaw::blend_highlights()` 冲突的 `exp_correc = 1 / exp_shift = 0.5f / exp_preser = 1.0f`，保留 `p.highlight = 2` 并简化 `linearScale = 1.0 / minPre`（`DSC01921.ARW` 实测 `linearScale = 2.4541`、中间调均差 `2.84284e-05`、`max v2 scaled = 0.695319`）。
  - `color_core.cpp`：修复 `renderV2` 的 `Space::Slog3` 分支在 `cube.apply()` 之后漏掉线性 sRGB 高光柔和滚降的问题。
  - `image_pipeline.cpp`：修复 `guidedField` 未对齐 LUT 后亮度、`analyzeSceneMasks` 传入已调色像素导致反复分析漂移的问题，并将 320px 分析图下采样升级为精确区域平均；`scene_masks.cpp` 修复 `exposure <= 0` 时的连续高光柔降门槛跳变。
  - `MainActivity.kt` / `LocalMaskPanel.kt` / `cache_tests.cpp`：修复自动分区与几何蒙版切换 `v1 -> v2` 时未刷新预览、达 8 层上限静默丢弃几何蒙版、径向渐变边缘翻转与线性渐变滑块方向翻转，补全 `cache_tests.cpp` 异常兜底返回码。
- **阶段 C 实现**：
  - **C1 3D LUT 烘焙导出提速**（`baked_lut.h/.cpp`）：`33³`/`49³`/`65³` 感知立体表 + 65536 项 RAW16 shaper + 多线程取消感知烘焙，接入大图导出；`phase_c_probe` 本机测速（非手机实测）：`DSC01921.ARW`（7040×4688）中位数 `19787.1 ms -> 7444.71 ms`（**2.66x**，`meanDiff=0.174425/255`），同尺寸 JPEG 中位数 `13143.6 ms -> 2155.95 ms`（**6.10x**，`meanDiff=0.119~0.169/255`）。
  - **C2 放大视口 ROI 高清局部瓦片**（`pipeline_cache.h/.cpp`、`image_pipeline.cpp`、`ViewportTile.kt`、`PhotoPreview.kt`）：缩放 ≥ 1.75× 且原图高于预览时裁取可见 ROI 瓦片，经 `phase_c_tests` 校验 EXIF `orient=1/6/8` 均差 `0.014 ~ 0.021 / 255`。
  - **C3 OpenGL ES 3.0 GPU 实时预览与自动降级**（`jni_bridge.cpp`、`NativeCore.kt`、`gpu/*`、`StudioEditor.kt`、`MainActivity.kt`）：GLSurfaceView ES 3.0 实时渲染全量调色 + 8 层蒙版，不支持或上下文异常时自动降级回 CPU `ZoomablePhoto`。
- **阶段 C 深度复查修复与预览/调色 UI 优化**：
  - **C 复查 10 项修复**：`GpuPreviewController.kt` 增加首开未 attach 时的待上传队列与首帧绘制完成回调（修复首开黑屏）、`MSG_CLEAR_*` 保护与直缓冲区复用；`MainActivity.kt` 拆分独立 `maskGate`/`fullscreenGate`、修复跨 `v1↔v2` 与预设切换的底图/LUT 缓存失效、分离工作线程状态读写、修复全屏最新调色帧刷新与全屏放大 CPU 瓦片、增加已有瓦片覆盖判断减少平滑重解码；`pipeline_cache.h`/`image_pipeline.cpp` 为 `TileCacheKey` 透传 `v1` RAW 色温/色调、统一未烘焙路径蒙版 `baseLuma`、扩展 `extractGpuSceneMasks` 含 `6..11` 层粗蒙版；`GpuShaders.kt` 补齐大羽化混合分支。
  - **界面 UI 优化（不干扰看图与调色）**：`StudioDesignSystem.kt`/`StudioEditor.kt`/`PhotoPreview.kt` 启用严格零色偏中性暗底 `#1A1A1A` 照片衬底与 `#141414` 暗室全屏背景；移除盖在画面上的常驻胶囊，将对比/滑屏对比/缩放/全屏集中收纳到照片下方独立 `36dp` 工具条；`ZoomablePhoto` 统一单层透明手势与语义覆盖避免重复绑定；`OpticalDialSlider` 增加与滑块对称的 1:1 边缘映射、零点磁吸归位与 `40dp` 易触区，松手走 GPU 非阻塞同步（不再回退 `busy` 阻塞）；紧缩底部操作栏纵向留白。
  - **品牌光学开屏动画（系统启动过渡 + Compose 60fps + 电脑预览资产）**：新增 `Theme.SonyLutStudio`（API 29-30 零闪白 `splash_window_bg.xml` + API 31+ `splash_animated_aperture.xml` 动态矢量图标），Compose `OpticalSplashOverlay`（1650ms 铜环扫动→光圈张开与 3D LUT 棱镜展开→字标落位→虹膜淡出，点击可跳过且与首屏恢复并行），并生成可浏览器交互预览 `splash-preview.html`、60fps H.264 视频 `sony-lut-studio-splash-60fps.mp4` 及 5 帧分镜图。
- **全量验证**：Native CTest **5/5**（含 `v1` RAW 手动白平衡瓦片、12 层 GPU 蒙版、Baked 对比）、Python 回归 **150/150**（1 warning，26.01s）、`v1` 4680 组黄金向量最大误差 `8.79676755e-10`（`< 1e-4`）、Android JVM 单元测试 **95/95**（含 `SplashTimelineTest` 2 项 + `SplashAnimationScreenshotTest` 4 项）+ 已录审并通过 `:app:verifyPaparazziDebug` 全量截图验证（0 失败/0 跳过），已目视检查竖屏/横屏/全屏暗室/Tone/Masks/Export/开屏 4 关键帧截图。
- **交付**：`dist/android-0.7.0-phase-c/SonyLUTStudio-0.7.0-debug.apk`（**37.58 MiB**，SHA256 `3c1a6e8deb79c41472f76d3c9e8458694248cceabd08587cc99e3fde401bdb74`）及同目录 `SonyLUTStudio-0.7.0-androidTest.apk`（**2.67 MiB**），`apksigner` v2 校验通过，含系统开屏动画资源且 `arm64-v8a`/`x86_64` 均导出全部 16 个 JNI 符号。同目录 `splash-preview/` 含 HTML5 预览页、60fps MP4、分镜图与 Compose 关键帧；基线备份见 `E:\song lutstudio\phase-c-work-20261209\before\`。
- **UNVERIFIED_ON_HARDWARE**：当前无真机连接，Android 真机 GPU 实时帧率、EGL 驱动兼容性、手势与局部瓦片体验及真机导出耗时均待实机验收。

## 阶段 A 审查修复、阶段 B 宽容度/智能分区蒙版与构建提速 · 2026-12-07

- 当前 Android **0.6.0 / versionCode 22**。
- **阶段 A Bug 修复**：修复 JPEG `v2` 默认 6500K 白平衡偏差（新增 `jpegReferenceWhite()` 保证 6500K/0 严格恒等）、修复 4000K 分段边界色温差分、保护 `v2` 极端对比度不溢出与 OKLab 色相角差周期归一化、升级预览缩放为精确比例两趟可分离线性区域平均、修复换照片/LUT 时保留 `pipelineVersion`，并清理 Kotlin 编译警告。
- **阶段 B 宽容度与专业出片（`v2` 模式）**：
  - RAW 路径启用 `LibRaw` `highlight = 2` + `exp_correc = 1, exp_shift = 0.5f` 并按实际 `pre_mul` 动态恢复 `linearScale`（`DSC01921.ARW` 实测 `linearScale = 4.9082`，中间调均差 `7.45e-5`）；
  - 新增 ACES 风格线性色域压缩（安全区不变，越界负通道柔和拉回）与 AgX 风格高光柔和滚降；
  - 新增 $O(N)$ 可分离导向滤波局部高光/阴影调节与三组记忆色（肤色橙/天空蓝/植物绿）OKLCh HSL。
- **智能场景自动分区蒙版与独立调色（Mask v2 算法优化）**：
  - 升级 3 通道 RGB 彩色导向滤波采样（`ColorGuidedField` + `PreparedMaskLayer` 预计算），避免等亮度色度边界色渗；
  - 320px 场景分析（实测 `320x240` `analyzeSceneRgb8` 耗时 **113.212 ms**）：地平线约束 8 方向测地线天空（抑制水体倒影误判）、边界 4 聚类 K-means + 焦外锐度加权 + 2 轮 GrabCut 风格 EM 主体识别（支持三分法偏置构图）、粗糙度抑制肤色（排除红砖高纹理误识别）、微观纹理加权植被，以及分位数自适应暗调/正常高光阴影阈值；
  - 支持最多 8 层自动识别（**天空、主体、肤色、植被、高光区、暗部区**）及手动**线性渐变、径向渐变**，每层提供独立曝光（内置防过曝柔降保护）、对比度、饱和度、高光、阴影、冷暖、色调、**边缘柔和**（feather）、反转、开关与渐变中心/角度控制，支持显区高亮预览（导出自动剥离）、60 步撤销重做与个人预设持久化。
- **CI 与本地构建优化**：移除 `CMakeLists.txt` 暴力 `OBJECT_DEPENDS`，接入 `ccache/sccache` 与 PCH、28 核并发、Gradle Daemon + Build Cache + Configuration Cache、消除 `CXX5106` 警告、支持 `-PabiFilter=arm64-v8a` 快编；重写 3 Job 并发 CI（`.github/workflows/phase-checks.yml`）。本轮 Mask v2 终版实测：Native C++ 增量编译 + 4 项 CTest **41.746s**，`full` 双架构快照录制 **252.381s**，开启 Configuration Cache 的 `full` 复核（含 `verifyPaparazziDebug`）**51.886s**；未能达成“100 倍全局提速”（受限于 JVM/DEX/Paparazzi 基础物理耗时），远程 CI 尚未实测。
- **全量验证**：Native CTest **4/4**、Python 回归 **150/150**（37.24s）、4680 组 `v1` 黄金向量最大误差 `8.79676755e-10`（`< 1e-4`）、Android JVM + Paparazzi 测试 **85/85** 全通过（0 失败/0 跳过），已目视检查四类典型场景、`DSC01921.ARW`、`mask_algo_v2_showcase.png` 及新版 `LocalMaskPanel` UI 渲染图。
- **交付**：`dist/android-0.6.0-phase-b/SonyLUTStudio-0.6.0-debug.apk`（**34.32 MiB**，SHA256 `58c88f6bcfbe6be75a9aa456a13d5238d7858807ad324c14e30abbdaa1173768`），同目录含样张与 Mask v2 对比图（`comparisons/`）、UI 渲染图、构建测速 JSON 与日志。
- **UNVERIFIED_ON_HARDWARE**：所有构建与效果验证均在本机完成，尚未连接真实 Android 手机验收交互、真机渲染耗时、导入与相册导出；阶段 C（GPU 实时预览）尚未启动。

## 图像管线优化 · 2026-12-04

- 当前 Android 0.3.11 / versionCode 16。已完成内存预览、800→1600 两级预览、最多四线程分块调色导出；最终显影及色彩算法保持兼容。
- 76 项 JVM/截图测试、2 项 Native CTest、11 组导出逐字节对照及 12 组内存预览验证通过。本机 JPEG 导出中位数 11.686s → 4.031s，手机速度未实测。
- 安装包：dist/android-0.3.11-pipeline/SonyLUTStudio-0.3.11-debug.apk；同目录含计划、验收说明、verification.json 与构建/验证日志。备份：E:\song lutstudio\pipeline-work-20261204\before。
- UNVERIFIED_ON_HARDWARE：设备测试 APK 已编译，但无设备连接，JNI Bitmap 真机测试及交互/性能尚未执行。GPU、局部高清及新高光算法列为后续独立阶段。

## 内置 LUT · 2026-12-03

- Android 0.3.10 / versionCode 15：内置 E:\照片\lut 中 11 份有效 CUBE，首启自动加入文件库；支持自定义名称、收藏、分类，以及继续导入新的 LUT。
- 内置文件不覆盖用户改名和分类，删除后可通过“整理 LUT → 恢复内置”补回；新增直接“导入新 LUT”入口。76 项 JVM/截图测试通过，11 份打包文件与原件 SHA256 一致，Native 库与 0.3.9 相同。真机交互未实测。
- 安装包：dist/android-0.3.10-bundled-luts/SonyLUTStudio-0.3.10-debug.apk，约 33.6MiB，可覆盖升级。构建、清单和核验记录同目录，详见 PHASE_HANDOFF.md。

## 创作工具 · 2026-12-03

- Android 0.3.9 / versionCode 14：新增调参撤销/重做（最多 60 步）、个人预设保存/套用/删除、内嵌及全屏滑动对比，以及 LUT 收藏、改名、分类和搜索。
- 换照片/LUT 仍自动重置，个人预设可主动套用；历史只保存参数，滑动对比复用缓存图。LUT 整理仅改元数据，保留底层加速。
- 72 项 JVM/截图测试通过，Native 库与 0.3.8 相同，安装签名一致。交付 dist/android-0.3.9-creative-tools/SonyLUTStudio-0.3.9-debug.apk，可覆盖升级。真机交互尚未实测；详见 PHASE_HANDOFF.md。

## 切换照片或 LUT 自动重置 · 2026-12-03

- Android 0.3.8 / versionCode 13：导入或切换到另一张照片/另一份 LUT 后，调色、白平衡、JPEG 质量自动恢复默认，预览缩放回到适应窗口，并清掉旧导出回执。同名新文件按文件 ID 正确重置，重选当前文件保留调节。
- 色彩空间按当前/新选 LUT 的自身格式使用；未记录时需要选择，不套用其他 LUT 的设置。切换后的默认参数持久保存，普通重启仍恢复上次会话。
- 66 项 JVM/截图测试通过，其中新增 7 项选择/重置/持久化测试；缩放归位设备测试已编译。优化后的 Native 库与 0.3.7 逐字节一致，签名相同。尚未手机实测，详见 PHASE_HANDOFF.md。
- 安装包：dist/android-0.3.8-auto-reset/SonyLUTStudio-0.3.8-debug.apk，可覆盖升级；重置核验记录、测试 XML 和构建日志同目录。

## 导入、预览及导出提速 · 2026-12-03

- Android 0.3.7 / versionCode 12：启用 Native/LibRaw -O2、JPEG Release 与 ARM64 SIMD；缓存解析后的 LUT 与最多 32MiB 的预览底图，减少重复解码及每像素重复运算。LUT 流式导入并在最终路径验证/预热，失败回滚；照片/相册缓冲加大，文件明确选择后的预览不再额外等 400ms。
- 本机 Windows 同一张 3300 万像素 JPEG，三次中位数：导出 16.943s→11.627s（耗时约少 31%），冷预览 1.422s→1.178s；缓存后的单次预览约 0.57s。前后输出逐字节一致。电脑测速不可当作手机实测结果。
- 59 项 JVM/截图测试、Native CTest 2/2、真实 RAW/JPEG 共 11 例精确画质比较通过。ARM64/x86_64 实际优化参数、新 JNI 和同证书签名已核对。手机速度及实际导入/相册写入尚未验证，详见 PHASE_HANDOFF.md。
- 安装包：dist/android-0.3.7-performance/SonyLUTStudio-0.3.7-debug.apk。同目录包含性能、画质、构建配置及签名核验记录，可覆盖 0.3.6 升级。

## 全屏预览与快速缩放 · 2026-12-03

- Android 0.3.6 / versionCode 11：新增全屏、放大、缩小、适应窗口按钮，支持 1～8 倍缩放、双指缩放、拖动、双击放大/恢复和长按原图对比。保留固定照片与独立参数区布局。
- 缩放直接复用缓存预览 Bitmap，通过 graphicsLayer 更新显示，不重新调色或解码。57 项 JVM/截图测试通过，设备交互测试已编译；已查看普通编辑、小屏及竖横屏全屏渲染图。未连接手机，真机响应速度和手势待实测。
- 交付 dist/android-0.3.6-fullscreen-preview/SonyLUTStudio-0.3.6-debug.apk，与 0.3.5 同签名可覆盖升级。截图、构建和签名核验结果同目录；详见 PHASE_HANDOFF.md。

## 照片预览与参数分区 · 2026-12-03

- Android 0.3.5 / versionCode 10：照片预览固定保留，参数单独滚动，分页与底部操作按钮保持可见；竖屏上下分区，宽横屏左右分区，兼容小屏大字体。
- 构建及 47 项 JVM/截图测试通过，0 失败/错误/跳过；已查看竖屏、横屏、小屏大字体与空态实际渲染图。滚动/切换分页保持照片位置的设备交互测试已编译，未在手机运行。
- 安装包：dist/android-0.3.5-fixed-preview/SonyLUTStudio-0.3.5-debug.apk，签名与旧版一致。截图、构建日志和核验结果同目录；细节见 PHASE_HANDOFF.md。

## Gemini UI 美化落地 · 2026-12-03

- 从桌面 Gemini 当前任务会话取得完整代码，仅替换 StudioEditor.kt 与 ImportedLibraryPanel.kt；未改 MainActivity、QuickTone、ExportInfo、Native 处理链或版本号。原始代码位于 E:\song lutstudio\gemini-ui-polish-20261202\*.gemini.kt；修改前备份 before-apply-20261203-121340/。
- 新界面采用照片优先布局、色彩/色调/白平衡/导出分段栏、中心基准滑块、分段色彩空间与质量选项、自绘线性图标及紧凑文件库。
- scripts/build_android_0_3_4.ps1 实际执行成功（2分59秒）；testDebugUnitTest 44项通过，0失败/错误/跳过；assembleDebug、assembleDebugAndroidTest、recordPaparazziDebug 全通过。已查看空态、编辑、色调、文件库、导出与小屏大字体的最新真实 Compose 渲染图；编辑图使用测试色块，色调/导出图为独立组件截图。
- 交付 dist/android-0.3.4-gemini-ui/，包含安装包、6张截图及构建日志。APK SHA256：88b3db5f55cf86115cb996a1d5e5a538adb1b2d193440b1c8e7bfdfacd6810e3。
- 尚未连接真机验证点击、导入和相册保存，UNVERIFIED_ON_HARDWARE；本轮未将渲染图冒充真机截图。M4未开始。

> 当前版本为 Android 0.3.10：内置 11 份 LUT，支持改名、收藏分类、恢复内置及导入新 LUT。已通过本机构建及测试；真实手机交互尚未实测，UNVERIFIED_ON_HARDWARE，M4 未开始。

## Android 0.3.4 调色微调 · 2026-12-02

- 对比度 50–150%，饱和度 0–200%，默认均为 100%；在 LUT 混合后使用交付 sRGB 编码值处理，对比围绕 0.5，饱和围绕加权灰度，最后裁切到有效范围。这是创意调节，不是 RAW 高光恢复。
- 自然 / 柔和 / 鲜明 / 黑白快捷调节，只替换对比度和饱和度；重置全部调色参数恢复曝光 0、LUT 强度 100%、默认色调和相机白平衡，保留文件、LUT 空间和 JPEG 质量。
- 参数沿用 300ms 保存及 400ms 预览防抖；会话持久化兼容旧版，异常值恢复默认或限幅。预览与导出捕获相同参数，通过 JNI 进入同一 Native 路径；原图对比不应用新调节。
- 版本 0.3.4 / code 9；44 项 JVM 测试通过（含新增持久恢复/异常值与截图检查），Native CTest 1/1 通过；assembleDebug、assembleDebugAndroidTest、recordPaparazziDebug 成功。新截图已实际查看。
- 用户 JPEG 本机 Native 验证：三组全尺寸输出保持 2304×4096 与 ICC；黑白全尺寸及 1600px 预览验证通过；鲜明输出变化；原文件 SHA 保持；中性输出与 0.3.2 质量 95 文件逐字节相同。未执行 Android 真机 JNI / 点击 / 相册验收。
- APK 与 0.3.3 签名相同，可覆盖升级。交付 dist/android-0.3.4/SonyLUTStudio-0.3.4-debug.apk；SHA256 `b9e1164dcbcfd8dee9564a5c79b860b4e86ab6baaa7243c86ab5401ee0e00400`。证据与测试 APK 同目录。构建 scripts/build_android_0_3_4.ps1；出图验证 scripts/verify_android_tone.py；打包核验 scripts/package_android_0_3_4.py。
- 修改前 10 个主要实现文件快照及哈希：E:\song lutstudio\adjustments-work-20261202\before.tar / before-hashes.json。范围限定本轮增量调色，M4 未开始。


> 当前主线为 Android 本地照片 LUT App。最新版本 0.3.3 已添加应用图标并完成构建与资源/签名核验，保留 0.3.2 的照片/LUT 文件库和导出质量功能。实际手机桌面显示未验证，M4 未开始。下方为历史记录。

## Android 0.3.3 应用图标 · 2026-12-02

- 新增深灰底、相机轮廓和彩色三面立方体图标，表达拍照与 3D LUT；采用手工几何矢量，源文件 mobile_android/branding/app-icon.svg，512 / 256 像素预览同目录。
- 接入 Android Manifest 的 icon 与 roundIcon；提供 API 26 自适应图标、API 33 主题单色图标及五档密度的普通/圆形 PNG。核心图形位于自适应图标中央安全区。
- 版本 0.3.3 / versionCode 8。scripts/build_android_0_3_3.ps1 的 assembleDebug 实际构建通过（1分5秒）。APK 内 16 个图标资源、Manifest 图标引用和 monochrome 节点经 aapt 核对；v2 签名与 0.3.2 证书一致，两个 ABI 的 Native 库逐字节未变，文件库、JPEG 质量与保存回执代码仍在包中。
- 本次只改图标资源、Manifest 与版本，不重复运行未改动的算法/JVM 测试。未安装手机或验证实际桌面显示，UNVERIFIED_ON_HARDWARE，M4 未开始。
- 交付 dist/android-0.3.3/SonyLUTStudio-0.3.3-debug.apk，可覆盖升级；SHA-256 `ea8475e89efc634ff22f418c41d537c6b6b65e00e3740ae927964be9e2416b69`。同目录包含图标预览/SVG、构建日志、资源/签名报告和第三方源码许可。修改前文件级快照 E:\song lutstudio\icon-work-20261202\before-icon.tar，逐项哈希校验通过。

## Android 0.3.2 照片导出质量与体积说明 · 2026-12-02

基于已交付的 0.3.1 文件库增量修改，版本 0.3.2 / versionCode 7；M4 未开始。

- 新增“照片导出”卡片，JPEG 提供 95 / 98 / 100 三档，默认 95 保持原版行为。所有档位保留完整尺寸、4:4:4 采样和 sRGB ICC；明确 100 仍有损，文件大小不代表画质。质量只作用于最终导出，预览继续使用 95；档位通过既有会话设置持久恢复，旧设置兼容。
- 后台流式读取 JPEG 主图末尾与附加字节，支持渐进式多扫描、字节填充和重启标记；信息解析不修改原文件，不给未知附加数据猜测用途。检测到 MiCamEdit 时说明导出不携带小米相册编辑附加数据。照片/LUT 文件库及完整原文件继续保留。
- 保存成功提供像素尺寸、实际文件大小和质量回执，成片仍写系统相册 Pictures/SonyLUTStudio；不覆盖已保存 LUT。
- 实际用户样本核验：总计 9,416,908 字节，主图 2,198,446 字节、附加数据 7,218,462 字节，Kotlin 扫描结果与独立检查一致。以恒等 LUT 作不改色的编码对照：95 / 98 / 100 分别为 1,672,906 / 2,325,256 / 3,605,850 字节，均为 2304×4096；已核对真实量化表与 ICC。不同 LUT 的结果体积会不同。

实际验证：

- Gradle testDebugUnitTest / assembleDebug / assembleDebugAndroidTest / recordPaparazziDebug 最终通过（1分45秒）；40 项 JVM 测试通过，0 失败/错误/跳过，含既有文件库回归及新 JPEG 信息、附加数据保留、渐进式 JPEG、取消、质量恢复和回执测试；新增布局截图已查看。首轮测试使用了 Android 测试编译环境不可用的 Java 图像接口，改为小尺寸 JPEG 资源后通过。
- Python 全量回归 150 项通过（36.98秒，1 条既有可选 Matplotlib 警告）。本机 Native CTest 1/1 通过；真实 ARW 完整 7040×4688 导出、EXIF/ICC/方向、手动白平衡、原片哈希及 JPEG 方向/预览回归通过。
- 三档质量已通过实际编码验证；默认质量与显式 95 的结果逐字节一致；非法 0 / 101 在产生输出前拒绝。
- 实际用户样本在文件库重新打开后保持完整字节，LUT 文件、色彩空间和质量 100 均恢复成功。注意 ImportLibrary.add 接收并移动私有暂存副本；本轮独立验证脚本最初误传原文件导致移动，已将用户原图和共享 LUT 样本原位恢复且 SHA-256 与原先一致，并改为先制作测试副本。记录见 test-incident-and-recovery.json。App 原有 SAF → 私有暂存 → 文件库调用流程正确，未改动为读取外部原片后直接移动。
- APK 版本、DEX 中导出设置/文件库代码、ARM64/x86_64 ELF、JNI 入口、LibRaw、ICC 与 v2 签名核验通过；主包/测试包证书与 0.3.1 一致，可覆盖升级。10 项设备测试已编译，包含新增 JNI 质量档位测试，未在设备运行。

交付：dist/android-0.3.2/SonyLUTStudio-0.3.2-debug.apk，SHA-256 `1706b48698e17a0e06145f52942ba785e7d8d1a7ac69c0fe264c3d29fd4c6504`。同目录包含设备测试 APK、40 项 JVM XML、布局截图、签名/质量/源文件信息/RAW 报告、构建与回归日志、第三方源码及许可证。说明见 docs/android-0.3.2-export-quality.md。构建与交付核验脚本分别为 scripts/build_android_0_3_2.ps1、scripts/inspect_android_0_3_2_apk.py，设备脚本为 scripts/test_android_0_3_2_device.ps1。源码备份 E:\song lutstudio\export-quality-work-20261202\before-export-quality.tar，784 文件逐项哈希校验通过。

UNVERIFIED_ON_HARDWARE。手机覆盖升级、系统选择器、实际 JNI/相册、界面触控、信息扫描速度和大 RAW 的内存/耗时仍待设备验收。本轮未进入 M4。

## Android 0.3.1 导入文件保存 · 2026-12-02

- 照片和 LUT 导入成功后保存到私有文件库。新增“已导入照片”和“已导入 LUT”列表，可重新选用或确认移除；同名文件不会覆盖，移除不修改外部原文件。兼容旧版留存的 CUBE。
- 重开或重建 Activity 后恢复最近选中的文件、强度、曝光、RAW 白平衡等设置并重新生成预览；每个 LUT 保留用户指定的输入 / 输出空间。设置采用临时文件和原子替换写入，导入取消或失败清理未完成副本。
- 临时工作区与持久文件库分离，切换照片、退出或清理缓存不会删除文件库；卸载 / 清除 App 数据会删除。套用 LUT 的全尺寸照片继续保存到系统相册。
- 版本 0.3.1 / versionCode 6。Gradle `testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过；32 项 JVM 测试全部通过，其中 6 项新增文件库测试覆盖重开、缓存清理、会话与色彩空间、重名与移除、取消回滚、旧 LUT 和异常记录。新增界面截图已人工查看；设备交互测试已编译，未在手机执行。
- 安装包：`dist/android-0.3.1/SonyLUTStudio-0.3.1-debug.apk`。构建日志、测试结果及界面截图同目录。首次构建因 Android 用户目录环境变量冲突失败，移除额外的 ANDROID_SDK_HOME 后重跑通过；源码编译及测试无失败。

更新于 2026-11-25。**Phase 3 已通过项目规定的模拟闭环验收，停在阶段确认点。**

| 阶段 | 状态 |
| --- | --- |
| 0 · 环境、脚手架、数据契约 | 已验收 |
| 1 · 离线色彩核心与 LUT 分析 | 已验收 |
| 2 · Windows 相机和真机探测 | 已验收 |
| 3 · 闭环优化和代理模型 | 开发与模拟验收通过，待用户确认 |
| 4 · Windows GUI | 待前序阶段 |
| 5 · Android 和 USB-C | 待前序阶段 |
| 6 · 双端集成与交付 | 待前序阶段 |

## Phase 3 验收 · 2026-11-25

- Windows 支持色卡识别与四角修正、无色卡聚类、分模式搜索、相机回读与恢复、独立验证、SQLite 历史复用、代理模型导出及多 LUT 对照。版本 0.4.0。
- 首份模拟 LUT 的 PP 平均 ΔE00 从 13.29 降至 0.68，Creative Look 降至 1.40。含独立场景验证分别共 4、18 张。第二份 LUT 的冷启动与复用试验中，两种模式分别从 12 张减至 3 张，独立验证平均 ΔE00 均约 0.99。
- Python 137 项通过，SDK 桥接层 CTest 1/1，通过 Wheel 构建、独立目录安装和命令入口验证。完整结果与文件清单见 [Phase 3 交接](PHASE_HANDOFF.md)。
- 旧真机 ARW/MPO JPG 回放和哈希核验通过。本轮真机快门为 0。Phase 3 真机收敛、泛化与节省快门数量等待控制场景实测。Phase 4 等待用户明确确认。

## Phase 2 真机进展 · 2026-11-25

- 官方 CrSDK 2.02.00 Win64 已构建并链接。修复 2.02.00 的枚举对象类型与 Connect 签名不一致的问题，原生 CTest 1/1 通过。在项目内运行目录与 Sony CrAdapter 同位置启动探针，连接到 ILCE-7CM2，固件 2.01。
- sRGB、RAW+JPEG、HLG 静态影像关闭等静态条件通过。Creative Look 对比度经快照、写入、回读、恢复和恢复核对，从 0 到 +1 再回到 0，能力矩阵标记 VERIFIED_WRITABLE / MATCHED。证据在 .work/probe-contrast-trial.json，快照记录 RESTORED。
- 机身静态 A 档、单张、sRGB 和 RAW+JPEG 主机回传通过预检。前次快门无文件。参考官方 RemoteCli 在 AF-S/AF-C 时先半按再释放快门，随后仅触发一次并收到 DSC01921.ARW 与 DSC01921.JPG。两文件已解码，JPG 主图 EXIF 为 sRGB，Pillow 将双图 JPG 识别为 MPO。证据在 .work/usb-frame-20261125T145604761565Z/capture-verification.json。
- S1 半按由程序释放，未调用固件接口。原生 CTest 1/1，Python 回归 125/125。PP1 饱和度真机试写与恢复通过，详见下一条。Phase 1 的现有 JPEG 对比入口对 MPO 的兼容也应单独验证。

- A7C II 固件 2.01、静态 PP1，饱和度从 0 试写到 +1，读回匹配后恢复到 0，快照标记 RESTORED。该参数标记 VERIFIED_WRITABLE / MATCHED。证明文件 .work/probe-pp-trial-20261125T150138360002Z.proof.json。相机能力仍随槽位、属性和固件而变。
- 下方为首次本地验收时的记录。

## Phase 2 本地验收 · 2026-11-25

- 安全事务、Mock 设备、DLL 加载入口和 C++ SDK 适配源码已落盘。Windows 探针支持只读枚举、选择性试写、恢复和接收 RAW+JPEG。已有共享契约继续用于能力矩阵校验。
- 真实执行了阶段前 99 项回归测试及阶段后 125 项全套 Python 测试，全部通过。原生 CTest 1/1 通过。C++20 无 SDK Release 构建、.pyd 加载、Python Wheel 构建与隔离安装均通过。
- 模拟证据保存在 dist/phase2-evidence，全部标记 SIMULATED。无 SDK 模块拒绝真机探针，退出 1，未生成硬件能力矩阵。
- 已修复工具检测漏报及首次构建失败。本机实际具备 VS 2022 x64 C++、Windows SDK 和 CMake。官方 Sony SDK 尚未提供，当前未发现 Sony USB 设备。带 SDK 分支编译链接、实机属性读写和恢复、实拍文件传输仍待验证。
- 当前停在 Phase 2。外部依赖、复现命令和下一步实机验收步骤见 [阶段交接](PHASE_HANDOFF.md) 与 [风险记录](docs/feasibility_and_risks.md)。Phase 3 待用户另行确认。

## Phase 1 本地验收 · 2026-11-25

本次实现 CUBE 插值、离线色彩转换、RAW 目标渲染、CIEDE2000 与加权损失、LUT 特征与 A/B/C/D 评级、PP 和 Creative Look 两套候选配方及 CLI。沿用 Phase 0 共享契约。新增 color_engine、test_phase1.py，更新依赖、入口、README 和阶段记录。

| 验收项 | 实际结果 |
| --- | --- |
| 全套测试 | python scripts/verify_all.py，99 通过、0 失败、0 跳过。Colour 可选绘图模块有 1 条提示。 |
| 黄金向量 | 最大绝对色差误差 0.000041181，低于 0.0001 |
| 33³ LUT | 解析、分析、两份配方生成和校验约 0.130 秒。独立 CLI 一次计时 2.926 秒。 |
| 构建 | Wheel 0.2.0 已成功构建、隔离安装并运行。SHA-256 为 6b2ffa26ddae913d7c798a4c70d1b17a36ffbc602f969fcb029292303c23c797 |
| 公开 ARW | A7C II 的 DSC02436.ARW 完成离线解码，导出 4736 × 3132 的 sRGB PNG 与 Lab 数组。 |
| 实机证据 | 未连接相机。同帧 JPEG 指标仅有合成测试。菜单响应、配方的实际色差和机身独立直出待实拍。 |

复现命令、来源、技术假设和 Phase 2 准备事项见 [PHASE_HANDOFF.md](PHASE_HANDOFF.md)。此项为 Phase 1 结束时的记录。

## Phase 0 历史交付

- 新建 E 盘独立 Monorepo，已初始化本地 Git。父目录中的原始项目提示词通过 SHA-256 对比。
- 建好 4 份共享 Draft 2020-12 Schema、A7C II 参数档与独立的 PP / Creative Look 约束。
- 提供 17×17×17 合成 LUT、按 D65 白点定义的 Lab 样例、CIEDE2000 参考数据及合成 RBF 推理向量。
- 提供 Python 校验命令、固定版本依赖、环境检查、测试总入口与 Windows CI 配置。

## 验收结果

| 命令 | 实际结果 |
| --- | --- |
| `python scripts/check_env.py --save docs/env_report.md` | 退出 0。报告记录 Windows、Python、Git、原生编译和 Android 工具链。 |
| `python scripts/verify_all.py` | **75 通过、0 失败、0 跳过**，最终复测耗时 0.75 秒。覆盖有效样例、拒绝无效数据和黄金向量。 |
| `python -m pip check` | 退出 0，依赖一致。 |
| `python -m pip wheel --no-deps --no-build-isolation ./desktop_windows --wheel-dir dist` | 构建成功。产物 `dist/sony_lut_studio-0.1.0-py3-none-any.whl`。 |
| `python -m sony_lut_studio.contracts recipe <文件> --shared <共享目录>` | 从隔离的 Wheel 安装目录运行。有效配方退出 0，误传能力文档退出 1。 |

首次 Wheel 命令将目录名当成 PyPI 包名，补上 `./` 后构建成功。首次错误码采集受 PowerShell 管道影响，改用子进程直接读取退出码后确认 CLI 行为符合预期。

## 真机与遗留项

- **UNVERIFIED_ON_HARDWARE**。Phase 0 没有连接 A7C II，也没有运行 Android 应用。能力、逐 Gamma ISO、机身槽位、参数读写和独立 JPEG 直出均待对应阶段验证。
- 本机 Python 3.13.12 x64、Git、JDK 17、SDK API 34、Gradle 8.6 可用。当前检查范围内没找到 C++ 编译器、CMake 或 Sony CrSDK。Windows 原生工具链和 SDK 留到 Phase 2 准备。
- Git 仓库已初始化。本机尚无 Git 作者配置，当前源码和交接文档都已写入工作区。
- GitHub Actions 已提供工作流，验收以本机实际运行结果为准。

Phase 0 的进入条件与交接记录已于本次复核，75 项基线测试全部通过。






## Phase 3 真机补测 · 2026-11-25

使用官方 SDK 在 A7C II 固件 2.01 的 PP1 拍摄两张。饱和度从 0 临时写入 −12，回读一致，拍摄后恢复为 0。两张均收到同帧 ARW 和 JPG，并解码、校验哈希。两张均为 M 档、MF、1/400 秒、f/1.8、ISO 204800（EXIF 扩展字段）。JPEG 平均 Lab 彩度从 6.15 降至 3.67。本次只验证单个参数和单场景效果。目标 LUT 色差、Creative Look 和完整真机闭环仍待验证。正式闭环前应使用适合场景的固定 ISO，并配置 RAW/JPEG 对应区域。高 ISO 时 JPEG 旧 ISO 字段会得到 65535，现有闭环还需补充扩展 ISO 解码支持。证据见 [.work 真机验证记录](.work/phase3-pp1-live-20261125T153438Z/verification.json)。


## Phase 3.5 增量前核查 · 2026-11-26

项目现停在 Phase 3A 开工确认点。双模式升级的现状核查、可恢复快照和增量计划已完成。Python 137 项与 SDK 桥接层 CTest 1 项重新通过。已核对三份历史实拍 ARW，当前解码器均可打开。真机自动 FTP、手机后台收件和成片表现仍待后续阶段验收。

Git 尚无首次提交，采用文件级快照并校验归档内各文件。复用入口、后续验收与证据链接见 [Phase 3.5 增量计划](docs/phase3.5-dual-mode-plan.md)。

## Phase 3A · Windows 成片引擎 · 2026-11-26

已完成单张 ARW 成片和 Windows 本地目录监听批处理。模式 B 显式选择 LUT 输入与输出空间，复用线性 XYZ 显影、相机白平衡和四面体插值。JPEG 使用 sRGB ICC，保留相机型号、拍摄时间、曝光等关键 EXIF。已有目的文件受到保护。

本轮 Python 147 项通过（新增 10 项），SDK 桥接层 CTest 1/1 通过。历史实拍 DSC01921.ARW 经恒等 LUT 生成 7040 × 4688 JPEG，已重新打开并核对尺寸、ICC、EXIF 和 RAW 哈希。非恒等 LUT 的映射另用可计算的测试向量验证。特定商业 LUT 的视觉效果及精度、相机 FTP 和手机成片仍待对应验证。

[实拍样张](.work/phase3a-run/DSC01921.jpg) · [实拍校验](.work/phase3a-run/real-arw.json) · [回归日志](.work/phase3a-run/final.log)。当前暂停在 Phase 3B 开工确认点。

## Phase 3B · 2026-11-26 · 等待真机联测

已完成 Windows 回环 FTP（3 份历史实拍 ARW）及显式 FTPES（1 份）。验证服务器完成回调、截短文件拒绝、重连整文件上传、全图显影和源文件 SHA-256。Python 回归 150 项通过。新增只读收件校验和本地探针，测试依赖放在 E 盘独立证据目录。

A7C II 到红米 K90 至尊版的自动传输、息屏、连拍、断线恢复和机身根证书导入均为 UNVERIFIED_ON_HARDWARE。当前停在 Phase 3B；设备就绪后从手册的单张 RAW 收件开始。[配置手册、证据与验收表](docs/ftp_hardware_verification.md)

## Android M1 开发中 · 2026-11-26

当前主线调整为 Creators’ App 导入后手动选择本地 ARW/JPEG、应用 CUBE 并保存成片。M1 尚未验收。

- 开工 Python 回归实际运行 150 项通过，49.48 秒，1 条可选 Matplotlib 缺失警告。
- 文件快照位于 E:\song lutstudio\m1-backups\pre-m1-20261126-161341.tar，3997 个归档文件逐项 SHA-256 与原文件核对通过。排除可重建 .venv 和 .work/pytest。校验记录位于 E:\song lutstudio\m1-work\backup-verification.json。
- mobile_android 已新增 Kotlin/Compose 工程基础文件、版本目录和参数边界测试。Gradle 构建仍在进行，尚无测试通过或 APK 产出结论。
- LibRaw 0.21.4 官方 GitHub 源码已下载至 E:\song lutstudio\m1-work。NDK/CMake 下载遇到间歇性 TLS 错误后重试中。源码证实 XYZ 转换采用 D65 矩阵，曝光缩放与实际像素对照仍待完成。
- 剩余 M1 工作包括 Native/JNI 核心、LibRaw 集成、共享黄金向量、真实 ARW 本机解码、Kotlin 测试和 APK 构建验收。全部真机项目标记 UNVERIFIED_ON_HARDWARE。
- M2 接入 SAF、后台预览及全图相册导出，M3 完整中文交互，M4 真机验收与实测优化。每阶段完成后等待用户确认。

### Android M1 最新核验 · 2026-11-26

- 镜像仓库恢复依赖解析后，Gradle testDebugUnitTest assembleDebug 实际构建成功，耗时 4 分 39 秒。基础 Debug APK 位于 mobile_android/app/build/outputs/apk/debug/app-debug.apk。此包当前仅含 Compose 基础页面，Native/JNI 尚未接入 APK。
- C++ 色彩核心已由本机 MSVC 编译，通过 4680 组编码前浮点像素对照。与现有 Windows Python 参考的最大绝对误差为 1.05620798e-9，小于 1e-4。覆盖 sRGB/S-Log3 输入、sRGB/Rec.709 Gamma2.4 输出、0/0.5/1 强度和 -1/0/+1 EV。当前向量使用恒等 LUT，非恒等 LUT 与畸形输入边界测试仍需补齐。
- 数值报告位于 .work/android-m1-vectors.json，可通过 scripts/verify_android_vectors.py 重跑。Kotlin 参数测试 3 项通过。NDK 尚未安装完整，LibRaw 集成、JNI 构建及真实 ARW 本机验证待完成，M1 尚未验收。


## Android M1 验收完成 · 2026-11-26

本机可执行的 M1 开发、测试及 Android 交叉编译已完成，停在用户确认点。M2 尚未启动。

- 续做前备份 E:\song lutstudio\m1-backups\resume-20261126-163430.tar，90 个源码文件逐项校验通过，覆盖当时未提交和未跟踪源码。首次完整快照继续保留。
- 工具链为 JDK17、Gradle8.6、AGP8.4.2、NDK28.2.13676358、CMake3.22.1。下载与构建缓存全部使用 D/E 盘。Google 下载中断后采用分段重试完成 NDK；Gradle 通过阿里云镜像恢复依赖下载。
- Native 实现包含 CUBE 解析、四面体插值、sRGB/S-Log3/S-Gamut3.Cine/Rec.709 Gamma2.4、曝光和显示 sRGB 域强度混合。LibRaw0.21.4 采用上游正式源码清单，选择 CDDL-1.0，随交付提供源码。
- JNI 具有版本读取、单像素渲染、Native 堆 RAW 解码诊断入口。基础 Compose 页面显示 LibRaw 版本。选照片、交互调色和相册导出归入 M2–M3。

| 实际命令或检查 | 结果 |
| --- | --- |
| .venv/Scripts/python scripts/verify_all.py | 150 项通过，22.79 秒，1 条可选 Matplotlib 缺失警告 |
| .venv/Scripts/ctest --test-dir .work/android-m1-ninja --output-on-failure | 1/1 测试套件通过，覆盖解析与参数边界 |
| scripts/verify_android_vectors.py 配合本机 color_probe | 恒等和非恒等 LUT 各 4680 组，共 9360 组，最大绝对误差 1.05620798e-9，小于 1e-4 |
| scripts/verify_android_raw.py 配合本机 raw_probe | ILCE-7CM2，7040×4688，与 rawpy XYZ16 最大码值误差 0，原片 SHA-256 未变 |
| scripts/build_android_m1.ps1 | testDebugUnitTest assembleDebug 成功，1分59秒，Kotlin 3项通过 |
| scripts/inspect_android_apk.py | ARM64 和 x86_64 ELF 架构、3个 JNI 入口、LibRaw 版本检查通过 |
| Android apksigner verify --verbose | APK v2 签名通过 |

产物为 dist/android-m1/SonyLUTStudio-M1-debug.apk。SHA-256 为 0434f04f0a3a5c5742e7d3ba133f75b3930e0ef9122cbb365eab368ed0170d48。同目录保存 LibRaw-0.21.4-source.tar.gz、APK核验和浮点/RAW对照报告。构建日志位于 E:\song lutstudio\m1-work\gradle-native.log。色彩契约见 docs/android-m1-color-contract.md。

明确限制与待验

- UNVERIFIED_ON_HARDWARE。ADB 未检测到设备，本次未运行手机或模拟器上的 APK，JNI 的 Android 运行效果待设备验证。
- 实拍验证样本 flip=0，旋转样本方向待 M2 补测。EXIF、ICC 和相册可见性属于 M2 导出验收。
- LibRaw 16位 XYZ 存在饱和裁切，后续 EV 不能恢复已裁切高光。曝光余量扩展需在 M2 独立验证。
- 构建出现 ndk.dir 弃用提示，当前构建成功，可在后续工具链维护时迁移到 ndkPath。
- M2 实现 SAF、缓存生命周期、后台预览、防旧结果覆盖、取消、白平衡、分条全图导出和 MediaStore 回滚。M3 完善中文交互及可用首版。M4 真机兼容性、耗时和内存验收。


## Android M2 本机交付完成 · 2026-11-27

M2 已完成本机可执行的实现、测试和 APK 构建，停在用户确认点。M3 尚未开始。

- 开工备份为 E:\song lutstudio\m2-work\pre-m2-20261126-225325.tar，源码文件逐项 SHA-256 对照通过，覆盖当时 Git 未提交和未跟踪内容。
- 已接通 SAF 选 ARW/JPEG/CUBE、不可 seek 流复制、头部校验、私有副本清理、显式 LUT 空间、后台预览、曝光/强度/RAW 白平衡、请求令牌与 Native 取消、全尺寸 JPEG 和 MediaStore pending 发布/失败取消回滚。
- Native 使用 LibRaw 与 libjpeg-turbo 3.0.4，按行渲染并编码 JPEG。全尺寸像素留在 Native 堆，JVM 仅持有缩小预览。输出 sRGB ICC，方向归一化，复制拍摄时间及相机型号等元数据。
- 基础中文界面已经接通这些功能。完整交互打磨和原图对比体验归入 M3。

| 验证 | 实际结果 |
| --- | --- |
| scripts/verify_all.py | Python 150 项通过，55.94 秒，1 条可选 Matplotlib 缺失警告 |
| Gradle testDebugUnitTest | Kotlin 11 项通过，0 失败，覆盖文件复制/错误清理、参数、过期请求与发布回滚 |
| CTest color_boundaries | 1/1 套件通过，含解析、参数、预取消和白平衡边界 |
| scripts/verify_android_vectors.py | 4680 组非恒等 LUT 编码前浮点对照，最大误差 8.79676755e-10 |
| scripts/verify_android_m2.py | 实拍 ARW 全图 JPEG 为 7040×4688，EXIF 时间/型号/方向和 ICC 通过，原片哈希未变；8 种合成 JPEG 方向、预览尺寸与手动 WB 渲染通过 |
| 白平衡独立对照 | 5500 K 的 Native XYZ16 与 colour Kang2002 + rawpy 最大码值误差 0，脚本 scripts/verify_android_white_balance.py 可复现 |
| 导出 JPEG 再导入 | 本机 Native 成功生成 320×213 预览，ICC 保留 |
| scripts/build_android_m2.ps1 | 主 APK 与 Android Instrumentation 测试 APK 编译成功，最终增量构建 1分33秒 |
| scripts/inspect_android_m2_apk.py 与 apksigner | ARM64/x86_64、JNI 入口、LibRaw版本和 APK v2 签名通过 |

主 APK 为 dist/android-m2/SonyLUTStudio-M2-debug.apk，SHA-256 为 ea4cbcc0ce56a610c7b5394028835d60e2bae059c8c959b13abb9942f7a08da1。设备测试 APK 为同目录 SonyLUTStudio-M2-tests.apk。同目录提供 LibRaw/libjpeg-turbo 源码、许可相关交付和测试报告。日志位于 E:\song lutstudio\m2-work，最终构建日志为 android-final-verified.log。操作说明见 mobile_android/README.md。

本轮修复了 Native EXIF 时间按 UTC 格式化导致的 8 小时偏差、Windows 宏和头文件依赖问题、部分 sRGB ICC 描述使用 UTF-16 导致的重新导入识别问题。最终实拍和重新导入检查通过。

待设备验证与当前范围

- UNVERIFIED_ON_HARDWARE。ADB 无连接设备，本机无可用模拟器。Instrumentation 测试已编译，尚未执行。SAF 系统选择器、权限、真实相册可见性、Android 端元数据保留、JNI 实际运行和性能待真机确认。
- 当前普通 JPEG 按 sRGB 处理，带 ICC 的文件仅接受可识别为 sRGB 的描述，未提供任意 ICC 配置文件的色域转换。
- 预览采用最近邻取样；Activity 重建后需重新选图和 LUT。手动色温为黑体近似，色调标尺为本应用定义。相机白平衡仍为默认选项。
- RAW 沿用 M1 的16位显影基线，已裁切高光不能靠后续曝光恢复。Native 峰值内存及33MP耗时尚无手机实测。
- M3 完善交互、视觉、原图对比和错误重试体验。M4 使用真实手机验证 Creators’ App 导入后的访问、相册读写、色彩观感、耗时和内存，并按实测修复。


## M2 代码复查与界面优化 · 2026-11-27

按用户要求完成代码复查和现有 M2 UI 美化。版本 0.2.1-m2，versionCode 3。未将 M3 整阶段标记为完成。

- 修复失效排队任务仍执行、旧任务进度提示覆盖当前状态的问题；参数修改后提示预览待更新，保存操作保持已有预览状态。
- 修复拒绝不支持文件类型时输入流未关闭的问题，创建私有目录成功后才打开外部流。CUBE 流读取支持取消，过期导入结果清理。新增回归测试。
- 避免 Activity 重建时重复覆盖 ICC 文件；Native JPEG 编码后检查缓冲写入是否成功。
- 界面采用深蓝灰配色和浅蓝操作色，照片预览置于顶部，显示原始照片/LUT文件名，输入输出空间改为下拉菜单。曝光、强度及白平衡分组，底部固定状态、预览与保存按钮。未准备齐文件/色彩空间时禁用操作，JPEG+Log组合显示提示。滑块补充无障碍标签。
- 使用 Paparazzi 1.3.4 本机渲染真实 Compose 代码，检查空白页、已选 RAW、小屏大字体以及展开白平衡的完整页面。截图中的色块为合成测试图。

实际验证

- Python 150 项通过，83.12 秒，1 条可选 Matplotlib 缺失警告。
- Kotlin/JVM 共20项通过，其中16项逻辑测试、4项界面截图测试，0失败。
- 本机 Native CTest 1/1通过；小图JPEG渲染检查通过。
- scripts/build_android_ui.ps1 最终构建成功，1分24秒。包含主APK、设备测试APK和截图。
- ARM64/x86_64 ELF、JNI入口、LibRaw版本与APK v2签名检查通过。签名证书与前一版M2一致。

交付目录 dist/android-m2-ui，主包 SonyLUTStudio-M2-UI-debug.apk。SHA-256 为 1cfaad3be25736bd9920c67a006dc2599440cbe6dbd6ebf37cf085a1e285b9c8。同目录包含界面截图、设备测试APK、第三方源码和校验记录。修复前快照位于 E:\song lutstudio\m2-ui-work\before-ui-20261127-104238.tar，文件级校验通过。日志位于 E:\song lutstudio\m2-ui-work，最终构建日志 delivery.log。

UNVERIFIED_ON_HARDWARE。截图属于本机布局渲染，本轮未在手机上安装运行。手机SAF、相册、性能和Activity重建后重新选图的既有待验/限制继续保留。后续按用户确认推进M3及真机测试。


## Gemini 客户端 UI 设计落地 · 2026-12-02

用户明确要求通过 Gemini Windows 客户端自行撰写提示词并美化界面。本轮实际操作 com.google.gemini.windows，在新对话 https://gemini.google.com/app/7ea7a51423a6e633 上传现有 UI 截图与 StudioEditor.kt。截图仅包含空界面与合成测试色块。

Gemini 自行生成完整美化实施提示词，随后自行生成完整 Kotlin 界面实现。原始提示词位于仓库上级 Gemini UI美化实施提示词 2026-12-02.md；代码原文与提示词同时保存在 dist/android-gemini-ui。Gemini 客户端明确不具备本地仓库访问与构建能力，因此由本地 Codex 完成备份、兼容性核对、接入与构建。

本轮直接采用 Gemini 的 StudioEditor.kt 实现，方向为中性灰暗室，使用紧凑顶栏、统一描边卡片、显式下拉框、等宽数字、RAW/JPEG标签、状态圆点及固定保存栏。MainActivity 仅同步状态栏和导航栏颜色，版本更新为 0.2.2-gemini（versionCode4）。保留 EditorState 和既有回调，Native 两架构库 SHA-256 与前一 UI 版一致。

- 修改前文件级快照 E:\song lutstudio\gemini-ui-work\before-gemini-20261202-143540.tar，归档内容逐项哈希核对通过。
- scripts/build_android_ui.ps1 实际成功，2分50秒，主APK/设备测试APK编译成功。
- Kotlin/JVM 20项通过，0失败，其中4项为Paparazzi界面渲染。普通屏幕、小屏大字体、空状态、RAW和展开白平衡页面截图已目视检查。截图内照片为合成色块。
- ARM64/x86_64 ELF、JNI入口、LibRaw版本及APK v2签名检查通过，签名证书与此前M2版一致。
- 主包 dist/android-gemini-ui/SonyLUTStudio-Gemini-UI-debug.apk。SHA-256 0743875ce62b3ce077a5874222263867d03a513da20bf8d64d00a640323c3b1b。
- 同目录包含 Gemini 原始提示词/源码、布局截图、设备测试包、第三方源码和验证报告。构建日志 E:\song lutstudio\gemini-ui-work\build.log。

UNVERIFIED_ON_HARDWARE。本轮未在真实手机运行。没有重跑未修改的Python/Native算法全量测试，既有M2真机权限、相册与性能待验项继续保留。本轮为用户授权的UI增量美化，不代表M3/M4整阶段验收。

## Android M3 本机验收完成 · 2026-12-02

本次按 Android 增量提示词完成 M3，版本 0.3.0-m3（versionCode 5）。保留 Gemini 灰色暗室风格，当前停在 M3 用户确认点；M4 未开始。

完成内容：

- 长按预览看原图、松开返回；可用按钮固定对比。RAW 对比图为相机白平衡、零 EV、零 LUT 强度的基础显影，不使用灰平 Log 或机内嵌入 JPEG。比较图按照片缓存，切图清除。
- 滑块松手立即更新，停顿 400 ms 后自动刷新。导入/导出/取消/销毁时撤销排队刷新，继续使用请求令牌和 Native 取消防止旧结果覆盖。
- 当前失败操作提供中文原因及重试按钮；参数变化清除旧重试。保存显示全图处理、系统相册写入阶段和不定进度条，不伪造百分比。
- 输入/输出空间显式选择，拦截 JPEG/Log 组合及未支持的空间代码。继续使用 M2 的完整分辨率 Native 渲染、EXIF/ICC 和 MediaStore 回滚实现。
- 新增 M3 构建、交付核验及设备测试脚本，更新 Android README 和架构说明；安装与手工验收见 docs/android-m3-install-and-acceptance.md。

实际证据：

| 检查 | 本轮结果 |
| --- | --- |
| 开工文件级快照 | E:\song lutstudio\m3-work\before-m3-20261202.tar，770 个文件逐项 SHA-256 校验通过；manifest 同目录 |
| 历史产物核对 | M1/M2 APK 哈希与对应报告一致，两个 ABI 的 Native 内容与报告一致；initial-verification.json |
| Python 基线与最终全量回归 | 均为 150 项通过；最终 32.51 秒，1 条既有可选 Matplotlib 缺失警告 |
| Kotlin/JVM 与本机布局截图 | 25 项通过，0 失败/错误/跳过；18 项逻辑测试和 7 项布局截图。新增对比入口、错误重试、保存中截图已目视检查；照片为合成色块 |
| 本机 Native CTest | 1/1 套件通过 |
| 编码前浮点对照 | 4680 组非恒等 LUT 对照通过，最大绝对误差 8.79676755e-10 |
| 实拍 ARW 本机回归 | 7040×4688 完整 JPEG、EXIF/ICC 与原片 SHA-256 未变；8 种合成 JPEG 方向、缩小预览及手动白平衡通过 |
| M3 构建 | scripts/build_android_m3.ps1 成功，最终 1分15秒；主 APK 与设备测试 APK 均编译成功 |
| APK 内容与签名 | 版本、ARM64/x86_64 ELF、7 个 JNI 入口、LibRaw 版本、ICC 和 APK v2 签名检查通过；两个 Native 库与 Gemini UI 版逐字节相同，主包/测试包/旧版证书一致 |
| 设备测试准备 | 6 项已编译：2 项 Native/存储测试及 4 项 Compose 交互测试；脚本语法检查通过，未在设备执行 |

交付目录 dist/android-m3：

- SonyLUTStudio-M3-debug.apk，SHA-256 `b832ead289f0fe5a0abafdef84a30518d0950648216ea72efaac128a76c0cf6e`。
- SonyLUTStudio-M3-tests.apk，以及截图、JVM XML、APK/签名核验报告、基线/最终日志、真实 ARW 回归报告、第三方源码和许可。
- 安装与验收说明.md 提供安装、完整使用步骤、已知限制和逐项 M4 检查表。

UNVERIFIED_ON_HARDWARE。本轮不安装手机、不运行设备测试、不进入 M4。真实 Creators’ App 文件选择、系统权限、相册即时可见性、Android 上 EXIF/ICC、真机颜色、33MP 耗时与峰值内存均待确认后进入 M4。截图与实拍 RAW 回归均为电脑端证据。现有 Activity 重建后需重新选图/LUT、sRGB JPEG 限制、RAW 高光裁切和近似手动白平衡等范围已明确写入安装说明。

# 阶段交接

## Android 0.8.2 · 2026-12-14

[本次调色算法、精度、耗时和验证范围](docs/android-0.8.2-precision.md)。原生精度测试入口为 `precision_tests.cpp`。改动 OKLab 色域映射时，需同步检查 `color_core.cpp` 和 `GpuShaders.kt`。实机重点看深蓝灯光、近白高光渐变、广色域 RAW 与蒙版边缘的预览和导出一致性。

## 阶段 D-1 深度审查修复（Android 0.8.1 / versionCode 26）· 2026-12-09

- 当前 Android **0.8.1 / versionCode 26**。主安装包：`dist/android-0.8.1-phase-d-fix/SonyLUTStudio-0.8.1-debug.apk`（SHA256 `2bf00354dd8cc2c28d7512a5a3765ac558c8e725e7201dee48d39c38c4f3ac71`，**34.9 MiB** / `36,590,223` 字节）；测试包同目录 `SonyLUTStudio-0.8.1-androidTest.apk`（SHA256 `3acade75dd1e08619610c42cb6214ab1e9555b9d6feaf6b6e6590a39207e395b`，**2.67 MiB** / `2,802,286` 字节）。
- 修复 `0.8.0` 审查指出的 6 项问题（暂不做 PC 端，未改动 `desktop_windows/`）：GPU 离屏着色器初始化防崩与首开错误检查、`GpuGradedSmallKey`/`GpuGlowKey` 缓存粒度拆分（柔光/红晕强度滑杆拖拽零离屏金字塔重算）、`GLOW_GRADED` 2×2 线性空间盒式降采样、C++ `renderImage` 像素中心对齐与 `phase_d_tests.cpp` 强制 `srgb.icc` 校验、`FilmEffectsPanel` `canRender`/`重置氛围`/离散切换 `history.seal()` 逻辑优化，及 `PhaseDSettingsTest` 覆盖扩展。
- 本机最终验证：CTest **6/6**（`19.87s`）、黄金向量 **4680/4680**（max error `8.79676755e-10`）、Python **150 passed**（`22.79s`）、Android JVM + Paparazzi **101/101**（`UNIT_TESTS: total=101 failures=0 errors=0 skipped=0`）、`apksigner` v2 校验通过且 `arm64-v8a` / `x86_64` `libsony_lut.so` 均导出全部 16 个 JNI 符号。
- **UNVERIFIED_ON_HARDWARE**：当前无真机连接，手机端 GPU 离屏降采样/增量缓存帧率、首次开启柔光/红晕时的驱动表现与真机导出耗时尚待实机验证。

## 阶段 D-1（光学柔光黑柔/白柔/暖黑柔、胶片红晕与物理颗粒）· 2026-12-09

- 当前 Android **0.8.0 / versionCode 25**。主安装包：`dist/android-0.8.0-phase-d/SonyLUTStudio-0.8.0-debug.apk`（SHA256 `6038f58a82cff96e2f6dfbe996249f1c0463143e969b8be4d18cf958d0b11326`，**34.9 MiB**）；测试包同目录 `SonyLUTStudio-0.8.0-androidTest.apk`（SHA256 `3acade75dd1e08619610c42cb6214ab1e9555b9d6feaf6b6e6590a39207e395b`，**2.67 MiB**）。
- 本轮按用户确认聚焦 Android 端阶段 D-1（暂不做 PC 端，未改动 `desktop_windows/`），完成 C++ 原生引擎（`film_effects.h/.cpp`：线性软膝提取 + 5 级 13-tap Jimenez / 9-tap Tent 金字塔黑柔/白柔/暖黑柔、4 级灯芯保白红晕、PCG 确定性钟形颗粒 + 4096/1024 项预计算查表）、OpenGL ES 3.0 离屏金字塔与 `RGBA16F`/`RGBA8-HDR` 自适应降级、独立「氛围」6 分页 UI（`FilmEffectsPanel.kt`）及持久化/撤销预设兼容。
- 本机测试：CTest **6/6**、Python **150 passed**、黄金向量 **4680/4680**（max error `8.79676755e-10 < 1e-4`）、JVM 单元测试 **101/101** 与 `:app:verifyPaparazziDebug` 全通过，`apksigner` v2 签名及双 ABI 16 个 JNI 导出符号核验通过；本机 `phase_d_probe` 测速 `DSC01921.ARW` 全图基准 `5292.28 -> 8318.05 ms`（`1.57x`）。
- 基线备份：`E:\song lutstudio\phase-d-work-20261209\before\`。
- **UNVERIFIED_ON_HARDWARE**：当前无真机连接，手机端 GPU 离屏柔光帧率、驱动兼容回退与真机导出速度待实机验证。

## 阶段 C（GPU 实时预览 / LUT 烘焙导出 / 视口高清瓦片 / 复查修复与 UI 减干扰优化）与阶段 B 审查修复 · 2026-12-09

- 当前 Android **0.7.0 / versionCode 23**。主安装包：`dist/android-0.7.0-phase-c/SonyLUTStudio-0.7.0-debug.apk`（SHA256 `3c1a6e8deb79c41472f76d3c9e8458694248cceabd08587cc99e3fde401bdb74`，**37.58 MiB**）；测试包同目录 `SonyLUTStudio-0.7.0-androidTest.apk`（SHA256 `c34ff8aac20ec8f952f1979f83958f78cde06861af057c19d49900a2d473b698`，**2.67 MiB**）。
- 本轮完成阶段 B 6 项深度审查修复、阶段 C 三大模块（`BakedColorLut` 导出提速、视口 ROI 高清局部瓦片、`GLES 3.0` 实时预览与 CPU 自动降级）、阶段 C 复查 10 项修复、无干扰看图/调色 UI 优化，以及 **Sony α 光圈 × 3D 棱镜开屏动画**（Android 系统 `AnimatedVectorDrawable` + Compose `OpticalSplashOverlay` + HTML5 Canvas 交互预览与 `FFmpeg` 60fps MP4 视频）。
- 本机测试：CTest **5/5**、Python **150 passed**、黄金向量 **4680/4680**（max error `8.79676755e-10 < 1e-4`）、JVM 单元测试 **95/95** 与 `:app:verifyPaparazziDebug` 全通过；本机 `phase_c_probe` 测速 `DSC01921.ARW` 2.66x（19787.1→7444.71 ms）、33MP JPEG 6.10x（13143.6→2155.95 ms）。
- 基线备份：`E:\song lutstudio\phase-c-work-20261209\before\`。
- **UNVERIFIED_ON_HARDWARE**：当前无真机连接，手机端 GPU 实时预览帧率、触控瓦片交互与真机导出速度待实机验证。

## 阶段 B（宽容度/智能分区蒙版）与阶段 A 修复 · 2026-12-07

- 当前 Android **0.6.0 / versionCode 22**（含 Mask v2 算法优化）。主安装包：`dist/android-0.6.0-phase-b/SonyLUTStudio-0.6.0-debug.apk`（SHA256 `58c88f6bcfbe6be75a9aa456a13d5238d7858807ad324c14e30abbdaa1173768`，34.32 MiB）；测试包同目录 `SonyLUTStudio-0.6.0-androidTest.apk`。
- 阶段 A 修复与阶段 B 完整算法/Mask v2（3 通道彩色导向滤波 `ColorGuidedField`、320px 测地线天空/4 聚类+2 轮 EM 主体/粗糙度肤色保护/微观纹理植被/分位数自适应高光阴影、`PreparedMaskLayer` 热循环预计算及 UI 边缘柔和滑块）均在 `v2` 下生效，保留 `v1` 经典路径 4680 组参考向量误差 `8.79676755e-10 < 1e-4` 零回归。
- 四类场景对照图、实拍 `DSC01921.ARW` 与 `mask_algo_v2_showcase.png` 保存在 `dist/android-0.6.0-phase-b/comparisons/`，构建测速报告见 `dist/android-0.6.0-phase-b/build-benchmark.json`。
- 备份目录：`E:\song lutstudio\phase-b-work-20261207\before\`。
- **UNVERIFIED_ON_HARDWARE**：真机性能、触控手势、场景识别实际耗时与真机出图色彩仍待手机连接后实测。

# Phase 3 交接

## 图像管线优化 · 2026-12-04

- 当前 Android 0.3.11 / versionCode 16。已完成内存预览、800→1600 两级预览、最多四线程分块调色导出；最终显影及色彩算法保持兼容。
- 76 项 JVM/截图测试、2 项 Native CTest、11 组导出逐字节对照及 12 组内存预览验证通过。本机 JPEG 导出中位数 11.686s → 4.031s，手机速度未实测。
- 安装包：dist/android-0.3.11-pipeline/SonyLUTStudio-0.3.11-debug.apk；同目录含计划、验收说明、verification.json 与构建/验证日志。备份：E:\song lutstudio\pipeline-work-20261204\before。
- UNVERIFIED_ON_HARDWARE：设备测试 APK 已编译，但无设备连接，JNI Bitmap 真机测试及交互/性能尚未执行。GPU、局部高清及新高光算法列为后续独立阶段。

## 内置用户 LUT 文件夹 · 2026-12-03

- Android 0.3.10 / versionCode 15。将 E:\照片\lut 下 11 份有效 CUBE 原样打入 assets/bundled-luts，共 21.51MiB。全部经本机 Native Cube 解析器校验，APK 内文件 SHA256 与原件一致；跳过 FCP effectsPreset、macOS 隐藏旁车文件和名称带 .cube 的目录。原文件未修改。
- 首次启动在后台将内置 LUT 安装进私有文件库，采用内容 SHA 生成稳定 ID、流式复制、临时文件及安装台账。后续启动不重复复制，不覆盖用户名称/分类/收藏；删除后保持删除，点击“恢复内置”才补回缺失项，保留已有文件的自定义信息。
- “整理 LUT”保留名称与分类编辑、收藏/搜索，新增“导入新 LUT”和“恢复内置”按钮。用户自行导入仍沿用现有校验和私有副本流程。未根据文件名猜测输入/输出色彩空间，首次使用按 LUT 作者说明选择格式。
- scripts/build_android_bundled_luts.ps1 构建及既有截图校验通过；76 项 JVM/截图测试全部通过，新增首次安装、升级保留自定义信息、删除与恢复、复制失败重试共 4 项。Native 库与 0.3.9 逐字节一致，设备测试包已编译；真机交互未测。
- 交付 dist/android-0.3.10-bundled-luts/SonyLUTStudio-0.3.10-debug.apk，约 33.6MiB，同证书可覆盖升级。SHA256：adf5a88e89b7f09ab2b4a87d533d1783a7069621b8b5e00d06c4c5a1e95b5288。同目录含源 LUT 清单、打包核验 JSON、测试 XML 和构建日志；源文件备份、打包/核验脚本位于 E:\song lutstudio\bundled-luts-work-20261203。
- UNVERIFIED_ON_HARDWARE：真实安装后的首启复制、重命名、恢复及系统选择器导入仍需手机验收。

## 撤销、预设、滑动对比与 LUT 整理 · 2026-12-03

- Android 0.3.9 / versionCode 14。参数区新增撤销、重做、个人预设、整理 LUT 入口。撤销历史最多 60 步，只保存参数快照，连续滑块事件合并，手势结束封口；修改已撤销的记录会舍弃重做分支。换文件清空历史并沿用自动重置规则。
- PersonalPreset 保存名称、LUT ID、色彩空间及所有调节/导出参数，支持套用和确认删除，采用独立原子 Properties 文件持久化。套用保留当前照片，可撤销；预设引用的 LUT 已移除时给出提示，不修改当前设置。
- 预览和全屏均新增“滑动对比”开关，左侧为原图、右侧为调色图，拖动竖线中间的双向箭头调整分界。复用缓存 Bitmap 和当前缩放，不重新解码或调用 Native。原有长按及点击原图对比仍保留。
- LUT 整理支持收藏星标、只看收藏、名称/分类搜索、分类筛选、改名和分类编辑；数据写入原 LUT 的私有元数据，保持 Cube 内容及色彩空间。原文件库仍提供导入和移除入口。
- scripts/build_android_creative_tools.ps1 实际构建通过；72 项 JVM/截图测试通过，0 失败/错误/跳过，新增历史合并/分支、切换清空、预设持久化和 LUT 整理不改内容的测试。已查看实际 Compose 工具栏渲染图（测试色块）。图片处理 Native 库两种 ABI 与 0.3.8 逐字节一致。
- 交付 dist/android-0.3.9-creative-tools/SonyLUTStudio-0.3.9-debug.apk，签名与 0.3.8 相同。SHA256：de8e84f4ee8f7d50bdbcf132fc580678e2b6bba92c375b469b91859d6dc49ae7。同目录含 creative-editor.png、测试 XML、核验 JSON 和构建日志；修改前 Kotlin 源文件备份和集成/核验脚本位于 E:\song lutstudio\creative-tools-work-20261203。
- UNVERIFIED_ON_HARDWARE：真机滑动对比、对话框触控、实际撤销/预设套用及文件持久化交互尚未实测。

## 切换照片或 LUT 自动重置 · 2026-12-03

- Android 0.3.8 / versionCode 13。导入新照片/新 LUT，或从文件库换成另一份文件时，自动恢复默认调节：强度 100%、曝光 0EV、对比度/饱和度 100%、相机白平衡、色温 5500K、色调 0、JPEG 质量 95，并清除旧导出回执。预览缩放回到适应窗口，原图对比及全屏状态也随文件身份重置。
- 新增 SelectionSettings.kt，以文件 ID 判断切换；同名但不同文件仍重置，重新点选当前文件不清掉已有调节。换照片时沿用当前 LUT 的格式；换 LUT 时使用该 LUT 自身记录的色彩空间，无记录则需明确选择，避免继承另一 LUT 的错误格式。普通调参或重启 App 不触发切换重置，新的默认参数会持久保存。
- MainActivity 统一应用 SavedSession 设置，确保原有恢复与手动重置路径同步；手动重置按钮仍按原界面说明保留导出质量，自动换文件重置则将质量设为 95。StudioEditor 的预览状态按照片/LUT 文件 ID 组合记忆，修正同名新文件沿用旧缩放的情况。
- scripts/build_android_auto_reset.ps1 实际构建、截图校验通过；66 项 JVM/截图测试通过，0 失败/错误/跳过。其中 7 项覆盖新照片、新 LUT、未知色彩空间、当前文件重选、同名新文件和持久化。新增照片/LUT 切换后缩放归位的设备交互测试，已编译，未在设备运行。
- 交付 dist/android-0.3.8-auto-reset/SonyLUTStudio-0.3.8-debug.apk，证书与 0.3.7 相同，可覆盖升级。SHA256：c77a99b27fea4d2db05ab5802c5114b94097449d86e08db14f639a22a0c4a261。同目录含 build.log、verification.txt、reset-verification.json、selection-tests.xml。两种 ABI 的图片处理库与 0.3.7 逐字节一致；关键源文件修改前备份及交付核验脚本位于 E:\song lutstudio\auto-reset-work-20261203。
- UNVERIFIED_ON_HARDWARE：真实选择器导入、库内切换、实际参数显示和预览缩放归位仍需手机验收。

## 导入、预览及导出提速 · 2026-12-03

- Android 0.3.7 / versionCode 12。Native/LibRaw 显式启用 -O2，JPEG 库使用 Release，ARM64 启用 SIMD；未启用 fast-math。实际 ARM64/x86_64 编译参数、JPEG CMake 缓存及 APK 内新 JNI 入口均已核对。
- 新增 pipeline_cache：缓存最近两份解析后的 LUT；缓存最多两份精确采样的预览底图，总预算 32MiB。照片路径/大小/修改时间、预览边长、方向、温度和色调参与键；原图对比及重复调参可复用解码结果。只缓存现有采样结果，不缩减全尺寸导出；超过预算时直接沿用原处理路径，不额外复制大图。
- 去掉每像素 stable_sort 的临时分配，复用 sRGB 编码结果，以 256 项精确查表替代重复的 8-bit sRGB 解码幂运算，并跳过零强度时无用的 LUT 插值。LUT 导入改为 256KiB 流式复制，直接在最终私有路径解析并预热缓存；验证失败时回滚文件及元数据。照片导入和相册写入缓冲改为 256KiB，复用已查询的文件名；明确选择文件或恢复会话后立即排入预览，滑块仍保留 400ms 防抖。
- 本机 Windows x64 / MSVC Release 同图测速：7040×4688 JPEG、非恒等 33 阶 LUT、JPEG 95、同对比度/饱和度，三次中位数。冷预览 1.422s→1.178s；全尺寸处理 16.943s→11.627s（约少 31% 时间），两类输出均逐字节一致。单个同进程采样：底图缓存后两次预览 569/577ms；LUT 103ms 冷解析、0.127ms 缓存查找。此为电脑处理耗时，不代表 Android 端到端响应时间。
- 59 项 JVM/截图测试通过，0 失败/错误/跳过；Native CTest 2/2 通过。与修改前二进制逐字节比较：真实 ARW 全尺寸、预览、手动白平衡，以及 JPEG 8 种旋转方向共 11 例全部一致；缓存冷/热结果一致，ICC、尺寸及原片 SHA 保持。设备测试包已编译，尚未真机测速或验证导入/相册写入。
- 交付 dist/android-0.3.7-performance/SonyLUTStudio-0.3.7-debug.apk，证书与 0.3.6 相同，可覆盖升级。SHA256：7daf30b80428cfa27250b8189d67fffa19712f9640a93d82b6d7d17ccdab4154。同目录含构建/核验日志、测速 JSON、画质比对 JSON 及实际编译配置。关键源文件备份、修改前二进制、原始测速脚本和图片比对位于 E:\song lutstudio\performance-work-20261203。构建脚本 scripts/build_android_performance.ps1。
- UNVERIFIED_ON_HARDWARE：手机导入复制耗时、首次 RAW 显影、JPEG SIMD 实际运行效果和最终导出耗时仍需设备实测。手动改变 RAW 白平衡需要新的解码结果，不保证命中底图缓存。

## 全屏预览与快速缩放 · 2026-12-03

- Android 0.3.6 / versionCode 11。照片预览增加缩小、放大、比例、适应窗口和全屏按钮；支持 1～8 倍缩放、双指缩放、拖动、双击放大/恢复及长按原图对比。全屏对话框隐藏系统栏，支持退出按钮和系统返回；关闭后保留编辑区原有缩放状态。
- 新增 PhotoPreview.kt 与 PreviewTransform.kt。复用 MainActivity 已生成的 1600px 预览 Bitmap，remember 缓存 ImageBitmap 包装，拖动/缩放只更新 graphicsLayer；不重新解码、复制 Bitmap 或调用 Native 渲染。拖动偏移独立于缩放比例状态，拖动时无需重组按钮区。未修改 MainActivity、Native 或会话数据。
- scripts/build_android_fullscreen_preview.ps1 实际构建通过；57 项 JVM/截图测试全部通过，0 失败/错误/跳过，包含缩放锚点、实际图像边界、缩放限制、尺寸变化及未完成布局时的边界测试。已查看竖横屏全屏、放大、普通编辑和小屏大字体的真实 Compose/Paparazzi 渲染图（测试色块）。设备测试增加全屏/缩放不触发渲染回调的验证，已编译。
- 交付 dist/android-0.3.6-fullscreen-preview/SonyLUTStudio-0.3.6-debug.apk，签名与 0.3.5 相同，可覆盖升级；SHA256：9c7c2b7b7bd468305a6d40e865bdb130263d88d766504ede1c05c728ef65b8cc。同目录含 7 张截图、build.log、verification.txt。
- 修改前备份：E:\song lutstudio\fullscreen-preview-work-20261203\before。adb 未发现连接设备；未验证真机手势、沉浸系统栏、点击响应延迟或帧率，UNVERIFIED_ON_HARDWARE。

## 照片预览与参数分区 · 2026-12-03

- Android 更新为 0.3.5 / versionCode 10。StudioEditor 将照片预览移出参数滚动区；竖屏为上方固定照片、下方独立滚动参数，宽横屏为左侧照片、右侧参数。参数分页和底部预览/保存按钮保持可见，切换分页从该页顶部开始。
- 文件库入口移到参数区；照片完整适配画布，保留长按/点击原图对比。预览内部用权重分配画布高度，为文件名、RAW 说明和大字体自动留出空间。未修改 MainActivity、会话持久化或 Native 出图链。
- scripts/build_android_fixed_preview.ps1 实际构建成功；47 项 JVM/截图测试通过，0 失败/错误/跳过。检查了普通竖屏、横屏、小屏大字体及空态的实际 Compose/Paparazzi 渲染图，色块为测试图片。新增滚动和切换分页时保持照片位置的设备交互测试，已编译，尚未在设备执行。
- 交付 dist/android-0.3.5-fixed-preview/SonyLUTStudio-0.3.5-debug.apk，同目录含 4 张截图、build.log、verification.txt。APK 签名校验通过，证书与 0.3.4 Gemini UI 版相同，可覆盖升级；SHA256：642dedaba5523a96a9d26c2688b2c6c12c622213405c8d9304a77c2fbc94fe8d。
- 源文件修改前备份：E:\song lutstudio\fixed-preview-work-20261203\before。未连接真机验证触控、导入或保存，UNVERIFIED_ON_HARDWARE。

## Gemini UI 美化落地 · 2026-12-03

- 从桌面 Gemini 当前任务会话取得完整代码，仅替换 StudioEditor.kt 与 ImportedLibraryPanel.kt；未改 MainActivity、QuickTone、ExportInfo、Native 处理链或版本号。原始代码位于 E:\song lutstudio\gemini-ui-polish-20261202\*.gemini.kt；修改前备份 before-apply-20261203-121340/。
- 新界面采用照片优先布局、色彩/色调/白平衡/导出分段栏、中心基准滑块、分段色彩空间与质量选项、自绘线性图标及紧凑文件库。
- scripts/build_android_0_3_4.ps1 实际执行成功（2分59秒）；testDebugUnitTest 44项通过，0失败/错误/跳过；assembleDebug、assembleDebugAndroidTest、recordPaparazziDebug 全通过。已查看空态、编辑、色调、文件库、导出与小屏大字体的最新真实 Compose 渲染图；编辑图使用测试色块，色调/导出图为独立组件截图。
- 交付 dist/android-0.3.4-gemini-ui/，包含安装包、6张截图及构建日志。APK SHA256：88b3db5f55cf86115cb996a1d5e5a538adb1b2d193440b1c8e7bfdfacd6810e3。
- 尚未连接真机验证点击、导入和相册保存，UNVERIFIED_ON_HARDWARE；本轮未将渲染图冒充真机截图。M4未开始。

> 当前版本为 Android 0.3.4：新增对比度、饱和度、快捷调节和重置，保留文件库、JPEG 质量和图标。已通过本机构建及测试；手机未连接，UNVERIFIED_ON_HARDWARE，M4 未开始。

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

2026-11-25。Windows 闭环优化、样本复用和数值模型导出已通过总规范所列的 Mock 验收。软件版本 0.4.0。当前停在 Phase 3。上阶段原始记录保存在 [Phase 2 交接存档](docs/phase2-handoff.md)。

## 可复现的结果

在项目根目录运行。用于重跑基准的输出目录须选新名字；以下目录为本次保留的正式证据。

| 命令或检查 | 实际结果 |
| --- | --- |
| .venv/Scripts/python scripts/verify_all.py | 开工前 125 项通过。最终 137 项通过、0 失败、0 跳过，30.58 秒。唯一警告为 Colour 缺少可选 Matplotlib 绘图组件。 |
| .venv/Scripts/python desktop_windows/scripts/phase3_benchmark.py dist/phase3 | 2 份合成 LUT，2 种模式，6 次搜索。每次另拍 1 张独立模拟场景。汇总见 [帧数与误差](dist/phase3/summary.json) 和 [两种模式对比](dist/phase3/comparison.json)。 |
| .venv/Scripts/ctest --test-dir .work/crsdk-sdk --output-on-failure | Phase 2 已构建的 SDK 桥接层回归，1/1 通过。 |
| .venv/Scripts/python -m pip wheel --no-index --no-deps --no-build-isolation ./desktop_windows -w dist | 已生成 dist/sony_lut_studio-0.4.0-py3-none-any.whl，39823 字节。首次将本地目录写成包名导致 pip 查找失败，改为 ./desktop_windows 后成功。 |
| pip install --no-index --no-deps --target .work/phase3-wheel-final 加上述 Wheel 路径 | 从独立目录导入 cli 并运行 --help 通过。项目虚拟环境也已安装 0.4.0 可编辑版本，sony-lut-calibrate --help 和 pip check 通过。 |
| .venv/Scripts/python .work/phase3-replay.py | 复用上一阶段同帧 DSC01921.ARW/JPG。两份 SHA-256 匹配存档，主图解码及 EXIF 读取成功，ISO 1000、1/160 秒、f/1.8。两图取景不同，缺少对应角点时拒绝评分。见 [回放记录](dist/phase3/phase2-replay.json)。 |

| 模式与模拟 LUT | 已有有效搜索样本 | 搜索帧 + 独立验证帧 | 起始 → 最佳平均 ΔE00 | 独立验证平均 ΔE00 |
| --- | ---: | ---: | ---: | ---: |
| PP · muted | 0 | 3 + 1 | 13.29 → 0.68 | 0.93 |
| Creative Look · muted | 0 | 17 + 1 | 13.29 → 1.40 | 1.59 |
| PP · soft，复用历史 | 3 | 2 + 1 | 5.68 → 0.92 | 0.99 |
| PP · soft，独立冷启动对照 | 0 | 11 + 1 | 5.68 → 0.92 | 0.99 |
| Creative Look · soft，复用历史 | 11 | 2 + 1 | 5.68 → 1.03 | 0.99 |
| Creative Look · soft，独立冷启动对照 | 0 | 11 + 1 | 5.68 → 1.03 | 0.99 |

两次 soft 的对照使用相同目标、机位、阈值、预算和随机种子，区别在于数据库是否已有样本。两份基准 LUT 都只改变饱和度，优化空间为相应模式的饱和度档位。Creative Look 首轮的 17 张搜索帧包含 6 张颜色簇全部剪裁的候选，这些帧有收件记录并计入预算，未参与模型训练。早期基准运行会在这种候选上退出，本阶段已修复并补充回归。每次导出的校准会话、配方和模型均通过相应共享契约。

## 工程改动

| 新建或修改 | 内容 |
| --- | --- |
| desktop_windows/src/sony_lut_studio/calibration/{__init__,sampling}.py | 色卡布局检测、方向核验、手选四角透视采样，32 个固定颜色簇、剪裁筛选、肤色与灰阶指标、亮度 EMD。 |
| desktop_windows/src/sony_lut_studio/optimizer/{__init__,capture,loop,model,cli}.py | 接入相机和 Phase 1 色彩核心，Optuna ask/tell、Latin Hypercube 初始设计、高斯过程期望改进、高维时按 ARD 长度尺度保留 10 维、停止条件、独立验证、配方与对比报告。SQLite 按相机来源和环境隔离。PP 和 Creative Look 分别训练 RBF + Ridge，支持重训、预测方差、域外提示和以共享格式导出。 |
| desktop_windows/src/sony_lut_studio/camera/{control,mock}.py | 临时拍摄参数恢复与进程中断后的快照识别。恢复时排除会随快门变化的状态读数。Mock 支持第二个构图和标准色卡布局。 |
| desktop_windows/src/sony_lut_studio/color_engine/{comparison,spaces}.py | 同时支持普通 JPEG 和含 sRGB 主图的 MPO；复用同一 ARW 线性 XYZ 解码入口。 |
| shared/schemas/calibration_session.v1.json | 允许模拟样本使用实际 .npy 文件名，硬件来源继续要求 .ARW。原有样例和契约回归均通过。 |
| desktop_windows/{pyproject.toml,requirements-test.txt} | 0.4.0 版本、命令入口、Optuna 和依赖锁定。 |
| desktop_windows/tests/test_phase3.py，desktop_windows/scripts/phase3_benchmark.py | 新增 12 个测试及可独立运行的验收基准。覆盖真实入口、模型黄金向量、双模式、两种采样、回读与恢复、来源隔离、收敛与复用。 |
| docs/phase3-calibration.md，docs/phase3-mock-pp.json，docs/phase2-handoff.md，PROJECT_STATUS.md，PHASE_HANDOFF.md | 操作说明、示例、历史记录、当前进度与交接。 |

## 运行与恢复

Python 3.13 环境沿用项目 .venv。主要依赖为 Optuna 4.5.0、NumPy 2.2.6、SciPy 1.15.3、colour-science 0.4.6、rawpy 0.25.1、Pillow 11.3.0。SQLite 使用 Python 自带驱动。完整 Python 依赖版本见 desktop_windows/requirements-test.txt。硬件桥接层继续使用 Sony CrSDK 2.02.00 Win64。

从 [运行说明](docs/phase3-calibration.md) 进入。dist/phase3 下各次运行分别保留 report.json、progress.json、recipe.v1.json、surrogate_model.v1.json 和逐帧文件。history.sqlite 包含两种模式各自的可复用样本，control.sqlite 用于独立冷启动。模拟结果的来源统一为 SIMULATED。自然场景的精度等级为 LOW。中断后可复用已入库样本，在新的输出目录重新拟合；待恢复的机身快照应先按 Phase 2 的操作流程恢复。

## 真机边界与下一步

Phase 2 已实测 A7C II 固件 2.01 的 USB 连接、同帧 RAW+JPEG 回传、PP1 饱和度和 Creative Look 对比度各一项写入与还原。Phase 3 只离线读取存档，本次真机拍摄 0 张。真机标准色卡识别率、自然场景误差、跨场景泛化、不同 Gamma 的共有 ISO 和硬件样本复用效果仍待控制光照下测量。真实色卡检测异常时可手选四角。真实自然场景须先给出两幅图中相同区域的四角。域外预测需要补拍；模型方差尚未用真实 A7C II 校准。

继续保留静态 JPEG、PP 和 Creative Look 独立建模、调用公开官方 SDK、读回与恢复、手动降级及配方脱机使用等约束。Phase 4 的进入条件是用户明确确认 Phase 3 验收。确认后，Windows GUI 可调用本阶段的校准入口、人工调整卡、报告和配方；本次交付截止于 Phase 3。

## Phase 3 真机补测 · 2026-11-25

使用官方 SDK 在 A7C II 固件 2.01 的 PP1 拍摄两张。饱和度从 0 临时写入 −12，回读一致，拍摄后恢复为 0。两张均收到同帧 ARW 和 JPG，并解码、校验哈希。两张均为 M 档、MF、1/400 秒、f/1.8、ISO 204800（EXIF 扩展字段）。JPEG 平均 Lab 彩度从 6.15 降至 3.67。本次只验证单个参数和单场景效果。目标 LUT 色差、Creative Look 和完整真机闭环仍待验证。正式闭环前应使用适合场景的固定 ISO，并配置 RAW/JPEG 对应区域。高 ISO 时 JPEG 旧 ISO 字段会得到 65535，现有闭环还需补充扩展 ISO 解码支持。证据见 [.work 真机验证记录](.work/phase3-pp1-live-20261125T153438Z/verification.json)。


## Phase 3.5 交接 · 2026-11-26

当前进度为增量开发前核查完成，待用户确认 Phase 3A。Python 基线 137/137 和 SDK 桥接层 CTest 1/1 通过。快照、命令、退出码、三份 RAW 样本路径和哈希见 [Phase 3.5 增量计划](docs/phase3.5-dual-mode-plan.md)。

接手先复核当前 Git 与基线状态，再复用色彩核心为模式 B 增加 Windows 成片 JPEG 入口。已有 `render_arw()` 是校准参考图入口，输出 PNG 和 Lab 文件。保留原调用契约并用真实 ARW 验收完整分辨率输出。后续 Phase 3B 负责在 Android 自研开发前实际验证 A7C II 到红米的自动 FTP 收件。

## Phase 3A 交接 · 2026-11-26

Windows 单张与监听入口位于 desktop_windows/src/sony_lut_studio/color_engine/jpeg.py。spaces.py 增加独立的 Rec.709/Gamma2.4 选项。对应测试在 desktop_windows/tests/test_phase3a_jpeg.py。旧校准输出仍由 render_arw 负责。

从项目根目录用 PowerShell 运行下列命令。示例使用仓库内恒等 LUT，输出请指定尚未存在的文件名。

~~~powershell
.\.venv\Scripts\python.exe -m sony_lut_studio.color_engine.jpeg ".work/usb-frame-20261125T145604761565Z/DSC01921.ARW" ".work/sample-render/DSC01921.jpg" --lut "shared/test_vectors/identity_17.cube" --input-space sRGB --output-space sRGB
~~~

目录模式使用同一命令，加 --watch 并把前两个位置参数分别换成接收目录和输出目录。每两秒扫描一次，连续两次大小和修改时间一致且没有写入者占用时尝试解码。失败记录路径和原因，下轮重试。接收方能控制落盘时宜使用临时扩展名，传完再改成 .ARW。同名成片会跳过，更换 LUT 时请选新输出目录。Ctrl+C 停止监听。

本轮 147 项 Python 测试通过，CTest 1/1 通过。真实历史 ARW 的 SHA-256 与 Phase 3.5 快照记录一致。JPEG 已重新解码并核对 7040 × 4688、ILCE-7CM2、拍摄时间、标准方向与 sRGB ICC。数值回归在 JPEG 编码前进行。首次测试发现 Pillow 写入合成测试 TIFF 时无法解析嵌套 EXIF，已让测试直接写入可读取的 TIFF/IFD 数据，最终全量回归通过。测试记录位于 .work/phase3a-run/。下一阶段为 Phase 3B 真机 FTP 探针，等待用户确认。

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

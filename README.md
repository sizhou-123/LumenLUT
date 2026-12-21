<div align="center">

<img src="mobile_android/branding/app-icon-preview-256.png" alt="光匣 LumenLUT Icon" width="112" height="112" />

# 光匣 · LumenLUT

**面向全品牌相机与手机摄影师的 Android 离线 RAW / 3D LUT 专业调色与成片工作室**  
（原名 Sony LUT Studio，保留原包名 `studio.sonylut.android` 以支持覆盖升级）  
兼含 Windows / Python 离线 LUT 分析、机身配方反推与共享色彩契约引擎

[![CI](https://github.com/sizhou-123/LumenLUT/actions/workflows/phase-checks.yml/badge.svg)](https://github.com/sizhou-123/LumenLUT/actions/workflows/phase-checks.yml)
![Android Version](https://img.shields.io/badge/Android-v0.9.2%20(code%2030)-0078D4)
![C++20 / NDK](https://img.shields.io/badge/Native-C%2B%2B20%20%7C%20NDK%2028%20%7C%20GLES%203.0-5C2D91)
![Python](https://img.shields.io/badge/Python-3.11%2B%20%7C%20v0.4.0-3776AB)
![License](https://img.shields.io/badge/License-MIT-2EA043)

</div>

---

## 项目简介

**光匣 · LumenLUT**（原名 Sony LUT Studio）围绕全品牌相机与手机摄影工作流打造两套相互兼容的本地色彩引擎：

1. **Android 本地摄影/视频调色与成片主线（[`mobile_android/`](mobile_android/README.md)，`v0.9.2` / `versionCode 30`，正式 Release 签名）**：
   支持索尼 `.ARW`、佳能 `.CR2/.CR3`、尼康 `.NEF/.NRW`、富士 `.RAF`、松下 `.RW2`、奥林巴斯 `.ORF`、徕卡/宾得/哈苏/适马/手机 `.DNG/.PEF/.3FR/.X3F` 等 25 种 RAW，以及 **HEIC / HEIF / PNG / WebP / JPEG**（含 Display P3 / Adobe RGB 广色域自动转换）与系统相册直达；同时提供 **照片 + 视频双模式**、多品牌 Log 输入（Sony S-Log3 / Canon Log 2 & 3 / Nikon N-Log / Fuji F-Log & F-Log2 / Lumix V-Log / Apple Log）、单滑块 + 逐项眼睛隐藏 UI、视频一级校色/起止裁剪/非 AAC 音轨自动转码、批量套用导出、可开关 RGB 直方图/亮度波形、LUT 批量/ZIP 导入与版本化预设 JSON 备份。照片导出至 `Pictures/LumenLUT`，视频导出至 `Movies/LumenLUT`。
2. **Windows / Python 离线 LUT 分析与共享契约内核（[`desktop_windows/`](desktop_windows/)、[`shared/`](shared/)）**：
   提供 4 份Draft 2020-12 版本化 JSON Schema 契约、A7C II 机身参数空间定义、离线 3D LUT 色彩分析器（`sony-lut-analyze`，输出 Picture Profile / Creative Look 候选配方）、封闭式校准优化器（`sony-lut-calibrate`）以及可选的 Sony CrSDK C++20 相机通信桥（`desktop_windows/crsdk_bridge/`）。

> **开源仓库说明**：为避免第三方版权风险，公开 GitHub 仓库与发行版 APK **不包含任何第三方内置 `.cube` LUT 文件**。首次打开 App 后，直接点击界面中的 **「导入新 LUT」** 选择你自己的 `.cube` 文件即可；本地构建也支持自行放入 `.cube` 文件。

---

## 界面预览（Paparazzi 真实渲染截图）

| 工作室主界面与 LUT 胶片条 | 智能场景分区与渐变蒙版 |
| :---: | :---: |
| <img src="mobile_android/app/src/test/snapshots/images/studio.sonylut.android_AtelierShowcaseScreenshotTest_fullAtelierWithLutFilmstrip.png" width="320" alt="主界面与 LUT 胶片条" /> | <img src="mobile_android/app/src/test/snapshots/images/studio.sonylut.android_PhaseBScreenshotTest_localMaskWorkbench.png" width="320" alt="智能场景分区蒙版" /> |

| 光学柔光 / 红晕 / 颗粒「氛围」面板 | 横屏双栏协同调色布局 |
| :---: | :---: |
| <img src="mobile_android/app/src/test/snapshots/images/studio.sonylut.android_PhaseDScreenshotTest_filmEffectsAtmospherePanel.png" width="320" alt="氛围面板" /> | <img src="mobile_android/app/src/test/snapshots/images/studio.sonylut.android_LandscapePreviewScreenshotTest_landscapeWithPreview.png" width="420" alt="横屏调色布局" /> |

---

## 双版本色彩处理管线

为保证历史工程与 4680 组参考色块向量**一比特不变**，Android 引擎显式隔离了 `v1 经典` 与 `v2 进阶` 两条处理管线：

```text
ARW (16-bit RAW via LibRaw) / JPEG (via libjpeg-turbo)
  │
  ▼
[1. 前校正层 · 线性空间]
  ├─ RAW 高光重建 & 动态余量预缩放 (v2)
  ├─ 线性空间统一白平衡：Bradford 色适应矩阵（支持 RAW & JPEG 白平衡）
  ├─ 线性曝光调整 (2^EV)
  └─ 色域柔和压缩 Gamut Compression (v2)
  │
  ▼
[2. 核心风格层 · 3D LUT]
  ├─ 编码至 LUT 输入空间（sRGB / S-Log3 S-Gamut3.Cine）
  ├─ 3D LUT 四面体插值（Tetrahedral Interpolation）
  ├─ AgX 风格高光柔和滚降 Highlight Rolloff (v2)
  └─ 回转 sRGB/Rec.709 并按强度 (0%–100%) 与基础显影混合
  │
  ▼
[3. 后润色与胶片氛围层 · 感知空间] (v2)
  ├─ 局部高光 / 阴影分离调节（O(N) 彩色导向滤波 Guided Filter）
  ├─ 胶片 S 曲线对比度（Sigmoid）& OKLab 自然饱和度 / 色彩密度
  ├─ 三组记忆色 OKLCh HSL（肤色橙 / 天空蓝 / 植物绿）
  ├─ 8 层智能场景自动分区（天空/主体/肤色/植被/高光/暗部）+ 线性/径向渐变蒙版
  └─ 光学柔光（黑柔 / 白柔 / 暖黑柔 5 级金字塔）+ 胶片红晕 + 物理颗粒
  │
  ▼
[4. 双路渲染输出]
  ├─ 实时预览：OpenGL ES 3.0 GPU 管线（RGBA16F / RGBA8-HDR 自动降级 + CPU 自动回退）+ 视口 ROI 高清局部瓦片
  └─ 全尺寸导出：3D LUT 合并烘焙加速（33³/49³/65³）+ 4:4:4 JPEG + sRGB ICC + EXIF
```

### 核心特性一览

| 能力维度 | `v1 经典` | `v2 进阶`（阶段 A / B / C / D-1） |
| :--- | :--- | :--- |
| **色彩兼容性** | 严格对齐 4680 组黄金参考向量（最大误差 `< 1e-4`） | 引入胶片质感与宽容度算法，不改变老工程默认观感 |
| **白平衡与曝光** | RAW 相机/手动色温色调，EV 线性缩放 | Bradford 色适应矩阵，打通 JPEG 白平衡；RAW 高光重建与余量预缩放 |
| **高光与色域** | 标准编码域混合 | ACES 风格色域压缩 + AgX 高光柔和滚降 |
| **色调与色彩** | 线性对比度与 BT.709 饱和度 | Sigmoid 胶片 S 曲线、OKLab 自然饱和度/色彩密度、肤/天/绿记忆色 HSL |
| **局部调色与蒙版** | — | 320px 智能场景识别（天空/主体/肤色/植被/高光/暗部）+ 线性/径向渐变（最多 8 层） |
| **光学氛围滤镜** | — | 黑柔 / 白柔 / 暖黑柔（5 级 Jimenez/Tent 金字塔）、4 级灯芯保白红晕、PCG 确定性钟形颗粒 |
| **预览与导出加速** | 800→1600 两级 CPU 内存预览 | OpenGL ES 3.0 实时预览 + 视口局部高清瓦片 + 3D LUT 烘焙加速全尺寸导出 |
| **创作工作流** | 导入库、参数保存、95/98/100 导出 | 60 步撤销/重做、个人预设持久化、长按/固定/滑动对比、1～8 倍双指缩放全屏看图 |

---

## 快速开始

### 1. 安装 Android App（APK）

1. 前往本仓库的 [GitHub Releases (`v0.9.2`)](https://github.com/sizhou-123/LumenLUT/releases/tag/v0.9.2) 下载 `LumenLUT-0.9.2-opensource-release.apk`（正式 Release 签名，仅含开源代码与授权许可文本，不含第三方 `.cube` 文件）。
2. 在 Android 10+（`minSdk 29`）手机上安装该正式签名 APK（若此前装过旧版 debug 签名包，需先备份预设并卸载重装一次）。
3. 从系统相册/文件管理器直接分享或打开任意主流相机 RAW / HEIC / JPEG 照片或 SDR/Log 视频。
4. 打开 **光匣 · LumenLUT**：
   - 点击 **「导入照片」** 或切换至 **「视频」** 模式选择素材；
   - 点击 **「导入新 LUT」**（或「整理 LUT → 批量/ZIP」）选择本地 `.cube` 文件，并按 LUT 说明指定**输入/输出色彩空间**；
   - 在底部 **「色彩 / 色调 / 局部 / 氛围 / 白平衡 / 导出」** 面板中调节参数（支持单滑块、逐项眼睛隐藏、直方图/亮度波形与批量导出），照片保存至 `Pictures/LumenLUT`，视频保存至 `Movies/LumenLUT`。

### 2. 本地源码构建与测试

详细环境配置、NDK/CMake 要求与 CI 说明请阅读 [构建与测试指南](docs/BUILD_AND_TEST.md)。

- **Android 开源版构建与 JVM / 截图验证**：
  ```bash
  cd mobile_android
  gradle :app:testDebugUnitTest :app:verifyPaparazziDebug :app:assembleDebug -PexcludeBundledLuts=true
  ```
- **C++20 核心引擎本机 CTest 验证**：
  ```bash
  cmake -S mobile_android/app/src/main/cpp -B .work/ci-native-ninja -G Ninja -DCMAKE_BUILD_TYPE=Release
  cmake --build .work/ci-native-ninja --parallel
  ctest --test-dir .work/ci-native-ninja --output-on-failure
  ```
- **Python 契约与色彩分析回归测试**：
  ```bash
  python -m pip install -r desktop_windows/requirements-test.txt
  python -m pip install --no-deps --no-build-isolation -e desktop_windows
  python scripts/verify_all.py
  ```
- **使用 Python CLI 离线分析 LUT**：
  ```bash
  sony-lut-analyze shared/test_vectors/identity_17.cube --input-space sRGB --out .work/my-analysis
  ```

---

## 仓库目录结构

```text
LumenLUT/
├── mobile_android/                 # Android 主工程 (Kotlin + Jetpack Compose + GLES 3.0 + C++20)
│   ├── app/src/main/
│   │   ├── java/studio/sonylut/android/       # 照片/视频 UI、状态机、批量导出、直方图/波形、预设备份与 gpu/*
│   │   ├── cpp/                               # C++20 色彩引擎、LibRaw/libjpeg-turbo 管线、7 组 CTest
│   │   ├── assets/                            # srgb.icc、开源许可文本、bundled-luts/说明（不含第三方 .cube）
│   │   └── res/                               # 系统及动态矢量开屏、图标与主题资源
│   ├── app/src/test/                          # JVM 单元测试与 Paparazzi 截图基线 (145 项)
│   ├── app/src/androidTest/                   # 仪器化设备测试（待真机执行）
│   ├── third_party/                           # LibRaw 0.21.4 与 libjpeg-turbo 3.0.4 完整源码
│   └── README.md                              # Android 端详细技术文档
├── desktop_windows/                # Windows / Python 离线 LUT 分析、契约校验与 CrSDK 相机桥
│   ├── src/sony_lut_studio/                   # color_engine / contracts / calibration / optimizer / camera
│   ├── crsdk_bridge/                          # C++20 + pybind11 Sony Camera Remote SDK 桥接层
│   └── tests/                                 # 150 项 pytest 回归测试
├── shared/                         # 跨平台共享契约与黄金测试向量
│   ├── schemas/                               # recipe / calibration_session / surrogate_model / camera_capability v1
│   ├── camera_profiles/                       # ILCE-7CM2 (A7C II) 参数范围定义
│   └── test_vectors/                          # CIEDE2000 参考数据、identity_17.cube 与样本 JSON
├── scripts/                        # 环境检测、一键构建、APK 核验、颜色/向量/样张校验脚本
├── docs/                           # 架构说明、色彩升级蓝图、构建指南、各阶段技术交接
├── .github/workflows/              # GitHub Actions 3-Job 并行 CI (Python / Native C++ / Android JVM)
├── PROJECT_STATUS.md               # 详细的阶段研发状态记录
├── PHASE_HANDOFF.md                # 各版本交接与核验清单
├── CHANGELOG.md                    # 版本更新日志
├── CONTRIBUTING.md                 # 开发规范与工程底线
└── LICENSE                         # MIT 开源协议（第三方依赖见 THIRD_PARTY_NOTICES.md）
```

---

## 验证状态与实测边界声明

> [!IMPORTANT]
> 本项目严格区分**本机自动化测试 / 桌面宿主评测**与**真实 Android 手机端硬件验收**，不把电脑跑分或测试报告等同于真机表现：

- [Android 0.8.2 本地构建的调色改动与验证数据](docs/android-0.8.2-precision.md)。
- **已完成本机全量验证（Android `0.9.2` / `versionCode 30`）**：
  - **Native C++ CTest**：`7/7` 通过（涵盖色彩边界、缓存失效、阶段 B 宽容度、智能场景蒙版、阶段 C 视口瓦片与烘焙、阶段 D 光学柔光/红晕/颗粒、多品牌 Log 与 Display P3 / Adobe RGB ICC 导出）。
  - **`v1` 黄金向量回归**：4680 组参考向量最大绝对误差 `8.79676755e-10`（远低于 `1e-4` 门槛）。
  - **Android JVM 单元测试 & Paparazzi UI 截图验证**：`145/145` 通过（0 失败 / 0 错误 / 0 跳过，含视频多品牌 Log/校色/裁剪、批量导出、直方图/波形、预设备份与 ZIP 批量导入）。
  - **APK 打包与正式签名校验**：`apksigner` v3 正式 Release 签名校验通过，`arm64-v8a` 与 `x86_64` 双架构齐全；GitHub Actions 3-Job CI 全绿。
- **待真机验收（`UNVERIFIED_ON_HARDWARE`）**：
  - 真实 Android 手机上的硬件验收清单见 [真机验收矩阵 (`docs/HARDWARE_VERIFICATION_MATRIX.md`)](docs/HARDWARE_VERIFICATION_MATRIX.md)。

---

## 文档导航

- [完整文档索引 (`docs/README.md`)](docs/README.md)
- [Android 工作室使用与架构文档 (`mobile_android/README.md`)](mobile_android/README.md)
- [构建、测试与 CI 指南 (`docs/BUILD_AND_TEST.md`)](docs/BUILD_AND_TEST.md)
- [色彩算法与渲染管线升级蓝图 (`docs/color-pipeline-upgrade-plan.md`)](docs/color-pipeline-upgrade-plan.md)
- [数据契约与系统架构 (`docs/architecture.md`)](docs/architecture.md)
- [更新日志 (`CHANGELOG.md`)](CHANGELOG.md) · [贡献指南 (`CONTRIBUTING.md`)](CONTRIBUTING.md)

---

## 许可协议

- 本项目原创源码采用 [MIT License](LICENSE) 开源。
- 随工程分发与编译的第三方本地依赖保留各自原协议（详见 [第三方依赖声明](mobile_android/THIRD_PARTY_NOTICES.md)）：
  - **LibRaw 0.21.4**：CDDL-1.0（源码位于 `mobile_android/third_party/LibRaw`）
  - **libjpeg-turbo 3.0.4**：IJG / BSD-3-Clause / zlib（源码位于 `mobile_android/third_party/libjpeg-turbo`）
  - **AndroidX / Jetpack Compose / Kotlin**：Apache-2.0；**JUnit 4.13.2**：EPL-1.0

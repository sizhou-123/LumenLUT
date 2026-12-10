# Sony LUT Studio 文档中心

本目录汇集 Sony LUT Studio 从 Phase 0 数据契约、桌面离线分析/相机桥接，到 Android `0.8.1` 全链路升级方案与工程交接文档。

## 核心入口文档

| 文档 | 内容摘要 |
| :--- | :--- |
| [项目根目录 README](../README.md) | 项目总览、双版本管线图、界面截图、快速开始与实测状态 |
| [Android 端技术说明](../mobile_android/README.md) | Android `0.8.1` 六大面板功能、Kotlin/GLES/C++20 模块架构与打包说明 |
| [构建与测试指南](BUILD_AND_TEST.md) | Android Gradle、C++20 Native CTest、Python 环境与 GitHub Actions CI 说明 |
| [更新日志](../CHANGELOG.md) | 从 Phase 0 到 Android `0.8.1` 的里程碑变更摘要 |
| [贡献指南](../CONTRIBUTING.md) | 两条不可妥协的工程底线、回归门槛与第三方许可约定 |
| [项目状态 (`PROJECT_STATUS.md`)](../PROJECT_STATUS.md) | 各研发阶段的详细实现记录与实测数据台账 |
| [阶段交接 (`PHASE_HANDOFF.md`)](../PHASE_HANDOFF.md) | 各次交付的产物清单、SHA-256 校验与遗留检查项 |

---

## 设计与架构规范

| 文档 | 内容摘要 |
| :--- | :--- |
| [色彩算法与渲染管线升级方案](color-pipeline-upgrade-plan.md) | 阶段 A～D 完整技术路线：线性空间白平衡、宽容度、导向滤波、智能分区、GPU 实时预览、烘焙加速与胶片氛围 |
| [数据契约与系统架构](architecture.md) | 4 份 Draft 2020-12 JSON Schema 契约、`ilce_7cm2.json` 参数空间、RBF 代理模型及 Android M2/M3 早期主线设计 |
| [图像处理优化计划](../OPTIMIZATION_PLAN.md) | 0.3.11 内存预览、800→1600 两级预览与多线程分块导出的早期规划 |
| [Android M1 色彩与显影核验](android-m1-color-contract.md) | `v1` 基准管线：LibRaw D65 XYZ16 基线、4680 组参考向量与 `DSC01921.ARW` 对照说明 |
| [Phase 3.5 双模式规划](phase3.5-dual-mode-plan.md) | 双模式色彩系统历史升级规划 |

---

## 阶段操作与测试记录

| 文档 | 内容摘要 |
| :--- | :--- |
| [Phase 1 离线分析使用与交接](phase1-offline.md) | `sony-lut-analyze` 命令行用法、ARW/JPEG ROI 对比与测试记录 |
| [Phase 2 相机通信交接](phase2-handoff.md) | Windows CrSDK 桥接构建与 A7C II 只读探测/单项试写交接记录 |
| [Windows CrSDK 相机桥文档](../desktop_windows/crsdk_bridge/README.md) | 无 SDK 离线构建、带 Sony 官方 SDK 构建与安全探测操作顺序 |
| [Phase 2 实机验证与风险记录](feasibility_and_risks.md) | Windows 原生构建、能力矩阵与 USB 实机边界 |
| [Phase 3 闭环校准说明](phase3-calibration.md) | `sony-lut-calibrate` 在模拟相机与 USB 相机下的优化流程 |
| [FTP / FTPES 验证手册](ftp_hardware_verification.md) | A7C II + 手机/Windows FTP 与显式 TLS 传输配置及回环验证记录 |
| [Android 0.3.2 导出质量说明](android-0.3.2-export-quality.md) | JPEG 95/98/100 质量与源文件尾部扫描逻辑说明 |
| [Android M3 安装与真机验收清单](android-m3-install-and-acceptance.md) | 早期安装步骤与 `UNVERIFIED_ON_HARDWARE` 真机待验矩阵 |
| [Phase 0 环境探测报告](env_report.md) | 宿主机的 Python、MSVC、CMake、JDK、Android SDK 与 Gradle 版本基线 |

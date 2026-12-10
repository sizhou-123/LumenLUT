# Sony LUT Studio 可复用代码分析与增量修改计划

2026-11-26 · Phase 3.5 验收完成，等待用户确认 Phase 3A。

## 现状和证据

- 项目版本 0.4.0。Phase 0–2 已验收。Phase 3 的模拟闭环、SQLite 样本复用和代理模型已通过验收。2026-11-25 的真机记录只覆盖单场景下 PP1 饱和度试写、回读、拍摄和恢复。真机完整闭环、自动 FTP 与手机处理仍待验收。Android 目录目前只有入口说明，Windows 端已具备 CLI 和校准引擎。
- Git 的 main 还没有首次提交。快照涵盖 68 个源码和文档文件，以及选定的 Git 元数据、0.4.0 Wheel、Phase 3 结果、SQLite、测试日志和三份历史实拍 ARW/JPEG 证据。归档内 173 个备份文件逐项通过 SHA-256 复核。虚拟环境、构建缓存和未选取的中间产物由原位置保留。[只读快照](../.work/phase35-20261126-103856/phase3-pre-dual-mode.zip) · [归档校验值](../.work/phase35-20261126-103856/SHA256SUMS.txt) · [Git 状态](../.work/phase35-20261126-103856/git-before.txt)
- 本次用项目 Python 3.13.12 和 rawpy 0.25.1（内置 LibRaw 0.21.4）重新运行现有基线。Python 137 项通过，耗时 40.56 秒，退出码 0。唯一警告是 Colour 缺少可选绘图依赖 Matplotlib。原生 SDK 桥接层的 property_numbers 回归 1/1 通过，退出码 0。为保留原构建日志，CTest 从复制的测试配置运行，调用同一已编译测试程序。[Python 日志](../.work/phase35-20261126-103856/python.log) · [CTest 日志](../.work/phase35-20261126-103856/ctest.log) · [命令与退出码](../.work/phase35-20261126-103856/results.json)
- rawpy 能打开三个本地实拍样本。`DSC01921.ARW` 位于 `.work/usb-frame-20261125T145604761565Z/`。`DSC01922.ARW` 和 `DSC01923.ARW` 位于 `.work/phase3-pp1-live-20261125T153438Z/` 下的收件目录。三份 RAW 的解码器可见区域均为 7040 × 4688。成片尺寸应以显影后实际尺寸和对应相机设置验收。精确路径和哈希见上面的结果记录。
- 当前可用的 Windows 测试工具包含项目虚拟环境中的 CMake 和 CTest。已核对历史环境报告中的 Android 34 平台、ADB、JDK 和 Gradle 8.6 路径存在。Android 应用构建、目标 SDK 兼容性和设备运行表现留待各自阶段测试。

## 代码复用

| 现有入口 | 增量用法 |
| --- | --- |
| [cube.py](../desktop_windows/src/sony_lut_studio/color_engine/cube.py) 的 `Cube.read()`、`Cube.apply()` | 直接复用 CUBE 解析和四面体插值。延续已有边界和错误输入测试。 |
| [spaces.py](../desktop_windows/src/sony_lut_studio/color_engine/spaces.py) 的 `linear_xyz16()`、`encode()`、`decode()`、`target_srgb()`、`render_arw()` | 以当前 RAW 线性 XYZ、机内白平衡和色彩转换作为参考。历史 `render_arw()` 输出校准用 PNG 和 Lab memmap。Phase 3A 增加成片 JPEG 路径时共享色彩计算，并保留校准路径的输出契约。 |
| [spaces.py](../desktop_windows/src/sony_lut_studio/color_engine/spaces.py) 的 `loss()`、[comparison.py](../desktop_windows/src/sony_lut_studio/color_engine/comparison.py) 的 `jpeg_primary()` 与 `compare_regions()`、[sampling.py](../desktop_windows/src/sony_lut_studio/calibration/sampling.py) 的 `measure()` | 保留 CIEDE2000、色卡/区域分析及已有的 MPO 主图读取。模式 B 的数值验收可沿用比对思路，在 JPEG 编码前先测色彩结果。 |
| [camera](../desktop_windows/src/sony_lut_studio/camera) 与 [optimizer](../desktop_windows/src/sony_lut_studio/optimizer) 中的 `CrSdkA7C2Camera`、`MockA7C2Camera`、`loop.run()`、`SampleStore`、`model.train()` | 模式 A 保留 SDK、参数回读恢复、模拟测试、Optuna、SQLite 和代理模型。模式 B 通过收件管线独立运行。两者共用色彩计算，沿用已有配方契约。 |
| [共享 Schema](../shared/schemas) 和 [黄金向量](../shared/test_vectors) | 保留现有版本和兼容性测试。只有模式 B 确实需要持久化的字段才定义新的版本化契约。用共享向量约束 Windows 和 Android 输出。 |

## 下一阶段 Phase 3A

1. 用现有真机 ARW 和明确标注输入输出色彩配置的 CUBE 验证 Windows 参考流程。现有 `Rec.709` 映射使用 BT.709 OETF。若 LUT 要求显示参考 Gamma 2.4，应为该解释单独提供选项和测试。新增模式 B 的 LUT 输入/输出必须来自作者资料或显式选择，最终交付可默认 sRGB JPEG。
2. 复用已有去马赛克、白平衡、线性 XYZ、曝光和 LUT 插值。按 LUT 类型明确曝光基准、编码与色域。新增可独立调用的完整分辨率 JPEG 输出，保存正确的色彩标签、方向和必要的拍摄元数据。失败时保留原件和可追溯的错误记录，避免覆盖现有文件。目录监听只处理已收完整的输入并与渲染解耦。
3. 用真实 ARW 检查 JPEG 实际尺寸、方向与相册兼容的色彩标签。用编码前黄金向量验证恒等 LUT、非恒等 LUT、S-Log3/S-Gamut3.Cine 和所选输出曲线。单独验收有损 JPEG。核对处理前后 RAW 哈希，跑现有 137 项基线和相关新增测试。测试与交接完成后暂停。

## 后续阶段的进入条件

- Phase 3B 先用可信局域网内的现成 FTP 服务，验证 A7C II 自动发送 RAW 到红米 K90 至尊版。检查 RAW+JPEG 的传输选择、完整 ARW、收件数量、连拍、断网重连和可取得的源/目的哈希。Windows 可以先定位问题，手机收件成功需要红米真机确认。外设缺失则记录待验项并暂停。
- Phase 4 用参考引擎接入 Windows 双模式界面。Phase 5A 以共享向量验证 Android RAW 和 LUT 引擎，记录峰值内存、温控和阶段耗时。优先复用跨端契约。需要移植时，以最小范围移植并保留数值回归。
- Phase 5B 引入本地 FTP 收件服务、可恢复队列、前台服务和 MediaStore。真机验证息屏、网络切换和连续收件。Phase 5C 再整合双模式入口。Phase 6 做完整真机链路和跨端验收。Phase 7 按实测瓶颈评估 NEON、GPU 和高级控制。
- 每次执行一个阶段。各阶段结束时运行测试、写入状态和交接记录，并在用户确认后继续。

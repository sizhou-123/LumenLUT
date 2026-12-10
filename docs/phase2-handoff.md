# Phase 2 交接

2026-11-25。Phase 2 的离线部分、官方 SDK 构建、真机 USB 连接与单项试写恢复已通过。RAW+JPEG 同帧回传和 PP1 单项试写恢复均已通过。Phase 2 已验收，等待用户确认进入 Phase 3。Phase 1 的用法与记录已移至 [离线分析说明](docs/phase1-offline.md)。

## 当前真机结果

CrSDK 2.02.00 在 dist/bridge-sdk 已编译链接，并通过 CTest。用项目内 .work/crsdk-probe-host 启动原生 Python 3.13 主程序，令官方 CrAdapter 与进程位于同一目录。PYTHONHOME 指向 E:\Python，PYTHONPATH 指向 desktop_windows/src 与 .venv/Lib/site-packages。连接后轮询等待属性就绪。未获取首批属性前的观察值不能用于判定实际参数。

ILCE-7CM2，固件 2.01。Creative Look 对比度 0 → +1 → 0，写入和还原均通过回读，快照标记 RESTORED。详见 .work/probe-contrast-trial.json。机身记录 RAW+JPEG，遥控保存 JPEG Only。下次先读取传输配置，只有项目检测到主机可接收 RAW 和 JPEG 时才试拍一次。下方保留首次离线验收信息。

## 已落盘

- desktop_windows/src/sony_lut_studio/camera 包含 AbstractCamera 安全事务、MockA7C2Camera、CrSdkA7C2Camera 和共享属性名目录。沿用既有 Contracts 类及能力矩阵 Schema。
- desktop_windows/crsdk_bridge 包含 C++20/pybind11 源码、数值与范围解码测试、SDK 属性与回调生成器、CMake 工程和 build.cmd。
- desktop_windows/scripts/probe_a7cm2_crsdk.py 默认只读，可明确指定逐项试写、恢复或拍摄。探测矩阵与原始观察保存在指定目录。
- desktop_windows/tests/test_phase2.py 覆盖安全守卫、模拟响应、探针和失败路径。scripts/check_env.py 已修复 Visual Studio 安装目录漏检，docs/env_report.md 已更新。

## 验收证据

进入阶段前 99 项 Python 测试通过。最终执行 `.venv\Scripts\python.exe scripts/verify_all.py`，125 通过、0 失败、0 跳过，耗时 9.17 秒。唯一警告为 Phase 1 色彩库提示可选绘图库缺失。

执行 `desktop_windows\crsdk_bridge\build.cmd`，使用 MSVC 14.43.34808、Windows SDK 10.0.26100.0、CMake 3.31.6、Ninja 1.11.1.4、pybind11 2.13.6，Release x64 构建成功，CTest 1/1 通过。首次构建遇到编译器环境和带空格路径解析错误，已在脚本中修复并重建。Python 3.13 加载 dist/bridge-offline/sony_crsdk_bridge.cp313-win_amd64.pyd 成功。

执行 `python -m pip wheel --no-index --no-deps --no-build-isolation ./desktop_windows -w dist` 后，隔离安装 0.3.0 Wheel，验证模拟试写与恢复，输出 dist/phase2-evidence/SIMULATED-capability.json 和合成拍摄样例。pip check 通过。真机探针指向无 SDK 的模块时按预期退出 1，未创建真机能力文件。

## 恢复点与约束

从原始总规范、PROJECT_STATUS.md、本交接和 [风险记录](docs/feasibility_and_risks.md) 继续。本次没有官方 SDK 或已连接的 Sony USB 相机。带 SDK 的源码尚未用官方头文件编译或链接，无法保证具体 SDK 版本的 ABI 和回调完全兼容。准备官方 SDK、USB 数据线和 A7C II 后，按 [构建与操作顺序](desktop_windows/crsdk_bridge/README.md) 先构建 SDK 分支、运行只读探测，再按需试写与拍摄。

写入前备份，逐项回读，回读不符立即中止。恢复必须匹配设备、活动槽位和曝光上下文。未确认或只读属性提供手动方案。自动写入权限仅在当前会话获得，不从外部能力 JSON 导入。保持 PP 与 Creative Look 互斥。模拟证据不作为硬件证据。阶段边界保持在 Windows 通信与探测；后续闭环优化待用户另行确认。



### 同帧回传复测 · 2026-11-25

遥控传输配置已读回为 RAW+JPEG。首次测试目录未收到文件，快门是否实际释放未得到确认。对齐 Sony RemoteCli 的文件命名设置后重新构建，原生 CTest 1/1、Python 回归 125/125 通过。复测预检从真机读到 Movie A 与 PPLUT4，单张静态拍摄条件未满足，因此没有再发快门。待机身切回静态照片 A 档、单张拍摄后复测。未调用固件接口。

### 静态单张复测

相机切回 A 档、单张拍摄。静态 RAW+JPEG、sRGB、HLG 关闭及电脑回传 RAW+JPEG 均通过。仅发出一次快门指令。接收目录 .work/usb-frame-20261125T144927757589Z 未收到文件，SDK 未产生下载回调，尚不能判断快门实际释放。随后仅做状态读取，存储卡剩余拍摄张数为 2495，读回 AF-C，焦点指示为未锁定。此读数不能确认试拍时对焦是否成功。记录在 .work/phase2-single-capture.log 和 .work/capture-readonly-diagnostics.json。下一步先确认机身能手动拍一张，再用 MF 或明亮高对比目标排除对焦因素。未触发额外快门，未写机身设置或固件。


### 同帧回传通过

2026-11-25 22:56，静态 A 档、单张、RAW+JPEG 回传条件通过。参考 Sony RemoteCli 的自动对焦快门流程，在 AF-C 下增加 S1 半按，并在拍摄后释放。一次遥控快门收到 DSC01921.ARW 和 DSC01921.JPG。JPG 含两帧，Pillow 标为 MPO。第一次文件验证因限定 JPEG 格式停止，随后直接对原文件解码验证，未再拍摄。主图 7008 × 3944，EXIF 标记 sRGB。ARW 可见传感器尺寸 7040 × 4688。哈希与文件大小见 .work/usb-frame-20261125T145604761565Z/capture-verification.json。原生 CTest 1/1、Python 回归 125/125。全程未刷机。


### PP 真机补测通过

A7C II 固件 2.01，静态照片下活动槽位 PP1。备份后将饱和度从 0 改为 +1 并回读，随后恢复为 0，快照标记 RESTORED。验证记录见 .work/probe-pp-trial-20261125T150138360002Z.proof.json。只修改这一项可恢复的拍摄参数，未触发快门，未调用固件接口。Phase 2 已具备两种模式各一项试写恢复和一次 RAW+JPEG 同帧回传的真机证据。进入 Phase 3 前须等用户明确确认，配方的实拍色差及其优化尚未验证。

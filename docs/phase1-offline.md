# Sony LUT Studio · Phase 1 交接

此页保留 Phase 1 离线分析的使用说明与当时验收记录。当前进度见项目根目录 PROJECT_STATUS.md。原始总规范位于仓库父目录。先读取 PROJECT_STATUS.md，再从项目根目录运行以下命令。

```powershell
.\.venv\Scripts\python.exe scripts/verify_all.py
.\.venv\Scripts\sony-lut-analyze.exe shared/test_vectors/identity_17.cube --input-space sRGB --out .work/my-analysis
```

输出目录应使用新名字。日常分析使用者须从 LUT 作者说明确认输入空间。支持 sRGB、Rec.709、S-Log3/S-Gamut3.Cine、ARRI LogC3/AWG3 和 ARRI LogC4/AWG4。输出可选 sRGB、Rec.709，默认 sRGB。全范围 Rec.709 按 BT.709 OETF 及其逆函数解释。LogC3 使用 Colour 的 EI800 默认曲线。带显示伽马 2.4、视频限幅或其他编码的 LUT 需先确认约定。

## 代码和数据

`desktop_windows/src/sony_lut_studio/color_engine/` 内的 cube.py 负责单表 1D/3D 解析和插值。超出输入域时夹到边界。spaces.py 处理编码、XYZ/Lab、CIEDE2000、加权损失和 RAW 渲染。analysis.py 在 13³ 组 sRGB 探针上分别拟合 PP 和 Creative Look 的档位，cli.py 通过 Phase 0 契约校验后一次发布结果。comparison.py 支持手工对应 ROI。默认候选参数在 default_settings.json，测试在 desktop_windows/tests/test_phase1.py。项目、命令入口和依赖见 pyproject.toml 与 requirements-test.txt。

`report.json` 内的影调曲线、白平衡偏移、整体色相、色相扭曲、分离色调均来自本次 LUT 采样。两个模式各有六轴分区误差、影调误差、拟合后色相及分离色调残差和等级。PP 使用 Still 初值，Creative Look 使用 ST 初值。每档响应是工程估计，通过有界最小二乘再向整数档位取整。分级量为理论模型的 max(平均 ΔE00, P95/2)，阈值为 2、5、10。采样网格可能漏掉窄区间变化，等级和两个候选的排序需要真机复核。

## RAW 与 JPEG

加 `--arw <文件>` 生成 target_srgb.png 和 float32 的 target_lab.npy。解码使用 LibRaw 机型矩阵、AHD、原片白平衡和线性 16 位 XYZ。使用 `--gray-roi X Y WIDTH HEIGHT` 可把灰卡 Y 中位数锚定到 0.18，`--ev` 可调曝光。高光或广色域值在 16 位解码及最终 sRGB 输出处可能被裁切。

如有同帧机内 sRGB JPEG，可加 `--jpeg <同名JPG> --rois <JSON文件>`。工具检查原始文件主名、EXIF sRGB 标记，再按用户提供的对应矩形采样。ROI 文件示例为 `[{"class":"NEUTRAL","target":[20,20,8,8],"jpeg":[22,21,8,8]}]`。坐标为各自正向图像中的左、上、宽、高，可标 SKIN、NEUTRAL 或 OTHER。由用户确认同帧及区域内容。报告列出各 ROI 的 ΔE00、中性区亮度差和加权损失。缺少肤色或灰区时相应加权项为零。

## 环境与实测记录

- Windows x64，Python 3.13.12，NumPy 2.2.6、SciPy 1.15.3、colour-science 0.4.6、rawpy 0.25.1、Pillow 11.3.0。依赖一致性检查通过。
- Phase 0 基线 75 项通过。最终全套 99 项通过，0 失败、0 跳过，4.81 秒。唯一警告来自 Colour 可选的 Matplotlib 绘图接口。CIEDE2000 黄金向量最大绝对误差 0.000041181。
- 33³ 合成 LUT 从解析到两份合规配方实测 0.130 秒，独立 CLI 进程计时一次为 2.926 秒。冷启动随机器负载变化。测试覆盖 17/33/65、1D 非默认域和非线性单元的六种四面体分区。
- `dist/sony_lut_studio-0.2.0-py3-none-any.whl` 已隔离安装并运行，生成 `dist/phase1-demo-33/`。首次隔离验证命令遗漏 python.exe 的扩展名，已修正并重新运行。Wheel 使用仓库的 shared 目录，离开项目根目录时传 `--shared`。
- 公开 ILCE-7CM2 样片 DSC02436.ARW（raw.pixls.us 6869，CC0）SHA-256 为 `002c86d38a16b08a2438780728b4fda8efcc745fa6c26231dad6af67b383b11e`。最终 CLI 生成 `dist/public-arw-6869/`，输出 4736 × 3132，已验证 PNG 完整性、Lab 形状与全部数值有限。测试 LUT 为合成恒等表，输入声明为 S-Log3，用于检查真实文件解码链路。最初尝试较大的 6865 样片下载超时，改用 6869 并核对发布方哈希。[样片来源](https://raw.pixls.us/download/data/Sony/ILCE-7CM2/DSC02436.ARW)
- 同帧 JPEG 对比仅用合成图测试。本阶段真机连接、参数写入、配方实拍和断线重启直出均为 UNVERIFIED_ON_HARDWARE。

## 下一阶段

用户确认后才进入 Phase 2。复跑全套测试，准备 C++20/CMake、外部 Sony CrSDK，按规范先建安全守卫，再做设备探测和可回读属性测试。保留 PP / Creative Look 互斥、能力白名单、先备份再写入、回读不符立即停止、不可写参数手动引导等约束。禁止修改固件、绕过安全机制及向 SD 卡安装程序。


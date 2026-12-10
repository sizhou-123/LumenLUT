# Windows 闭环校准

在项目根目录打开 PowerShell。下面的命令生成两份低饱和 LUT，在模拟相机上分别搜索 PP 和 Creative Look，再用另一幅合成场景验证。输出目录必须是新目录。运行后可打开 summary.json 查总帧数，comparison.json 查肤色、灰阶、平均和 P95 色差、亮度 RMSE。

~~~powershell
.venv/Scripts/python desktop_windows/scripts/phase3_benchmark.py .work/my-phase3-run
~~~

## 使用自己的 LUT

~~~powershell
.venv/Scripts/sony-lut-calibrate fit --device mock --config docs/phase3-mock-pp.json --lut shared/test_vectors/identity_17.cube --db .work/my-samples.sqlite --shared shared --out .work/my-first-run
~~~

再次运行时换一个输出目录和 LUT，保留数据库。程序会按相机、来源、固件、当前参数组、锁定曝光、场景及取样区域选择可复用样本。同一自然场景应保持机位、物体和光照固定，构图变化后请换 scene_label。标准色卡用 COLORCHECKER_24，自然场景用 SCENE_APPROXIMATE。input_space 和 output_space 默认 sRGB，使用 Log LUT 时应填写 LUT 实际输入和输出空间。

配置的 domains 指定本轮优化的控制项和候选值。每个参数都应包含起始读数。PP 和 Creative Look 分别运行。色卡自动识别失败时，在 geometry 的 raw、jpeg 中分别按标准色卡的左上、右上、右下、左下顺序填写四个外边界像素坐标，方向以左上为深肤色块为准。自然场景使用相同顺序圈选两幅图中相互对应的四个位置。validation_geometry 对应第二个独立构图。SDK 模式的坐标使用解码并按 EXIF 转正后的全分辨率图像。

## 真机操作入口

沿用 Phase 2 已验证的 SDK 运行目录，启动项目的原生 Python 主机，并设置交接记录中的 PYTHONHOME 和 PYTHONPATH。以模块方式运行 sony_lut_studio.optimizer.cli fit。使用 --device usb，提供 --sdk（含 Cr_Core.dll 的目录）和 --bridge（dist/bridge-sdk）。其余路径参数与模拟命令相同。

- 在机身选好 PP 槽位或 Creative Look。固定三脚架、光源、M 档、MF、快门、光圈、非自动 ISO、色温白平衡，启用单张静态 RAW+JPEG、sRGB、主机接收两种文件。记录实际色温、场景、独立验证场景和 LUT 色彩空间。
- 在配置的 confirmed_settings 填写完整、经操作者核实的共享配方 settings 对象，fixed_setup_confirmed 填 true。menu_values 按参数给出每个候选 SDK 数值与实际机身菜单数值的对应表，比如已核实零与加一时填 {"pp.Saturation":{"0":0,"1":1}}。模拟例子的档位表不能视作真机能力。自然场景模式必须为训练及验证构图分别配置 RAW/JPEG 对应区域。
- 如果跨 Gamma 比较，在各 Gamma 下分别探测 ISO 候选集，将这些列表放入 gamma_iso_ranges。先在机身选择各列表共有的 ISO，再分别运行固定 Gamma 的校准。若交集为空，应分组校准；本实现不会自动切换 Gamma 或整套预设。
- --verify-control 接受单个参数名，可重复指定。每个参数先在当前会话试写一步、读回并还原，通过后才会自动调整。其余可读参数使用人工调整卡，输入 OK 后重新读回来确认，再拍一张。程序会提示恢复手调项，并恢复自动写入项。不可读的起始值无法用于逐张回读和恢复。
- 搜索结束后按终端提示切换到预先准备的独立场景或角度，再确认拍摄一张。中断时保留 SQLite 样本、每轮目录及快照。出现恢复提示时，按 Phase 2 探针的 --restore 恢复对应快照。随后可用同一数据库、新的运行目录重新拟合。成功后按 recipe.v1.json 在机身保存设置。

## 数据与结果

每张收到的文件对在 SQLite receipts 表留痕，通过色彩采样和契约校验的帧另存于 captures。合成 RAW 保留真实扩展名 .npy。训练响应来自 JPEG 的 Lab 采样。ColorChecker 使用 24 个色块，自然场景使用固定的 32 个颜色簇并剔除极亮极暗像素。某个簇完全被裁掉的轮次计入快门预算，在 rejected-frames.json 记录原因。自然场景中的肤色指标来自颜色范围近似筛选。

每次运行输出搜索过程、验证帧、配方和 surrogate_model.v1.json。模型记录适用模式、数据来源、标准化特征、核中心、系数及残差方差。预测会输出估计色差、不确定度和超出训练取值范围的标记。模拟产生的模型、场景置信度和验证数值仅用于软件验收。比较多份 LUT 时，给 compare --out 指定新文件，再列出各 LUT 成对的 PP 和 Creative Look 的 report.json。

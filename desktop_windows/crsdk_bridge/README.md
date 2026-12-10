# Windows x64 相机桥与探针

在仓库根目录打开 PowerShell。使用 E 盘虚拟环境和 Visual Studio 2022 的 x64 C++ 工具、Windows SDK。脚本默认找 Community 版；其他安装位置可用环境变量 VSINSTALLDIR 指定。

## 无 Sony SDK 的本地构建

```powershell
$env:TEMP = (Resolve-Path .work/tmp).Path
$env:TMP = $env:TEMP
.\.venv\Scripts\python.exe -m pip install --no-cache-dir 'pybind11==2.13.6' 'cmake==3.31.6' 'ninja==1.11.1.4'
.\desktop_windows\crsdk_bridge\build.cmd
```

构建脚本运行 CTest，产物在 dist/bridge-offline。这个二进制能被 Python 加载。在这套构建上使用真机探针会返回错误。MockA7C2Camera 用于离线单元测试，生成带 SIMULATED 标志的 JPEG 和线性数组。相机通信和文件传输的真实表现留到实机验证。

## 带官方运行库的构建

从 [Sony Camera Remote SDK 官网](https://support.d-imaging.sony.co.jp/app/sdk/en/) 取得 Windows x64 SDK，保留官方目录中的 USB 适配器、配置和依赖 DLL。以下三个路径均为示例，替换为实际解压位置。CRSDK_INCLUDE 指向直接含 CameraRemote_SDK.h、IDeviceCallback.h、CrDeviceProperty.h 的目录。CRSDK_IMPLIB 指向同一版本的 x64 导入库。

```powershell
$env:CRSDK_INCLUDE = 'E:\SonySDK\app\CRSDK'
$env:CRSDK_IMPLIB = 'E:\SonySDK\lib\Cr_Core.lib'
$runtime = 'E:\SonySDK\runtime'
.\desktop_windows\crsdk_bridge\build.cmd
```

SDK 分支按本地头文件生成属性符号表和回调适配代码，链接用户自己的 Cr_Core.lib，再从指定目录延迟加载 Cr_Core.dll。不要混用不同版本的头文件、导入库与运行库。带 SDK 的产物在 dist/bridge-sdk。本次缺少官方 SDK，这条分支的编译、链接和 USB 行为仍待验证。

## 接相机后的顺序

1. 将 A7C II 切到静态照片和 USB PC Remote。使用与该 SDK 版本配套的官方驱动，关闭其他占用相机的程序，先只连接一台 ILCE-7CM2。
2. 先运行只读探测。选择独立的输出文件名以保留不同固件、模式和槽位的证据。

```powershell
$python = '.\.venv\Scripts\python.exe'
$probe = 'desktop_windows/scripts/probe_a7cm2_crsdk.py'
& $python $probe --sdk-dir $runtime --output .work/probe-pp.json
```

矩阵遵循 shared/schemas/camera_capability.v1.json，旁边的 .observations.json 记录活跃槽位、当前值和 SDK 声明的允许值。未枚举到的项保留 UNVERIFIED。驱动宣称可写的项为 REPORTED_WRITABLE。切换到另一个槽位或 Creative Look 后单独探测。设备不提供固件字符串时记录 UNKNOWN。

3. 要实测写入，先在机身锁定 RAW+JPEG、sRGB、HLG 静态影像关闭和静态 M/P/A/S。查看当前档位和 SDK 返回的允许值，再选一个与当前值不同的有效值。以下命令中的变量由上一条真实观察记录确定。

```powershell
& $python $probe --sdk-dir $runtime --trial $property $value --output .work/probe-tested.json
```

每个 --trial 只改一个属性，可重复传入。写前快照自动保存到 .work/camera-backups。写入后轮询回读，再恢复原值并核对原快照，完成后才标记 VERIFIED_WRITABLE。只读、未确认或需要切换基准预设的参数提供手动设置项。试写与应用使用 SDK 属性原始单位；编码枚举和菜单显示数值可能不同。试写失败时停止，错误包含恢复文件路径。退出码 0 表示操作成功，1 表示失败，2 表示至少一次试写未执行。

4. 如需恢复未完成的操作，保持同一相机、模式、槽位和曝光上下文，运行下列命令。若机身侧已改动其他参数，恢复核验会报告第一个差异并保留快照。

```powershell
& $python $probe --sdk-dir $runtime --restore $backupPath --output .work/probe-restored.json
```

5. 需要实拍时，在机身将 PC 保存目标设为电脑或电脑加存储卡，保存图像设为 RAW 与 JPEG，指定一个新的接收目录。

```powershell
& $python $probe --sdk-dir $runtime --capture .work/usb-frame-001 --output .work/probe-capture.json
```

快门命令仅发送一次。桥接层等待下载完成回调，检查对应文件主名、格式和文件大小。超时或断连时保留接收目录供核查，避免自动重复按快门。


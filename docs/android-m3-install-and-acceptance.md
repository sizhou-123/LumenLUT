# Android M3 安装与使用

当前版本：0.3.0-m3，versionCode 5。当前主线是 Creators’ App 导入后，本 App 手动处理单张照片。M3 只交付本机验证结果；下文手机检查属于 M4，统一为 **UNVERIFIED_ON_HARDWARE**。

## 安装

1. 将 `dist/android-m3/SonyLUTStudio-M3-debug.apk` 传到红米 K90 至尊版，用系统文件管理器打开。
2. 系统询问时，允许当前文件管理器安装此 APK。安装后可关闭这项权限。本 App 不要求 Root。
3. 此包与此前 M2、Gemini UI 包使用相同调试签名，可覆盖升级。若提示签名冲突，先核对是否安装了其他来源版本，不要直接卸载而丢失私有 LUT。
4. 此包同时包含 ARM64 和 x86_64；红米手机使用 ARM64。它是调试版，未签发正式商店发行证书。

## 从导入到保存

1. 先用 Sony Creators’ App 将 ARW 或 JPEG 导入手机可访问的相册或本地文件。若系统选择器看不到文件，请通过 Creators’ App 的保存/分享功能将其放到可访问位置。本 App 不会读取其他 App 的私有目录。
2. 点击“选择照片”，在系统文件选择器中手动选择 ARW/JPEG；再点“导入 CUBE”选择 `.cube`。
3. 按 LUT 作者说明分别选择输入和输出空间。App 不会根据文件名猜测。支持 sRGB、S-Log3 / S-Gamut3.Cine 输入，以及 sRGB、Rec.709 / Gamma 2.4 输出。普通 JPEG 只能用 sRGB 输入；不支持的组合会提示并禁止保存。
4. 条件齐全后自动生成预览。调整强度、曝光、RAW 白平衡后，松手或停顿约 0.4 秒自动更新，也可点击“更新预览”。这是后台计算预览，未承诺手机实时帧率；处理期间显示进度条，可以取消。
5. 长按预览看原图，松手返回；也可点击“查看原图”固定对比，再点“返回调色”。RAW 的原图是相机白平衡、零曝光补偿、零 LUT 强度的正常基础显影，非相机内嵌 JPEG，也不是灰平的 Log 数据。JPEG 对比图是原 JPEG 的缩小预览。长边最多 1600 像素。
6. 点击“保存全尺寸”。依次显示处理照片、写入系统相册状态和不定进度条，不显示未经测量的百分比。完成后提示 `Pictures/SonyLUTStudio`。保存使用点击时的当前参数，与预览共用同一 Native 渲染函数。
7. 失败时阅读原因，清理空间或重新选择文件；可点“重试…”重做失败操作。更改参数会清除旧重试操作，避免错误地重试旧设置。切换照片不会修改原片。

## 已知范围

- 单张处理；无批处理、相机直连、FTP、自动监听或后台常驻服务。
- JPEG 按 sRGB 处理；不提供任意 ICC 色域转换。
- RAW 使用既有 LibRaw XYZ16 显影基线，已裁切高光不能靠后续曝光恢复。手动白平衡为近似模型，色调标尺由本 App 定义。
- 屏幕旋转、系统重建 Activity 或退出后，需要重新选择照片与 LUT。源文件不受影响；已导出的照片留在相册。LUT 私有文件保留，但当前不提供 LUT 库管理界面。
- 原图对比会增加一次基础预览处理。手机处理耗时、峰值内存、色彩观感和实际系统权限行为尚无本轮真机结论。

## M4 真机待验清单（本轮不执行）

| 检查 | 操作与通过条件 | 当前状态 |
| --- | --- | --- |
| 设备信息 | 记录机型、Android/澎湃 OS 版本、SoC、内存 | UNVERIFIED_ON_HARDWARE |
| 文件访问 | 从 Creators’ App 导入真实 ARW/JPEG，经 SAF 选中并成功预览；取消选择不破坏现有状态 | UNVERIFIED_ON_HARDWARE |
| 色彩空间 | JPEG 配 Log 输入时无法保存；RAW 可以选择 Log 输入；未知空间不自动猜测 | UNVERIFIED_ON_HARDWARE |
| 参数与对比 | 调强度、EV、RAW 白平衡；停顿后更新；长按与按钮对比正常，切换照片不出现旧图 | UNVERIFIED_ON_HARDWARE |
| 相册保存 | 真实 33MP ARW 导出完整尺寸 JPEG，系统相册即时可见；方向、时间、型号、sRGB ICC 正确；连续保存不覆盖 | UNVERIFIED_ON_HARDWARE |
| 失败与取消 | 导入/预览/保存取消后可继续操作；低存储等失败后可重试；相册无残缺 pending 文件 | UNVERIFIED_ON_HARDWARE |
| 生命周期 | 旋转/系统重建后按现有说明重新选文件；后台返回可继续；用户原片哈希不变 | UNVERIFIED_ON_HARDWARE |
| 性能与观感 | 实测单张 33MP 的预览/导出时间、峰值内存和稳定性，对照真实照片检查颜色 | UNVERIFIED_ON_HARDWARE |

设备测试脚本已准备：`scripts/test_android_m3_device.ps1 -DeviceSerial <设备序列号>`。它会覆盖安装主包和测试包并运行测试，故本轮不执行。共 6 项设备测试，覆盖 Native 加载、MediaStore/content URI、防重名、对比按住/松开、JPEG/Log 拦截、重试及取消交互；系统文件选择器和上述真实照片体验仍需手工检查。

## 本机复现

在仓库根目录运行：

```powershell
.venv\Scripts\python.exe scripts\verify_all.py
powershell -File scripts\build_android_m3.ps1
.venv\Scripts\python.exe scripts\inspect_android_m3_apk.py
```

构建脚本将 JDK、SDK、NDK、CMake、用户目录和缓存固定在 D/E 盘。默认生成本机布局截图；使用 `-VerifyScreenshots` 可对照已保存截图。设备测试 APK 构建成功只证明可以编译，不代表手机执行通过。

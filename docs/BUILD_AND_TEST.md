# 构建、测试与 CI 指南

本指南说明如何在本地与 GitHub Actions 中分别构建并验证 **Android 应用**、**C++20 原生色彩引擎** 和 **Python 契约与分析工具**。

---

## 一、环境要求

| 组件 | 推荐版本 / 说明 |
| :--- | :--- |
| **JDK** | Temurin / OpenJDK 17 |
| **Gradle** | 8.6（`mobile_android/gradle/libs.versions.toml` 固定 AGP `8.4.2`、Kotlin `1.9.24`） |
| **Android SDK** | `compileSdk 34`、`targetSdk 34`、`minSdk 29`、Build Tools `34.0.0` |
| **Android NDK / CMake** | NDK `28.2.13676358`（或兼容的 NDK r28）、CMake `3.22.1+`、Ninja |
| **本机 C++ 编译器（运行 CTest）** | Windows：Visual Studio 2022 (MSVC x64) + Ninja；Linux/macOS：GCC 11+ 或 Clang 14+ + Ninja |
| **Python** | 3.11 或以上（本机验证使用 Python 3.13） |

> 提示：项目随带完整的 `LibRaw 0.21.4` 与 `libjpeg-turbo 3.0.4` 源码于 `mobile_android/third_party/`，构建无需额外安装系统级图片库。

---

## 二、Android 应用构建与测试

在 `mobile_android/` 目录中执行 Gradle 命令：

### 1. 公开开源版构建（推荐，排除第三方内置 `.cube`）

```bash
cd mobile_android
gradle :app:testDebugUnitTest :app:verifyPaparazziDebug :app:assembleDebug -PexcludeBundledLuts=true --build-cache --parallel
```

- 仅调试单架构真机（加快编译速度）可追加 `-PabiFilter=arm64-v8a`。
- 产出 APK 位于：`mobile_android/app/build/outputs/apk/debug/app-debug.apk`。

### 2. Paparazzi UI 截图测试

- 验证所有 Compose 界面与关键帧是否与基线一致：
  ```bash
  gradle :app:verifyPaparazziDebug
  ```
- 当你有意识地修改了 UI 并确认视觉正确时，重新录制快照基线：
  ```bash
  gradle :app:recordPaparazziDebug
  ```

### 3. 本地快捷构建脚本（Windows 专用工具链布局）

仓库在 `scripts/` 下提供了针对本地 D/E 盘工具链路径优化的脚本（如需在其他电脑运行，请根据自身 JDK/SDK/Gradle 路径调整环境变量或直接使用标准 `gradle` 命令）：

- `scripts/build_android_fast.ps1 -Mode quick`：仅编 `arm64-v8a` + 跑单元测试 + 生成调试 APK
- `scripts/build_android_fast.ps1 -Mode full`：双架构（`arm64-v8a`, `x86_64`）+ Paparazzi 截图验证 + 主包 & 测试包

---

## 三、C++20 原生色彩引擎独立编译与 CTest

无需 Android NDK 即可在桌面端直接编译全部 C++ 算法并运行 6 组 CTest 单元测试（`core_tests`、`cache_tests`、`phase_b_tests`、`mask_tests`、`phase_c_tests`、`phase_d_tests`）：

### Linux / macOS / 通用环境

```bash
cmake -S mobile_android/app/src/main/cpp -B .work/ci-native-ninja -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build .work/ci-native-ninja --parallel
ctest --test-dir .work/ci-native-ninja --output-on-failure
```

### Windows（MSVC x64）

可使用仓库提供的加速脚本（自动定位 VS 2022 `vcvars64.bat` 与 Ninja）：

```powershell
powershell -File scripts/build_native_fast.ps1
```

---

## 四、Python 契约与离线分析环境

在仓库根目录打开终端：

```powershell
python -m venv .venv
# Windows PowerShell 激活后，或直接调用 .venv/Scripts/python.exe
.\.venv\Scripts\python.exe -m pip install -r desktop_windows/requirements-test.txt
.\.venv\Scripts\python.exe -m pip install --no-deps --no-build-isolation -e desktop_windows
```

运行环境检查与全套测试（`150 passed`）：

```powershell
.\.venv\Scripts\python.exe scripts/check_env.py
.\.venv\Scripts\python.exe scripts/verify_all.py
```

常用 CLI 入口：

- 校验契约文件：`sony-lut-validate recipe shared/test_vectors/recipe.pp.sample.json`
- 离线分析 LUT：`sony-lut-analyze shared/test_vectors/identity_17.cube --input-space sRGB --out .work/my-analysis`
- 模拟闭环校准：`sony-lut-calibrate fit --device mock --config docs/phase3-mock-pp.json --lut shared/test_vectors/identity_17.cube --db .work/my-samples.sqlite --shared shared --out .work/my-calib`

---

## 五、GitHub Actions 持续集成（CI）

工作流定义位于 [`.github/workflows/phase-checks.yml`](../.github/workflows/phase-checks.yml)，每次 `push` / `pull_request` 自动并行执行 3 个 Job：

1. **`python-contracts`**：安装 Python 3.13 依赖并运行 `scripts/check_env.py` 与 `scripts/verify_all.py`。
2. **`native-cpp-tests`**：在 Ubuntu 上使用 Ninja + `ccache` 编译 `mobile_android/app/src/main/cpp` 并运行全部 CTest。
3. **`android-jvm-tests`**：配置 Temurin JDK 17 与 Gradle 8.6，执行 `:app:testDebugUnitTest`。

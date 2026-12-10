# 贡献指南（Contributing）

欢迎为 **Sony LUT Studio** 提交问题报告、色彩算法改进或工程优化。提交前请务必遵守以下两项核心工程底线。

---

## 两条不可妥协的工程底线

1. **向后兼容、零回归（`v1 经典` 保护）**
   - 任何新算法或渲染特性必须隔离在 `v2 进阶`（或新的显式开关）中，不得静默修改 `v1` 模式输出与历史会话默认外观。
   - 修改色彩或显影核心后，必须确保 `v1` 4680 组参考向量误差维持在 `< 1e-4` 以内，且原有 C++ / Python / JVM 测试全部通过。
2. **CPU 基准优先、预览与导出严格一致**
   - 任何新视觉效果（如局部调色、胶片氛围）必须先在 `mobile_android/app/src/main/cpp/` 实现高精度 CPU 参考路径与 CTest 验证，再编写与之数学等价的 OpenGL ES 3.0 Shader（`gpu/GpuShaders.kt`）。
   - 不得虚构或用桌面宿主测试耗时充当 Android 真机实测性能；尚未在真机实测的硬件行为需诚实标注 `UNVERIFIED_ON_HARDWARE`。

---

## 提交 Pull Request 前的本地自检

1. **C++20 原生引擎测试**：
   ```bash
   cmake -S mobile_android/app/src/main/cpp -B .work/ci-native-ninja -G Ninja -DCMAKE_BUILD_TYPE=Release
   cmake --build .work/ci-native-ninja --parallel
   ctest --test-dir .work/ci-native-ninja --output-on-failure
   ```
2. **Android JVM 与 Paparazzi 截图校验**：
   ```bash
   cd mobile_android
   gradle :app:testDebugUnitTest :app:verifyPaparazziDebug -PexcludeBundledLuts=true
   ```
   > 如界面改动属于预期视觉更新，请先审阅输出差异再运行 `:app:recordPaparazziDebug` 更新基线。
3. **Python 契约与回归测试**：
   ```bash
   python scripts/verify_all.py
   ```

---

## 资源与许可规范

- **禁止向仓库提交受版权保护的第三方 `.cube` 文件、相机实拍私有 RAW 样片（`*.arw` / `*.ARW`）或二进制安装包（`*.apk`）。**
- 禁止引入未经授权的 GPL 依赖或修改 `mobile_android/third_party/` 下的第三方许可证文本。

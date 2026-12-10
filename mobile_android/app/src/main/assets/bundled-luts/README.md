# 内置 LUT 资源目录（`bundled-luts`）

为避免第三方 `.cube` 查找表文件的版权争议，**公开 GitHub 仓库与公开发行 APK 不包含第三方内置 `.cube` 文件及 `index.tsv` 清单**。

未内置 `.cube` 文件时，App 仍可正常启动与运行：用户可在界面中点击 **「导入新 LUT」**，通过系统文件选择器（SAF）导入自己的 `.cube` 文件（3D LUT / 1D+3D LUT）。

## 本地打包自带 LUT（可选）

如果你在本地构建时希望预装自己的 `.cube` LUT，只需将 `.cube` 文件放入本目录，并新建 UTF-8 编码、以 Tab（`\t`）分隔的 `index.tsv` 清单文件（已被 `.gitignore` 忽略，不会提交到 Git）：

```text
my-film-look.cube	My Film Look	胶片风格
slog3-to-709.cube	S-Log3 to Rec.709	还原 LUT
```

每行 3 列，格式为：`<文件名>\t<显示名称>\t<分类>`。

构建时若需强制排除本目录下的 `.cube` 和 `index.tsv`（用于公开源码/发行版构建），可传入 Gradle 属性 `-PexcludeBundledLuts=true`。

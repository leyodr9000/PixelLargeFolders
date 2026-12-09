# Pixel 大文件夹

![Pixel 大文件夹](PixelLargeFolders-post-header-v3.png)

为 Pixel Launcher 提供大文件夹、可调背景和文件夹动画的独立 LSPosed 模块。

[下载 APK](https://github.com/leyodr9000/PixelLargeFolders/releases) · [更新记录](CHANGELOG.md)

## 功能

- **大文件夹预览**：支持九宫格、横排、竖排和六列三行超大文件夹。点预览中的大图标可直接启动应用。
- **方形布局**：在「桌面预览 → 桌面图标布局」切换默认、ColorOS 或 HyperOS。
- **拖动调整大小**：使用圆点手柄调整尺寸，实时预览面板变化，图标随布局平滑重排。
- **解散文件夹**：长按桌面上的文件夹，将应用图标放到当前页就近的空格。
- **隐藏底部搜索栏**：在模块设置中开启，重载桌面后生效。
- **自定义背景**：设置背景颜色和不透明度。
- **背景模糊**：桌面文件夹底板模糊程度可调，范围 0–100%，与不透明度分别控制。
- **全屏展开**：固定全屏展开，可调面板圆角和展开图标大小。
- **文件夹动画**：适配展开、收起和应用返回图标的过渡。

## 使用要求

- PixelOS Android 17（API 37）。
- Pixel Launcher 907，包名 `com.google.android.apps.nexuslauncher`。
- 支持 libxposed API 102 的 LSPosed 环境。

当前主要适配手机竖屏。其他 Android 版本和启动器版本尚未适配。

## 安装与启用

1. 从 [Releases](https://github.com/leyodr9000/PixelLargeFolders/releases) 下载并安装 `PixelLargeFolders` APK。
2. 在 LSPosed 中启用「Pixel 大文件夹」，作用域仅勾选 **Pixel 启动器**。
3. 打开「Pixel 大文件夹」调整外观，然后点击「重载桌面」。首次启用时，重载功能可按提示使用 Root。
4. 在桌面长按文件夹，选择放大或调整大小。

模块包名：`dev.pixelos.largefolders`。文件夹内容与桌面位置仍由 Pixel Launcher 保存。

## 背景调节

「背景不透明度」控制底色的覆盖程度；「桌面背景模糊」控制底板后方壁纸的模糊程度。降低不透明度后，更容易观察模糊差异。桌面底板模糊默认 0%，可自行增加。

区域模糊依赖系统的窗口合成支持。系统关闭跨窗口模糊时，底板保留半透明底色。拖动和隐藏期间清理区域模糊，淡出时跟随桌面透明度变化。

## 构建

需要 JDK 17 和 Android SDK `android-37.0`，使用仓库内的 Gradle Wrapper：

```sh
./gradlew assembleRelease
```

Windows 使用：

```powershell
.\gradlew.bat assembleRelease
```

未签名 APK 位于 `build/outputs/apk/release/`。日常安装使用 Releases 中的签名 APK。签名密钥不包含在仓库中。

## 当前状态

当前正式版为 **1.0.4**，沿用原发布签名，可覆盖升级。默认显示底部搜索栏，文件夹布局会随桌面网格调整。

## 许可证

采用 [Apache License 2.0](LICENSE)，第三方代码归属见 [NOTICE](NOTICE)。

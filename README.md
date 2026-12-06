# Pixel 大文件夹

适用于 PixelOS Android 17（API 37）、Pixel Launcher 907 的独立 LSPosed 模块。使用 libxposed API 102。当前发布为 Beta，真机区域模糊和双模块共存仍待验证。

## 功能

- 桌面大文件夹支持九宫格、横排、竖排预览和圆点拖动改尺寸。
- 预览底色、背景不透明度、图标大小可调。
- 新增桌面文件夹底板模糊 0–100%，与底色透明度独立。
- 展开固定为全屏模式，保留展开圆角、图标大小和展开背景模糊设置。
- 包含文件夹展开/收起、预览图标重排和应用返回图标的适配。

## 从「Pixel 任务栏与 Dock」升级

1. 先安装本次附带的 `PixelLauncherTools-Dock-v1.2.8.apk`，覆盖原应用。新版只接管最近任务栏与 Dock，不再安装文件夹钩子。
2. 安装 `PixelLargeFolders-v1.0.0-beta.1.apk`。新包名为 `dev.pixelos.largefolders`，设置入口为「Pixel 大文件夹」。
3. 在 LSPosed 启用「Pixel 大文件夹」，仅勾选 Pixel 启动器（`com.google.android.apps.nexuslauncher`）。Dock 模块可继续启用。
4. 打开「Pixel 大文件夹」后会尝试从同签名 Dock 新版导入旧颜色、透明度和图标等设置。桌面文件夹的位置和内容仍保存在 Pixel Launcher。
5. 点击「重载桌面」，首次启用可按提示授予 Root。旧的合并版应先更新，避免两模块重复接管文件夹。

## 模糊说明

底板使用 Android 的原生区域背景模糊，在圆角范围内处理壁纸等位于 Launcher 窗口下方的内容。不同 ROM 的窗口合成可能影响结果。系统关闭跨窗口模糊时会退回半透明底色；拖动、淡出、隐藏时暂停区域模糊，避免残留。它不会模糊应用图标或同一 Launcher 窗口里的其他视图。

默认桌面底板模糊为 0%，保留原有透明度。测试模糊时建议降低背景不透明度，对比 0% 与 100%。展开背景模糊是另一个设置。

## 构建

需要 JDK 17、Android SDK `android-37.0`。无须私有签名密钥即可构建未签名 APK：

```sh
./gradlew assembleFoldersRelease assembleDockRelease
```

Windows 使用 `gradlew.bat`。两个产物分别位于 `build/outputs/apk/folders/release/` 和 `build/outputs/apk/dock/release/`。日常安装使用 Release 中的签名 APK。仓库不包含私有签名密钥。

## 验证范围

双版本离线构建、Release lint、APK 签名和包名/版本/应用名检查已通过。当前连接的模拟器为 API 35，无法安装仅支持 API 37 的模块；PixelOS 真机暂未连接，因此首个独立版以 Beta 发布。详见 [CHANGELOG](CHANGELOG.md)。

## 回退

保留原合并版与本地基线。若需回到合并版，先在 LSPosed 禁用独立「Pixel 大文件夹」，再使用合并版。不要同时启用两套文件夹钩子。模块界面配置与 Pixel Launcher 数据分开保存，不应清除启动器数据。

## 来源和许可

基于 [PixelLauncherTools](https://github.com/leyodr9000/PixelLauncherTools) 拆分，保留 Apache-2.0 许可证和原项目归属。Flyme 用于交互行为参考，仓库不附带 Flyme APK、反编译产物或厂商资源。

[LICENSE](LICENSE) · [NOTICE](NOTICE)

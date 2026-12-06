# 项目记录

## v1.0.0-beta.2

- 彻底删除任务栏、Dock 和普通桌面动画实现，只保留文件夹运行时。
- 删除对应设置页、配置项、旧包迁移接口和包查询；Provider 使用独立 `.folders` authority。
- 删除双 flavor，默认只构建 `dev.pixelos.largefolders`，versionCode 2。
- 共享 Motion 工具缩减为文件夹所需的三个反射方法。
- 启用 R8 和资源裁剪，显式保留 libxposed 入口、回调和配置记录类。
- APK 大小从 22,468,395 字节降至 2,223,836 字节（约 2.12 MiB），减少约 90.1%。
- `assembleRelease --offline`、Release lint、签名和 DEX 内容检查通过；大文件夹入口保留，Dock 类已不存在。尚未进行本版真机手势验证。
- SHA-256：`ecbed3a4229225306e07e90806db07e802da09fe1cc74443a56827889850a266`。
- 裁剪前版本保留在 Git 标签 `v1.0.0-beta.1-pretrim`，原 Beta 1 发布包仍可回溯。

## v1.0.0-beta.1 · 2026-12-06

- 从 Pixel 任务栏与 Dock 拆出独立包 `dev.pixelos.largefolders`，新增独立设置入口。
- 同一源码使用 `folders` / `dock` 两种构建。大文件夹版只加载文件夹钩子，Dock 1.2.8 只加载任务栏与搜索框钩子。
- 为两个包使用各自 ContentProvider authority 和配置存储。同签名导出接口支持从 Dock 更新版导入旧文件夹外观。
- 桌面文件夹模糊 0–100% 映射为 0–32 dp 原生区域模糊，透明度独立保留。系统禁用模糊时回退半透明底色，隐藏/拖动/淡出时撤销模糊区域。
- 全屏展开改成固定行为；移除设置开关及配置项。
- 编译修正：区域模糊和溢出组内部圆角变量重名。

### 验证

`assembleDockRelease assembleFoldersRelease --offline` 构建成功；Release lint 通过。两包均使用已有发布证书签名，证书 SHA-256：

```
18607842efacdc617f0f71387e9a939cfa05f2ba61f71e1157268d5f7ed6a48f
```

包信息：

| 构建 | 包名 | versionCode | versionName |
|---|---|---:|---|
| folders | dev.pixelos.largefolders | 1 | 1.0.0 |
| dock | dev.pixelos.launchertools | 16 | 1.2.8 |

模拟器为 API 35，安装被 `INSTALL_FAILED_OLDER_SDK` 正确拒绝；未降低最低 SDK。PixelOS 真机未连接。首发 Beta 尚不能宣称已验证区域模糊的真机合成效果、配置迁移与两模块同时加载。

### 回退基线

本地已保留 1.2.7 合并版签名包及此前的 1.2.6 源码/签名包快照。公开仓库只保存源代码和构建配置，不发布设备截图、反编译缓存或签名密钥。回退时禁用独立文件夹模块再加载合并版；不要清除 Pixel Launcher 数据。

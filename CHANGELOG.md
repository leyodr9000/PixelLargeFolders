# 项目记录

## v1.0.1-beta.5 · 2026-12-07

- Beta 4 真机日志在 04:12:22.539 记录 `LAUNCHER_FOLDER_CONVERTED_TO_ICON`，没有单应用绑定参数。用户确认拖动预览为单格，但旧大文件夹范围内仍可拖到剩余应用，且图标居于两列之间。
- 改在 `CellLayout.addViewToCellLayout` 接收最终应用时、原生标记占格之前，将实际参数设为 1×1 并同步临时坐标。原生映射后的锚点、旧文件夹清理和模型写入流程保留。只在解散回调内对身份匹配的应用生效。
- 新增 `Final folder app 1x1 at (...) added` 诊断。版本码 13 已签名安装，安装包哈希与本地产物一致。新版解散行为待重载后复测。回退基线 `6b12811`，原 Beta 4 签名包保留。


## v1.0.1-beta.4 · 2026-12-07

- 用户确认解散后网易云已是 1×1，但视觉中心落在右侧两列之间，不能仅以 span 判断已修复。
- 改为在原生解散回调中将 addInScreenFromBind 的 FolderInfo 参数替换为已完成数据库移动的最终 WorkspaceItemInfo，避免旧文件夹几何参与坐标映射。
- 在该次绑定作用域归一跨度、临时格坐标和 grid-lock，清除视图平移并请求父容器重新布局；普通应用绑定不受此钩子影响。
- 旧版 Beta 3 的 APK 与提交 3d4f8e9 保留回溯。新修复需重新执行解散流程复测；不会直接修改已放置应用的数据库坐标。


## v1.0.1-beta.3 · 2026-12-07

按用户要求保留并依次修复六项：

1. 再次丢标题：当前截图证实应用名存在而标题隐藏。Pixel Folder.onSizeChanged 会 post Lambda19 case 4 将标题设 GONE；定制顶部标题拦截该回调，并恢复可见及整行宽度。
2. 单应用解散：原生 LauncherDelegate$1 将旧 FolderInfo 传入 addInScreenFromBind，跨度被剩余应用继承。FolderSingleItem 在原生清空旧占格后仅在绑定作用域把跨度归一到 1×1，保留坐标与数据库流程。
3. 未命名提示：顶部沿用原生可编辑名称输入框，空名称时显示 hint「未命名文件夹」，不将提示写成实际名称。
4. 小圆命中反馈：限定大文件夹身份，抑制 PreviewBackground.drawBackground/drawLeaveBehind 的普通小圆；accept/rest 仍由原生管理，自定义预览显示面板描边。
5. 悬停拖入撤回闪小文件夹：拖动不再绕过定制面板 morph 和展开 Session。
6. 直接拖出闪小文件夹：同样走面板形变，忽略未附着、隐藏、零 alpha 的拖拽项，保留 Pixel close/drop 清理。

离线构建和 Release lint、签名通过，已安装版本码 11 并核对安装 SHA-256：`f2cf77c93eeaa429d892453d5d487b79fc00c768eec304b49e1af69ebce33df1`。没有代替用户操作桌面；六项交互结果待重载后复测，不宣称视觉已通过。回退基线标签 `v1.0.1-beta.2-before-drag-lifecycle`。


## v1.0.1-beta.2 · 2026-12-07

- 用户从展开文件夹拖出应用后，当前及其他文件夹出现标题/应用名称隐藏；已读取当前设备日志与版本，未见相应 Java 异常。
- 展开文字动画不再捕获可能已为 0 的浮动文字 alpha 作为目标，改用完整可见目标 1；Session 不再把过渡中的 mTextAlpha 零值恢复回去。
- 展开完成时统一恢复标题 footer、实际文字视图以及 BubbleTextView 两层文字 alpha；空名称由条目 title 补回。保留展开期间的原有错峰淡入。
- 包含 Beta 1 拖入面板命中修复；回退基线为正式标签 v1.0.0。名称问题的具体拖动复现与视觉结果仍待用户复测，未宣称已真机消除。


## v1.0.1-beta.1 · 2026-12-07

- 用户反馈大文件夹拖入仅普通图标圆圈范围易命中，1×3 与 3×1 尤其难用；正常避让保留。
- 对照 Flyme 的 CellLayout.getFolderCreationRadius：大文件夹额外放宽普通图标半径。Pixel 907 的目标子视图查询已支持跨格，但距离判定仍按单个图标中心。
- 在 Pixel 原生 getDistanceFromWorkspaceCellVisualCenter 的结果上补充大文件夹实际面板范围检查，拖拽中心在面板内时返回 0 距离。坐标转换到同一 CellLayout 局部空间，兼容桌面概览缩放。
- 原生接收类型、自身拖动检查、悬停展开、写库和面板外避让仍交由 Pixel 管理。未全局放大普通文件夹或图标半径。
- 回退源码为正式版标签 v1.0.0；本版为待真机手动复测的测试版本。


## v1.0.0 · 2026-12-07

- 按用户要求发布正式版；功能与 Beta 7 一致，versionName 为 1.0.0，versionCode 为 8，可覆盖此前 Beta。
- 保留 3×3、1×3、3×1 预览与末格折叠、拖动调整、桌面模糊和透明度、固定全屏展开及主题图标。
- 离线构建、Release lint、签名校验和包信息核对通过。使用原发布证书，保留历史标签回退。
- APK 2,224,004 字节，SHA-256 `3094d6a4dc56f6a8ac56e90df2aeafdf89b2990c3525b10e5bb06e4d07ab6865`。
- 本次未新增真机手势验证，不将正式发布标记视为新增测试结论。


## v1.0.0-beta.7 · 2026-12-07

- 应用自适应图标中的文件夹图案缩小 18%，保留主题图标支持。
- 移除展开背景模糊层和滑块，保留桌面预览模糊与不透明度调节。
- 包含 Beta 3–6 的预览模糊交接、祖先透明度同步、关闭崩溃修复及深浅主题刷新改动。
- 已构建、签名并安装到真机，版本码 7。视觉效果仍需持续复测。
- APK 大小 2,224,004 字节；SHA-256 `590b38ad915e8431c6dc4a9287cbc04804c35d1925d68157b0db74ffd6f696b6`。
- 发布新版头图，按 3×3、1×3、3×1 和末格折叠规则绘制。

## v1.0.0-beta.6 · 2026-12-07

- 模块图标改为浅薄荷底、深青绿色文件夹和圆角应用网格，替换旧任务栏图案。
- 使用 Android 自适应前景/背景分层，由启动器决定外部裁切形状；提供独立 monochrome 图层支持系统主题图标，普通和 roundIcon 指向同一资源。
- 图案保持在自适应图标安全区域内，无文字和位图资源。此前版本保留于 Git 历史。


## v1.0.0-beta.5 · 2026-12-07

- 用户反馈深色切回浅色后，桌面预览图标仍旧为深色，展开时才刷新并闪变。
- 检查 Pixel Launcher 907：原生通过 Folder.reapplyItemInfo() 将文件夹内容标为需重新绑定，定制预览此前只监听 onItemsChanged，未接入该刷新路径。
- 新增原生 reapplyItemInfo 通知同步重绑预览；预览收到 Configuration 变化时，以当前 Context 对已有图标重新 applyFromWorkspaceItem 并 verifyHighRes，同时更新底色和强调色。图标名称继续隐藏，原生展开页标签不受影响。
- 修复前源码标签为 `v1.0.0-beta.4-before-theme-refresh`。视觉效果需用户深浅往返切换后复测。


## v1.0.0-beta.4 · 2026-12-07

- 抓取到多次 Launcher 主线程崩溃：`Folder.closeComplete → ViewGroup.removeView → removeFromArray` 空指针。原始 crash buffer 已保存于本地 build 目录，不上传设备日志。
- Beta 3 在文件夹 `onDetachedFromWindow` 清理期间同步删除同父容器模糊层，重入父容器移除流程，导致子视图数组状态被破坏。
- 清理改为立即禁用模糊并隐藏旧层，清空会话引用，再 post 延后移除旧层；每次清理捕获旧实例，避免删除下一次展开新建的层。
- 离线构建、Release lint、签名校验通过；已覆盖安装真机，核对版本码 4 和安装 APK 哈希一致。修复效果待用户重复开关文件夹复测。
- Git 历史保留 Beta 3 实现和 Beta 2 回退标签；不清除启动器数据。


## v1.0.0-beta.3 · 2026-12-07（真机待复测）

- 用户截图显示：收起结束时从清晰透明底板突变为模糊底板；展开时其他文件夹留下区域模糊轮廓；展开模糊 0/100 差异不明显。
- 动画面板接入与静态预览相同的区域模糊，半径随形变进度过渡，结束时移交预览。底色不透明度仍独立控制。
- 区域模糊每次预绘制同步所有祖先视图的累积透明度，避免 Workspace 隐藏后 SurfaceFlinger 区域继续显示。淡出时不再只在 alpha=1 才允许模糊。
- 展开背景改用独立全屏区域模糊层，0–100% 对应 0–64 dp，随展开进度调节；结束或关闭清理。替换当前设备效果不明显的 folder depth 映射。
- 构建、Release lint、签名验证通过；已覆盖安装到真机并核对安装包 SHA-256：`b9d02441336d861156f4b3b2e2d64098a328595a3b67c67aee7774eb2d1ee764`。尚未代替用户操作手势，视觉修复结论待复测。
- 回退源码标签 `v1.0.0-beta.2-before-blur-handoff`；Beta 2 原签名包保留。降级安装可能需要使用高版本码的基线重建包，勿清除启动器数据。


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

# VanStep-多任务增强插件
![alt text](icon-1.png)
[![Android](https://img.shields.io/badge/Android-15%20%7C%2016-3DDC84?logo=android&logoColor=white)](#环境要求)
[![HyperOS](https://img.shields.io/badge/HyperOS-2.0%20%7C%203.0-FF6900)](#环境要求)
[![许可证](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

查资料的时候想顺手回条消息，或者把刚截的图发给另一个应用，来回切窗口挺打断思路的。VanStep 把锤子手机上「一步」的用法带回来了。手指从屏幕上角往里一滑，眼前的应用就缩进工作台。旁边留几个位置给别的应用，上面还能随手拖图、拖文件。

工作台通过 LSPosed 接收手势，由 Android 的 `system_server` 管理窗口。开好之后，平时用的还是你原来的桌面。

## 环境要求

- 需要支持 libxposed API 102 的 Xposed 框架。Android 15／16 上的 HyperOS 2／3 是主要适配环境。
- Android 12／12L（API 31／32）已有实时窗口和前台任务入场的兼容路径。miui14未尝不可。

## 安装

1. 安装 VanStep APK（`io.github.laobilaxi233.vanstep`）。授予root权限，文件读取权限，应用列表权限。
2. 在 LSPosed 管理器中启用 VanStep，勾选「系统框架」。MIUI 和 HyperOS 用户还要勾选「系统桌面」（`com.miui.home`），以加载桌面的手势适配。
3. 首次启用后，等作用域内的进程加载模块。打开一个应用，从左上角或右上角朝屏幕中间斜着往下滑，试试看。

## 打开后怎么玩

- **打开工作台**。从支持的全屏应用触发时，当前应用会顺着手势缩进主窗。从系统桌面触发时，有空位就把桌面带进来。也可以点 VanStep 图标打开工作台。
- **用磁贴打开**。在快捷设置编辑页添加 VanStep 磁贴，点一下就能打开工作台。只想用图标、磁贴或命令启动时，可以在 VanStep 设置里关闭「手势启动」。
- **切换应用**。点顶部应用栏可以打开应用，点侧窗可以把它换到主窗。应用列表支持置顶、手动排序和按使用频率排序。把侧窗往外滑，任务就会退到后台，之后还能从系统最近任务接着用。
- **滚动副窗**。默认分栏布局下，可在「实验性功能」开启「滚动副窗」。当小窗数量超过三个，沿副窗栏滑动可以查看其余任务。普通退出后，重新进入会恢复仍可用的任务和滚动位置。「解锁更多小窗口」可以把槽位上限提高到 20 个。
- **置顶小窗**。长按「VanStep」标题进入移动模式，单指把应用窗拖到标题上方的组件区。置顶窗作为一张组件页显示，沿页码圆点横滑或点击圆点可切页，窗内的滑动由应用处理。再次进入移动模式，可以拖入另一扇窗来交换，或把置顶窗拖回主窗。
- **拖图、拖文件**。顶部有「最近媒体」「近期文件」和「中转站」。把条目拖到应用图标上就能分享，拖到窗口里则会尝试在该窗口打开。命中分享目标时会有震动反馈。
- **中转站**。可以拖入近期文件、最近媒体和提取出的文字或图片。落点会亮起，松手后可从中转站再次拖出。当前组件页未显示中转站时，拖拽期间可用顶部分享栏中的「中转站」。
- **长按提取文字和图片**。开启「拖拽分享」后，长按可识别的内容即可提取。也可在「拖拽分享设置 → 触摸行为」开启「双指长按触发」。第一指按住内容，第二指按在同一个应用窗内，两指静止至预览出现，再用第一指拖动。文字可以先在分词界面选好，再长按拖到窗口或分享目标。
- **切到播放器**。左右滑动顶部组件，可以在播放器和三个快捷入口之间切换。播放器支持播放、暂停和切歌，下次打开还会记得上次停在哪一页。
- **返回或退出**。工作台里的返回手势交给焦点应用，Home 在工作台里处理。要结束工作台，用顶部的退出按钮。当前焦点任务会放大回到前台，其他任务会留在系统最近任务里。

## Shell 命令

在 **VanStep 设置 → Shell 命令** 可以查看并逐条复制命令。把命令粘贴到设备的 root shell 或拥有 root 权限的自动化工具中运行。

```sh
# 启动
am start -n io.github.laobilaxi233.vanstep/com.hyper.onestep.WorkspaceCommandActivity -a com.hyper.sidebar.ACTION_ON_ONE_STEP
# 关闭
am start -n io.github.laobilaxi233.vanstep/com.hyper.onestep.WorkspaceCommandActivity -a com.hyper.sidebar.ACTION_OFF_ONE_STEP
# 切换
am start -n io.github.laobilaxi233.vanstep/com.hyper.onestep.WorkspaceCommandActivity -a com.hyper.sidebar.ACTION_TOGGLE_ONE_STEP
```

启动支持冷启动。关闭会正常退出工作台，并将任务交还系统。切换会根据工作台当前状态决定启动还是关闭。原有 `am broadcast` 脚本可继续向 `io.github.laobilaxi233.vanstep` 发送同名动作。

## 遇到问题

先打开 **设置 → 诊断**。这里会列出设备信息和 Hook 点位，即使模块还没激活，也可以从这里导出诊断结果。

如果问题能复现，先打开「记录日志」，再做一遍出问题的操作，然后点「导出日志」。文件会保存到 `Download`，里面有系统与桌面版本、屏幕参数、点位匹配结果和工作台日志。同一次手势用同一个 `stream` 编号，可以拿它对照桌面进程与系统进程的记录。系统缓冲区里还能读到的近期兼容事件会附在文件末尾，能读到多少取决于缓冲区保留的内容，以及当前的系统日志权限或 root 授权。

- **上角斜滑没反应**。先确认 LSPosed 支持 API 102，再看诊断页里的系统框架有没有加载 VanStep。
- **工作台打开了，窗口却没画面**。在日志里找 `Native workspace registered in system_server`，确认窗口服务已经注册。再找 `Settled native slots`，对照任务 ID、槽位和焦点。

还卡着的话，欢迎提 [Issue](https://github.com/LAOBILAXI233/onestep_on_hyper/issues)。带上机型、Android 和 ROM 版本、桌面版本、LSPosed 版本，以及哪一步出了问题。截图或录屏能帮助看清现象，诊断页导出的日志则方便定位代码。

## 构建与开发

用 JDK 21 构建调试 APK。

```sh
./gradlew :app:assembleDebug
```

Windows PowerShell 下运行 `.\gradlew.bat :app:assembleDebug`。APK 生成在 `app/build/outputs/apk/debug/app-debug.apk`。

| 路径 | 这里放了什么 |
| --- | --- |
| `app/src/main/java/` | 工作台界面与系统任务管理 |
| `app/src/main/kotlin/` | Compose 设置界面 |
| `app/src/main/resources/META-INF/xposed/` | LSPosed 模块入口、作用域和热重载配置 |
| `app/src/main/res/` | 布局、图标和字符串 |

### 窗口怎么进出工作台

VanStep 把每一帧的槽位位置和大小交给 `system_server`。任务 Surface 留在 WindowManager 的原生显示层级里，按原画布比例缩放。传统布局下，焦点窗口接收系统投递的触摸和返回，侧窗上的切换和滑动由工作台处理。退出时，VanStep 恢复任务的窗口模式和边界，再把任务交还给系统。

### Hook 热重载

APK 开启了 API 102 自动热重载。支持该功能的框架可以把更新应用到已加载模块的进程。重载前，VanStep 会先归还工作台任务。要是还有应用正准备入窗，本次重载会暂缓，等启动结束后再试。

抓日志时，可以按 `VanStepXposed`、`VanStepWorkspaceInput`、`OneStepGlobalGesture` 和 `VanStepNativeWindow` 过滤。

## 致谢

VanStep 从 [SmartisanTech/packages_apps_OneStep](https://github.com/SmartisanTech/packages_apps_OneStep) 移植而来。谢谢锤子科技开源 One Step 和 BigBang。原版 BigBang 的 `com.smartisanos.textboom` 也给还原分词动画时序、碎片配色和窗口参数提供了参考。

- [HyperDragShare](https://github.com/Leaf-lsgtky/HyperDragShare) 为分词、拖拽分享和拖动预览打下了基础。
- [LSPosed](https://github.com/LSPosed/LSPosed) 和 [libxposed](https://github.com/libxposed/api) 提供了系统框架和桌面进程的 Hook 接口。
- [OneStep4](https://github.com/SangLuoCN/OneStep4) 提供了实现思路。[smartisan-launcher-maintained](https://github.com/rianlu/smartisan-launcher-maintained) 为旧版集成提供了锤子桌面的维护源码。
- 感谢 JIUSIS 的 MiStep 为 VanStep 的 HyperOS 4 兼容性排查和真机验证提供参考。[MiStep 项目](https://github.com/JIUSIS/MiStep)
- 设置页使用 [Miuix](https://github.com/compose-miuix-ui/miuix)。底部悬浮栏、卡片和状态标签参考了 [SukiSU-Ultra](https://github.com/SukiSU-Ultra/SukiSU-Ultra) 的管理界面。液态玻璃效果基于 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)。
- 部分图标来自 [Lucide](https://lucide.dev)。

## 许可证

上游 Smartisan OneStep 以 Apache-2.0 发布。本项目以 [GPL-3.0](LICENSE) 发布，第三方组件遵循各自的许可证。图标的版权与许可见 [第三方声明](THIRD_PARTY_NOTICES.md)。

## 参与项目

遇到问题或有个想做的小功能，欢迎开 Issue，也可以直接发 Pull Request。谢谢每一位愿意试用、反馈和贡献代码的人。

如果 VanStep 刚好让你少切了几次应用，欢迎点个 Star。
BUY ME A COFFEE :)
![请我喝杯咖啡的二维码](PixPin_2026-09-06_22-43-40-1.png)

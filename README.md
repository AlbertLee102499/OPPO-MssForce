# OPPO-MssForce · 声音分轨强开

一个 LSPosed 模块：让 ColorOS 的「声音分轨」对不在官方白名单里的应用也能使用。
支持自定义任意应用，添加后自动向 LSPosed 申请作用域。

> 默认把应用写进系统的分轨白名单，由系统原生处理：每个应用独立开关，退出应用后自动关闭，不会每次打开都自动开启。

## 功能

- 在白名单之外强开声音分轨：抖音、抖音极速版、抖音火山版默认在列表里，其它应用可以自己添加
- 从已安装应用里选，或者手动输入包名（可以一次输入多个）
- 添加后自动向 LSPosed 申请作用域，移除时自动取消
- 主页显示系统作用域是否齐全，缺少时可以一键申请
- 两种实现方式：写入系统白名单（默认，见下文），或借用哔哩哔哩（备用）
- 借用方式下，打开强开的应用时可选三种行为：每次询问（默认）、不提示只在拖动滑条时开启、旧版行为
- 液态玻璃界面，跟随系统深色和浅色

## 要求

- ColorOS，系统自带声音分轨功能
- LSPosed 2.x（支持 libxposed API 101/102）
- Android 12 及以上；完整的玻璃折射效果需要 Android 13 及以上

## 安装和使用

1. 从 [Releases](../../releases) 下载 APK 并安装
2. 在 LSPosed 中启用模块，确认推荐的作用域都已勾选：系统框架、智能媒体控制、Atlas、音效中心
3. 重启手机（只需要这一次，LSPosed 注入系统进程要求重启）
4. 打开模块添加应用，在 LSPosed 的通知里允许作用域申请
5. 强行停止该应用后重新打开，播放时用系统自带的声音分轨入口开启

之后增删应用都即时生效，不用再重启。

## 原理简述

强开的应用在系统各处都被伪装成白名单里的借用应用：

- **分轨面板**（智能媒体控制）：查询和开关分轨时把包名换掉，面板不再提示不支持
- **系统服务**（system_server、Atlas）：白名单查询返回 true；推给音频服务的 uid 映射里把包名换掉
- **应用进程**：关闭 offload、direct 和低延迟输出，让声音走系统混音，分轨音效才挂得上
- **音效中心**：分轨开启时把杜比情景切换到电影模式

强开列表存放在 LSPosed 的 RemotePreferences 里，修改后会实时推送到各个进程。

所有强开的应用共用借用应用的分轨开关，在一个应用里开过，下次打开别的强开应用时也会是开着的。
所以在「每次询问」和「不提示」模式下，system_server 会监听播放状态：强开的应用在一个新进程里第一次开始播放时，
智能媒体控制会先关掉分轨，再按模式询问；系统对「是否已开启」的查询也会如实回答，不再一律回答已开启。

## 写入系统白名单（默认）

ColorOS 在多媒体名单 `Multimedia_Daemon_List.xml` 的 `<mss-whitelist>` 里登记支持声音分轨的应用，手动加上

```xml
<name>包名</name>
<attribute>3</attribute>
```

就能让应用原生支持分轨。这个模式由模块自动完成，依据 atlasService 17.0.1 的实现：

- Atlas（`com.oplus.atlas`，进程 `com.oplus.persist.multimedia`）依次加载 `/system_ext/etc/Multimedia_Daemon_List.xml`
  和线上名单 `/data/oplus/multimedia/Multimedia_Daemon_Online_List.xml`；它自己不解析 `mss-whitelist`，
  加载线上名单后把文件设为全局可读，并用 `rom_update=true` 让原生音频服务重新读取
- 模块在 Atlas 进程里改写线上名单（没有就以 system_ext 的为底创建），在 `<mss-whitelist>` 末尾加上强开的应用，
  然后同样发出 `rom_update=true`；系统下发新名单（RUS）时，写盘前也会补上
- attribute 按位组合：`1` 国内版启用、`2` 海外版启用、`16` 视频类（国内音乐应用是 3、国内视频是 17、Spotify / Apple Music 等海外应用是 2）。
  新加入的应用用 3；已经在系统名单里但缺少 `1` 的（比如 Apple Music 的 2），只给它补上这一位，原值记录下来，撤回时改回去
- 加入的条目包在 `<!-- mssforce:begin -->` 和 `<!-- mssforce:end -->` 之间，删掉应用或切回另一种方式时精确撤回，
  系统原有内容一个字节都不动；线上名单是模块创建的，撤回时直接删除

这个模式下伪装相关的 Hook 全部停用，分轨完全走系统原生逻辑：每个应用有独立开关，应用退出后系统会自动关闭分轨
（Atlas 的 `MssPanelHelper` 在进程结束时调用 `setMssEnable(包名, false)`），所以不会出现每次打开都自动开启。
修改列表即时生效，重新打开对应应用即可。

卸载模块前，建议先切回「借用哔哩哔哩」或清空列表，让模块撤回写入的条目。

## 排查问题

在 LSPosed 日志里搜索 `MssForce`，其中几个关键词：

- `package list`：各进程读到的列表；出现 `DEFAULT` 表示那个进程没有读到你保存的列表
- `package ready`：各进程被识别成什么
- `repush uidmap`、`uidmap/mss donor`：uid 映射有没有重新推送、包名有没有被替换
- `setMssEnable`：拖动滑条后服务端返回 accepted 还是 SERVER REJECTED
- `session start`、`prompt posted`、`blocked automatic enable`：借用方式下开始播放时的询问流程；看到 `prompt skipped` 表示智能媒体控制的通知被关了
- `whitelist:`：白名单方式下线上名单的改写、`rom_update=true` 和 uidmap 重推

白名单方式下分轨被拒绝（`SERVER REJECTED`），而应用确实在名单里时，多半是系统本身的限制：

- 同一时间只有一个应用能使用声音分轨，先关掉前一个应用的分轨或退出它
- 声音分轨和空间音频互斥，蓝牙耳机开着空间音频时会被拒绝

白名单方式下系统会弹出自己的提示说明原因，模块不会拦截。

分轨面板的类名（`V2.a`、`d2.g` 等）是混淆过的，系统更新后可能失效（只影响借用方式）。

## 编译

需要 JDK 17 及以上。AGP 会自动下载 compileSdk 37.2 和对应的 build-tools。

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
# 可选：用自己的签名
cat > keystore.properties <<'PROPS'
storeFile=your.jks
storePassword=...
keyAlias=...
keyPassword=...
PROPS
./gradlew :app:assembleRelease
```

没有 `keystore.properties` 时使用 debug 签名。

## 致谢

- [libxposed](https://github.com/libxposed) — 新版 Xposed API
- [Kyant0/Backdrop](https://github.com/Kyant0/Backdrop)（Apache-2.0）— 液态玻璃效果；`app/src/main/java/io/xswl/mssforce/glass/` 下的部分组件改编自其示例程序，许可证见同目录的 `LICENSE-Backdrop.txt`
- [ColdP/AuraPlayer](https://github.com/ColdP/AuraPlayer) — 界面风格参考

## 许可证

[GPL-3.0](LICENSE)

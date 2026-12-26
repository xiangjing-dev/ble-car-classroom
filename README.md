# 蓝牙小车课堂 | BLE Car Classroom

这是我借助 Google AI Studio 开发的 Kotlin Android 应用。一部手机既可以当小车遥控器，也可以当通信实验台：推摇杆时，除了看车的动作，还能观察手机发出的字节、接收车端回报，并对照虚拟小车理解指令。它和[关联的 STC8 智能小车工程](https://github.com/xiangjing-dev/stc8-bluetooth-car)中归档的 Java 遥控 App 1.5.0 是两个不同项目。

**本仓库是 1.0 的私有源码归档，不是安装包或可无条件复现的发布版本。** 原始 APK（Android 安装包）留在本地。本次核对了源代码、构建配置、原始 APK 和单片机协议，没有给手机安装应用，也没有连接或测试实车。以下各功能描述以代码为依据。

## 应用里有什么

| 界面与模块 | 可以做什么 | 代码入口 |
| --- | --- | --- |
| 设备与遥控 | 扫描和连接低功耗蓝牙设备，选择读写通道；摇杆给出横纵轴、方向和速度，按钮控制动作。支持内置手柄帧和自定义动作协议。 | [设备通信](app/src/main/java/com/example/ble/BleManager.kt)、[驾驶界面](app/src/main/java/com/example/drive/DriveScreen.kt)、[手柄换算](app/src/main/java/com/example/drive/GamepadFrameEngine.kt) |
| 巡线与状态 | 识别车端报告的能力，切换巡线、请求开始或停止、发送续期，解析状态与应答。**界面显示停止不等于车轮已经停止。** | [管理帧构造](app/src/main/java/com/example/ble/BleModels.kt)、[会话控制](app/src/main/java/com/example/MainViewModel.kt) |
| 虚拟小车 | 在手机内模拟接收帧和小车状态，观察动作与保护逻辑。适合先做帧级练习，不能代替真实固件、电机或蓝牙链路。 | [模拟器](app/src/main/java/com/example/ble/VirtualCarSimulator.kt)、[虚拟控制台](app/src/main/java/com/example/drive/VirtualCarScreen.kt) |
| 串口式调试与协议 | 用文本或十六进制收发字节、查看通信记录、逐字段拆帧；检查或编辑动作协议。这里是 **BLE 通道上的串口式数据**，不是手机 USB 串口。 | [调试台](app/src/main/java/com/example/debug/DebugSerialTab.kt)、[帧解析器](app/src/main/java/com/example/protocol/FrameDissector.kt) |
| 教学实验 | 七个实验围绕喇叭指令、读回传、拼手柄帧、丢信号、非法帧、管理帧校验、自定义协议检查展开。预测、验证和故障情形都可以从实验界面进入。 | [实验目录](app/src/main/java/com/example/lab/LabModels.kt)、[实验界面](app/src/main/java/com/example/lab/LabScreen.kt) |
| 记录与个性化 | 本机保存偏好，支持驾驶报告、勋章和装饰主题。课堂本地口令用于界面功能，不代表云端身份认证、订阅或支付系统。 | [本机存储](app/src/main/java/com/example/data/AppPreferencesRepository.kt)、[驾驶报告](app/src/main/java/com/example/vip/VipReportAndMedalScreens.kt) |

## 一条指令怎样到达电机

```mermaid
flowchart LR
    UI["遥控 / 调试 / 教学"] --> VM["会话与状态 MainViewModel"]
    VM --> Frame["手柄帧 / 管理帧 / 自定义字节"]
    Frame --> BLE["Android BLE 写通道"]
    BLE --> Module["车载蓝牙模块"]
    Module --> MCU["STC8 固件"]
    MCU --> Motors["电机 / 车灯 / 喇叭"]
    MCU --> Module
    Module --> RX["BLE 通知 / 字节拼行"]
    RX --> VM
    Frame --> Sim["手机内虚拟小车"]
    Sim --> VM
```

BLE（Bluetooth Low Energy，低功耗蓝牙）中，手机先发现设备，再发现 GATT（Generic Attribute Profile，通用属性协议）的服务和特征。可以把特征理解为“写指令”和“收通知”的通道。代码优先识别 FFF0/FFF1，支持 FFE0/FFE1 以及手选通道；模块实际广播、特征属性和权限与代码预期相符，才有可能通信。Android 12 及以上需要扫描/连接权限；旧版 Android 的扫描有位置权限要求。应用清单不要求设备一定有 BLE 硬件，这不意味着没有蓝牙也能遥控实车。

内置手柄帧是 8 字节 `DD 77 X Y A B C D`，X 向右为正、Y 向前为正。死区、限幅、曲线和平滑会参与换算，摇杆位移并不直接等于车轮实际转速。管理帧为 `DD 78 OP SEQ ARG 00 00 CRC`；OP 是操作码，SEQ 是序号，CRC（Cyclic Redundancy Check，循环冗余校验）帮助检测传输错误，不是身份认证。车端上报和应答经 [TelemetryParser](app/src/main/java/com/example/ble/TelemetryParser.kt) 解析；给出发送记录不等于车端已执行。

**联调前必读：[与综合赛车固件的协议兼容性](docs/protocol-compatibility.md)。** 当前应用的“续期中断，小车将自动停车”不能作为综合固件 LINE 自动巡线的安全保证。不要用断开蓝牙代替停车。AUTO 避障不等于 LINE 巡线，虚拟小车结果也不等于实车结果。

## 技术栈与目录

- Kotlin、Jetpack Compose（声明式界面）、Material 3、ViewModel（界面状态）、协程与 StateFlow（异步任务与可观察状态）、Preferences DataStore（本机偏好存储）。应用没有通过蓝牙代码调用 Google AI Studio 在线推理。
- Android Gradle Plugin（Android 构建插件）9.1.1；Gradle 9.3.1；Compose 编译插件版本 2.2.10；Java 源码目标 11 与**运行 Gradle 的 JDK 17** 是两回事。
- 包名 `com.aistudio.blecarclassroom.hmrcxk`，源码命名空间 `com.example`。配置声明版本 `1.0`（内部版本号 `1`）、最低 API 24、目标 API 36、编译 API 36.1。不要用 API 35 改写配置来声称构建验证通过。
- [版本目录](gradle/libs.versions.toml)列出的库不一定被应用启用，实际依赖以[应用构建文件](app/build.gradle.kts)的非注释声明为准。

```text
app/
  src/main/AndroidManifest.xml       权限、启动入口
  src/main/java/com/example/         界面与会话状态
    ble/  drive/  protocol/          通信、遥控与协议
    debug/  lab/  data/  ui/  vip/   调试、实验、本机存储与界面
  src/main/res/                      可归档的资源定义；部分资源仅本地保留
  src/test/                          JVM 单元测试与 Robolectric 界面测试
  src/androidTest/                   设备端测试
gradle/                              依赖版本与 Wrapper 版本记录
docs/                                协议对照和恢复说明
```

## 怎么构建，哪些已经验证

从仓库克隆后，**先读[本地恢复与构建说明](docs/build-and-recovery.md)**。少了视觉资源、两个代码形式的视觉文件或合适的工具链，都不能假设 `assembleDebug` 能成功。不要用占位图片假装恢复了原界面。

| 检查项 | 本次证据和边界 |
| --- | --- |
| 原始导出 APK | 本地原包 12,028,541 字节；Android 工具读出相同的包名和版本，APK v2 签名校验通过。这只证明检查的那个文件，不证明手机上安装的是同一份。 |
| 独立构建 | 本机已有 JDK 17、API 35 和 Build Tools 35.0.0；本次未取得完整 9.3.1 构建入口和所需 SDK 36.1 工具链，未产出独立 APK。 |
| 测试 | 导出源码中有 13 个普通 JVM 测试、6 个 Robolectric 测试和 1 个设备测试；“存在测试”不等于“20 项通过”。本次未运行这些测试。 |
| 手机与小车 | 作者已有手机安装版本；本次不读取手机安装信息，不触发实车动作，不声称确认其版本、签名一致性、通信距离或实际停车效果。 |

## 归档边界

这是作者在 Google AI Studio 辅助下开发的工程，不代表 Google 或课程品牌的官方产品。首批仅保存已审核的源码、配置和文档；不附原始 APK、真实密码、签名文件、工作区历史或待确认的品牌标识、动画和图标。没有为整个项目添加开源许可证。私有保存也不代表获得第三方素材的再分发权。仓库之外仍有原始导出，恢复明细见[归档说明](docs/build-and-recovery.md)。

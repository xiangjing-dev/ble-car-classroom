# 蓝牙小车课堂 | BLE Car Classroom

我在学习单片机和 Android 开发时，借助 Google AI Studio 做了这款应用。它把手机遥控器和通信实验台放在一起：推一下摇杆，可以看到控制指令变成了哪几个字节；收到小车回传时，也可以对照原始数据，看懂车端报告的距离、运动方向和停车原因。没有小车，可以先用应用内的模拟器练习。

`Kotlin` · `Android` · `Jetpack Compose` · `Bluetooth Low Energy（BLE，低功耗蓝牙）`

## 应用预览

以下 7 张截图采集自 Android 真机上由 Google AI Studio 导出的原安装版，应用版本 1.0（版本号 1）。手机安装包尚未与原始 APK 逐字节核对，也不是本仓库的中性视觉资源版实际编译、安装后的运行截图。展示中的连接状态、距离、电压和串口收发记录均来自应用内置的虚拟小车；采集时未连接或操控真实车辆。状态栏及部分协议、档案名称已作纯色遮挡，画面其余内容保持原状。点击图片可查看原比例大图。

<table>
  <tbody>
    <tr>
      <td align="center" width="33%">
        <strong>功能首页</strong><br />
        <a href="docs/screenshots/01-home.png"><img src="docs/screenshots/01-home.png" width="220" alt="蓝牙小车课堂首页，显示驾驶模式、调试模式和课堂实验入口" /></a><br />
        驾驶、调试、课堂实验三个入口。
      </td>
      <td align="center" width="33%">
        <strong>蓝牙设备管理</strong><br />
        <a href="docs/screenshots/02-bluetooth.png"><img src="docs/screenshots/02-bluetooth.png" width="220" alt="未连接的蓝牙设备管理页，显示无需硬件的虚拟小车选项" /></a><br />
        选择设备或进入虚拟小车。
      </td>
      <td align="center" width="33%">
        <strong>虚拟小车</strong><br />
        <a href="docs/screenshots/05-simulator.png"><img src="docs/screenshots/05-simulator.png" width="220" alt="虚拟小车俯视图与当前模拟状态，车处于停止、占空比为零" /></a><br />
        观察模拟运动、声光及状态反馈。
      </td>
    </tr>
    <tr>
      <td align="center" width="33%">
        <strong>串口式调试</strong><br />
        <a href="docs/screenshots/06-serial-debug.png"><img src="docs/screenshots/06-serial-debug.png" width="220" alt="串口式调试界面，显示带模拟标记的遥测文本和发送区域" /></a><br />
        读取模拟遥测，查看收发数据与拆帧入口。
      </td>
      <td align="center" width="33%">
        <strong>协议档案</strong><br />
        <a href="docs/screenshots/08-protocol.png"><img src="docs/screenshots/08-protocol.png" width="220" alt="协议档案列表，显示内置手柄帧和动作型协议选项，部分名称已遮挡" /></a><br />
        管理内置手柄帧和自定义动作协议。
      </td>
      <td align="center" width="33%">
        <strong>课堂实验</strong><br />
        <a href="docs/screenshots/09-laboratory.png"><img src="docs/screenshots/09-laboratory.png" width="220" alt="课堂实验目录，显示实验题目和手机已有的三项学习进度" /></a><br />
        从通信验证到字节与校验原理，共七项实验。<br /><strong>旧版实验4的500 ms提示只适用于手动控制，不代表巡线断连会停车。</strong>
      </td>
    </tr>
  </tbody>
</table>

<p align="center">
  <strong>横屏摇杆驾驶（虚拟小车）</strong><br />
  <a href="docs/screenshots/03-joystick.png"><img src="docs/screenshots/03-joystick.png" width="720" alt="横屏摇杆驾驶界面，模拟小车处于停止状态，显示八字节空档帧、模拟距离及电压" /></a><br />
  摇杆、声光按键、急停请求入口与即时控制帧集中展示。
</p>

> 首页和实验目录中的「已完成 3/7」是手机已有的个人学习进度，不是本次测试结果。原安装版实验 4 的 500 ms 失联保护描述仅适用于相符固件的普通手动控制模式，不可理解为 LINE 巡线或 AUTO 自主模式在断连后必停。当前公开版源码已修正相关提示，控制层风险仍需后续实车验证；详见[协议兼容性与停车边界](docs/protocol-compatibility.md)。

## 不接硬件，从这里开始

做下面的练习时保持真车断电，尤其是之前开启过「自动重连」时。此处只看手机生成的模拟数据。

1. 在模式选择页进入 **课堂实验 → 实验 2：读懂小车的回传**，点「一键连接虚拟小车观察实时回传」。不必扫描周围的蓝牙设备。
2. 拖动「虚拟距离」滑杆，留意 `T,1,...` 原始文本里的距离字段，再与下方解析表对照。比如设在 **约 300 mm**，两处读数应同时接近 300 mm（30 cm）。这里改变的是模拟输入，不是手机在测距。
3. 再进实验 3，把横轴 `X` 调为 `−100`。为什么帧里出现 `9C`？这是 `−100` 用一个有符号字节表示时的十六进制写法。先看懂发送的数据，再判断车端是否按预期响应。

## 功能与源码

| 入口 | 可以做什么 | 从哪里读代码 |
| --- | --- | --- |
| 驾驶模式 | 发现和连接 BLE 设备、选择可写通道；用摇杆平移或转向、控制声光，也可选择自定义动作协议。摇杆中心有死区，限速与速度曲线参与计算，手指推到头并不等于车轮达到某个实测速率。 | [蓝牙连接](app/src/main/java/com/example/ble/BleManager.kt) · [手柄帧换算](app/src/main/java/com/example/drive/GamepadFrameEngine.kt) |
| 巡线面板 | 识别兼容车端的能力公告，发起切换、启动、续期或停止请求；用回传查看巡线状态及五路传感器读数。不是所有 BLE 小车都有此面板。 | [会话管理](app/src/main/java/com/example/MainViewModel.kt) · [状态解析](app/src/main/java/com/example/ble/TelemetryParser.kt) |
| 虚拟小车 | 在手机内接收同类指令，显示俯视运动、模拟障碍物距离和电量，并产生遥测。适合区分「手机没有发对」和「还需要看车端」；不能据此确认真实巡线、无线链路或刹车性能。 | [模拟器](app/src/main/java/com/example/ble/VirtualCarSimulator.kt) |
| 调试模式 | 用文本或十六进制收发数据、查看记录、逐字节拆帧；分析器列出字节的位置、数值和含义。这里的「串口」是蓝牙通道上的调试界面，不是手机的有线串口。 | [串口调试](app/src/main/java/com/example/debug/DebugSerialTab.kt) · [帧解析器](app/src/main/java/com/example/protocol/FrameDissector.kt) |
| 协议管理 | 为不同教学固件配置动作指令，检查必要动作及配置格式，再用虚拟小车逐项核对。协议档案中的「停止」不能保证任意真车都认得。 | [协议编辑](app/src/main/java/com/example/protocol/ProtocolEditScreen.kt) · [配置校验](app/src/main/java/com/example/protocol/ProtocolValidator.kt) |

**[七个课堂实验](app/src/main/java/com/example/lab/LabModels.kt)** 按问题组织：① 用喇叭验证下行通信；② 读回传；③ 拼一个手柄帧；④ 观察手动模式丢信号后的保护；⑤ 对比合法帧与非法帧；⑥ 给管理帧做 CRC（Cyclic Redundancy Check，循环冗余校验，用于发现传输错误）；⑦ 自查自己的动作协议。涉及车轮运动的实验在界面上设有架空确认，不应当作真实车辆已经安全的证明。

## 从手指到小车，再回到屏幕

```mermaid
flowchart LR
    UI["驾驶 / 调试 / 课堂实验"] --> VM["MainViewModel：会话与状态"]
    VM --> Frame["编码：手柄帧、管理帧或自定义指令"]
    Frame --> BLE["Android 蓝牙通道"]
    BLE --> Car["蓝牙模块串口 → STC8 固件"]
    Car --> Return["车端应答和遥测"]
    Return --> BLE
    BLE --> Parse["拼接回传行、解析字段"]
    Frame --> Sim["手机内的虚拟小车"]
    Sim --> Parse
    Parse --> VM
    VM --> UI
```

手机使用 GATT（Generic Attribute Profile，通用属性配置文件）：在车端公开的服务中找到可以**写指令**的特征，再通过**通知或指示**收上报。应用能识别常用的 `FFF0/FFF1` 和 `FFE0/FFE1` 服务/特征组合；连上设备不等于选对通道。车端可能把一条上报拆成多段发来，应用会先积累字节，见到回车换行再解析。

| 线上数据 | 怎么读 |
| --- | --- |
| `DD 77 X Y A B C D` | 固定八字节手柄帧。`X/Y` 是 −100 到 100 的有符号值，向右、向前为正；后四项是独立的 0/1 按键值。例如 `DD 77 00 00 00 00 01 00` 表示摇杆居中、喇叭键按下。 |
| `DD 78 OP SEQ ARG 00 00 CRC` | 管理帧。操作码 `OP` 表示握手、切模式等；序号 `SEQ` 帮助匹配应答；`ARG` 是参数。最后一字节是前七字节的 CRC-8。**手柄帧没有这个校验字节。** |
| `T,1,...`、`L,1,...`、`A,...` | 分别是普通遥测、巡线遥测、管理应答。手机的发送记录、车端回包和实际车轮状态是三种不同的证据。 |

**连接实车之前，请读[协议兼容性与停车边界](docs/protocol-compatibility.md)。** 对应综合固件中，`LINE` 是巡线，`AUTO` 是自主避障，两者不是同一个模式。已启动的巡线在续期中断或蓝牙掉线后仍可能运行，包括原地找线。不要用退出应用、断开蓝牙或一个「已发送」提示代替停车。首次实车联调应架空车轮、准备车端物理停车手段，并实际确认车轮状态。虚拟小车的内置管理握手不等于完整的真车巡线会话。

## 工程与构建

应用界面采用 **Jetpack Compose**（用 Kotlin 声明界面）及 Material 3 组件；`MainViewModel` 管理界面状态和异步通信，`StateFlow` 让页面订阅状态变化；Preferences DataStore 保存本机偏好和课堂进度。核心遥控、模拟和拆帧不需要云端模型服务。

| 想了解什么 | 工程入口 |
| --- | --- |
| 应用怎样启动，需要哪些权限？ | [AndroidManifest.xml](app/src/main/AndroidManifest.xml) · [MainActivity.kt](app/src/main/java/com/example/MainActivity.kt) |
| 怎样保存协议、设置与进度？ | [AppPreferencesRepository.kt](app/src/main/java/com/example/data/AppPreferencesRepository.kt) |
| 怎样构建，哪些东西不随仓库分发？ | [构建与本地配置说明](docs/build-and-recovery.md) · [应用构建配置](app/build.gradle.kts) · [依赖版本](gradle/libs.versions.toml) |

工程版本 `1.0`（版本号 `1`），最低支持 Android API（Application Programming Interface，应用程序接口）级别 24，目标 36，编译平台 **36.1**。构建需要 JDK（Java Development Kit，Java 开发工具包）17、Gradle 9.3.1、Android Gradle Plugin（Android 构建插件）9.1.1 和 Android Build Tools（构建工具）36.0.0。仓库包含官方 Gradle Wrapper（包装器，负责调用项目指定的 Gradle 版本）。首次构建仍需取得匹配的工具及依赖，安装方法和逐条命令见构建说明。不要用降低编译平台的方式跳过检查。

## 哪些已经核对，哪些还没有

| 项目 | 当前证据 |
| --- | --- |
| 协议及测试设计 | 已按应用与车端源码对照帧格式。此前独立按字节复算了 6 个管理帧的 CRC-8，6/6 与样本一致；这不是一次无线收发测试。仓库有 [13 个普通单元测试](app/src/test/java/com/example/ExampleUnitTest.kt)、[6 个 Robolectric 本机模拟测试](app/src/test/java/com/example/ExampleRobolectricTest.kt)、[1 个设备侧测试](app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt)。这是用例数，不是通过数。 |
| 中性视觉资源 | AAPT2（Android Asset Packaging Tool 2，安卓资源打包工具）已编译主模块资源，并用 Android 35 和最小测试清单完成资源链接，两步退出码均为 0。静态核对的 9 项资源引用、13 项图标调用均有对应定义。这没有编译 Kotlin，也没有验证真实应用清单或 Android 36.1 的整套构建。 |
| 从本仓库重新构建 | 本轮未完成 Gradle 全量编译、上述测试套件或生成独立调试安装包。原始 Android 安装包不随仓库发布，不能作为本版源码成功构建的证据。 |
| 无线与车辆 | 未用本版源码验证真实蓝牙收发、巡线、方向映射或停车效果。手机内的模拟数据只说明模拟器的行为。 |

本仓库使用中性的矢量图标和启动画面，不复刻原版应用的品牌视觉；相同的版本号并不代表同一个安装包。这是个人学习作品，不是 Google 或课程品牌的官方应用。项目未声明统一开源许可；第三方依赖及工具遵循各自的许可证，见[第三方资源与授权说明](docs/third-party.md)。原始品牌视觉材料和签名密钥不随源码分发。

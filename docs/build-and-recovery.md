# 本地构建与恢复说明

适用于“蓝牙小车课堂”Kotlin 1.0 的候选公开源码版。其源自作者借助 Google AI Studio 开发的 Android 工程，不是官方课程产品。原始 ZIP、APK、签名配置、未授权原素材和原开发目录仍由作者独立保管，**无需从原 ZIP 恢复任何旧视觉文件，才能使用此源码版本**。

## 1. 本版资源与构建入口

- 原品牌图案、课程标志、原始开屏动画与来源待确认的代码图标不随此版分发。已原创中性矢量启动图标（同时满足旧系统图标和新版自适应引用）、普通中英文开屏以及 13 个非品牌线形操作图标。新开屏显示约 650 毫秒后调用原有完成回调。已有导航及业务调用未因视觉替换而改接口。
- 此版不要求第三方图片回填；图标和资源名已作静态核对，并通过独立资源编译/链接检查。不等于 Kotlin 与 Compose 的完整构建或视觉真机验收。
- 不要把作者保留的原 ZIP、原图案、原有两个视觉源码文件直接复制到受版本管理的公开开发目录；保留原版本与此版本的隔离。原图可能涉及未确认的权属。公开截图若来自原手机安装版也不代表此版中性界面的实际效果。
- 此版补齐官方 Gradle 9.3.1 Wrapper 的三份小型引导文件，并固定 Gradle 发行包 SHA-256。Wrapper 是启动 Gradle 构建工具的引导层，并不是完整 Gradle 安装包。

| 上游文件（保持原样） | SHA-256 |
| --- | --- |
| [gradlew](../gradlew) | `b2fe376b143a459ba5d0bd290dc89beed5399fc6d159cd1214bd642ea94bcf07` |
| [gradlew.bat](../gradlew.bat) | `9386e790d58b9368ca8e034536a5baa688643d51cb37bfa462503d36fd0291a6` |
| [gradle-wrapper.jar](../gradle/wrapper/gradle-wrapper.jar) | `b3a875ddc1f044746e1b1a55f645584505f4a10438c1afea9f15e92a7c42ec13` |

来源是 [Gradle v9.3.1 上游仓库](https://github.com/gradle/gradle/tree/v9.3.1)；JAR 已与[官方发布校验值](https://gradle.org/release-checksums/)一致，含 META-INF/LICENSE。原脚本版权声明、[上游 LICENSE](../gradle/wrapper/LICENSE-gradle.txt)（Apache 2.0 及其附带第三方许可文本）已保存；该版本上游根目录 NOTICE 请求返回 404，保留现有实际许可证和版权声明。该许可只涉及引入的 Gradle 工具文件，不给整个应用授予开源许可。固定发行包 SHA-256 为 `b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06`，见[版本配置](../gradle/wrapper/gradle-wrapper.properties)。

## 2. 本地课堂配置及签名

- 将根目录 [classroom.local.properties.example](../classroom.local.properties.example) 复制为同目录 `classroom.local.properties`。此文件不会入库。课堂装饰功能测试可填写自己选择的临时值（建议含大小写字母），也可留空（不能借口令新解锁）。不填写真实密码、密钥或个人设备信息。
- 此设置由构建配置读取并生成 `BuildConfig.CLASSROOM_VIP_CODE`，允许 128 位以内的 ASCII 字母、数字、下划线或连字符。口令将随 APK 分发，不可作为安全凭据。单元测试避免携带原来的字符串。
- 原 Studio 导出的签名路径、口令与绑定未随仓库提供。正常 debug 构建使用 Android 构建插件的本地调试签名，release 没有预置签名。**调试签名不是原始 APK 签名**，不能据此保证覆盖更新已安装的原版。不要仅为构建验证连接手机或签署正式 APK。

## 3. 工具链与安装边界

源码的 Android Gradle Plugin（Android 构建插件）9.1.1 使用 Gradle 9.3.1、Kotlin 2.2.10（Compose 编译插件）和 JDK 17（Java 开发工具包）。源码 Java 兼容级别 11，不等于 Gradle 运行时 JDK 版本。保持 compileSdk 36.1、targetSdk 36、minSdk 24，不降级 SDK 取巧。

| 必要官方包 | 已核实下载字节数 |
| --- | ---: |
| Android SDK Platform 36.1 r1 | 66,270,841 |
| Android SDK Build Tools 36.0.0（Windows） | 58,699,878 |
| Gradle 9.3.1 二进制发行包 | 137,037,885 |
| 合计（仅以上三个包） | 262,008,604 |

来源：[AGP 9.1.1 官方兼容性表](https://developer.android.com/build/releases/agp-9-1-0-release-notes)、[API 36.1 官方设置说明](https://developer.android.com/about/versions/16/qpr2/setup-sdk)、[Google 包索引](https://dl.google.com/android/repository/repository2-3.xml)。Gradle 发行包由 Wrapper 按固定摘要下载，独立的完整 Gradle 发行包也可从官方取得。

以上约 262 MB 尚不包含首次解析 Google Maven、Maven Central、Gradle Plugin Portal 所需的 AGP、Kotlin、AndroidX/Compose 等依赖及 Robolectric 测试镜像等额外缓存，不能视为总下载量。解压与构建缓存应预留至少数 GB 空间（建议先检查约 4 GB 或更多可用空间，是规划建议而非实测完整安装体积）。无需完整 Android Studio、NDK、模拟器或设备调试工具才能运行主机单测及构建 debug APK。SDK 36.1 和 Build Tools 36.0.0 应与已有 SDK 35 并存；构建环境及下载必须建立在自己接受适用许可并获安装授权的前提下，不修改其他项目的开发环境。

## 4. Windows 构建操作

在项目根目录执行，根据实际安装位置建立未跟踪的 `local.properties`，例如 `sdk.dir=C:/your-sdk`。以下是具备并允许准备完整工具链后的示例；**本轮未执行这些 Gradle 命令**。使用 Wrapper 第一次启动时会下载发行包和必要依赖，若尚未获许可或授权，请勿启动。

核查 Gradle 版本与 JDK：

```powershell
.\gradlew.bat --version
```

运行已有主机单元及 Robolectric 测试（如需课堂口令测试，先设置自己的本地临时值）：

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

构建本地调试 APK，而不安装到手机：

```powershell
.\gradlew.bat :app:assembleDebug
```

预期产物路径为 `app/build/outputs/apk/debug/`。若当前 SDK 或网络依赖未齐，不能由命令本身推定编译成功。现有设备仪器测试另需获准的设备或模拟器。原始导出的 APK、重新构建产生的 APK、手机上已经安装的 APK 是不同证据。

## 5. 本轮验证范围

| 项目 | 实际结果 |
| --- | --- |
| 工具链 | 已有 JDK 17.0.7 可运行，SDK 仅 API 35 和 Build Tools 35.0.0；没有本地 Gradle 9.3.1 发行包。本轮补齐经过校验的 Wrapper，引导层已存在，但没有未经授权下载工具。 |
| 中性资源 | 独立临时副本使用现有 AAPT2 35.0.0 对候选资源编译及最小资源测试清单链接，退出码均为 0；这是旧工具的资源检查，非降级项目 SDK、非完整 APK 构建。 |
| 独立应用构建 | BLOCKED（环境缺失）。尚未生成此次中性源码版的 APK，没有 Kotlin/Compose 编译结果。 |
| 原始 APK | 本地原包 12,028,541 B；包名 `com.aistudio.blecarclassroom.hmrcxk`、版本 1.0（1）、最低 API 24，目标 API 36。使用原有 aapt2 和 apksigner 校验，两个工具退出码均为 0，原包 v2 签名有效。它不能证明此源码候选可以独立编译。 |
| 自动化与设备 | 源中 13 个普通单测、6 个 Robolectric 测试、1 个仪器测试是标注计数。本次未运行；未在实物小车上检验通信和停车。 |

依赖库通过构建配置声明，未打包完整 SDK/Gradle 发行包、原始 APK、签名密钥及私人媒体。候选资源属于此次中性替换成果；后续正式构建、独立验收及硬件风险仍需如实记录。

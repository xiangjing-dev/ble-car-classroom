# 本地恢复与构建说明

适用于“蓝牙小车课堂”Kotlin 1.0。以下是从干净克隆恢复**本地开发副本**的步骤，不是已完成编译的证明。原始 ZIP、其中的 APK、原始签名配置及业务文件在所有者本地保留。请勿把文件逐项恢复到工作树误当作已获授权上传。

## 1. 恢复本机可使用的原始资源

从自己保留且有权使用的原始导出 ZIP，将下列文件按**原相对路径**放回本机开发副本；所列项目已在归档的 [.gitignore](../.gitignore) 排除。一项一项恢复，不要整体覆盖仓库中的安全构建配置。

| 原相对路径 | 数量 | 用途及不能省略的原因 |
| --- | ---: | --- |
| `app/src/main/res/drawable-nodpi/ic_launcher_horse.png`、`logo_light.png`、`logo_dark.png`（这三份文件均在同一目录） | 3 | 原图标及品牌启动图。前景 XML 和原开屏代码按资源名取图。 |
| `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`、各目录的 `ic_launcher_round.png` | 10 | 五种像素密度的原启动图标；恢复真实界面请保留完整组。 |
| `app/src/main/java/com/example/ui/SplashScreen.kt` | 1 | 使用上述标识的特定启动动画；操作时间、裁切和显示效果与素材相关，权属待确认。 |
| `app/src/main/java/com/example/ui/icons/AppIcons.kt` | 1 | 代码形式的矢量图形；包含多种轮廓，自述不能证明每一项都能再分发。其他模块引用此对象，缺失时 Kotlin 编译也会失败。 |

这 15 份文件是本地恢复项，**不是以后可以直接上传的清单**。保留在仓库中的启动 XML 只定义资源引用或纯色，无原图的二进制内容。其余 5 张 PNG 位于 `public/assets/aistudio/`，连同目录里的 6 份历史文档不参与 Gradle 应用构建。原始 APK、Studio 元数据、带云端协作链接的模板说明以及通用云端密钥示例也不需要从 ZIP 恢复才能开发。没有添加空壳界面或自作主张更换图标。

## 2. 本地课堂口令与签名

- 将根目录 [classroom.local.properties.example](../classroom.local.properties.example) 复制为同目录 `classroom.local.properties`，文件内的 `classroom.vipCode` 是**本机**选项。可留空（不能新解锁）。单元测试可使用自己选的临时值，建议含大小写字母。不要填写账户密码、API 密钥或签名密码。
- 如果需要重现原有装饰功能的口令，**仅在本地**打开原 ZIP 中 `app/src/main/java/com/example/vip/VipScreen.kt`，找到 `attemptUnlock()` 原来的字符串比较，填写自己的本机配置。不要截图、发送或提交此值。匹配依旧去除输入首尾空格、忽略大小写；已存储的勋章、设置与解锁数据逻辑未改动。相应 Robolectric 测试使用同一个本机值的大小写变体和外侧空格，而不是携带原文。
- 构建配置只读取这个明确命名的属性，生成调试所需的 `BuildConfig.CLASSROOM_VIP_CODE`。本地自定义值限 128 位以内的字母、数字、下划线或连字符，足以容纳原值。它会随 APK 分发，**不是安全边界**。
- 仓库配置去掉了 Studio 导出特有的签名路径、口令及绑定；不再读取通用 `.env` 为该应用注入任意字段。正常 debug 构建走 Android 构建插件的本地调试签名；release 没有预置签名。**调试签名不是原始 APK 签名**，不能据此承诺原地升级。无需真实发布密钥或手机，不要为了测试覆盖手机中已装应用。

## 3. 恢复工具链

1. 使用 JDK 17（Java 开发工具包）。SDK（Android 软件开发工具包）需要 `platforms;android-36.1` 和 `build-tools;36.0.0`；保留既有 API 35 给其他工程。安装只在获得授权后进行，使用 Android 官方工具和来源。可在未跟踪的该项目 `local.properties` 设置 `sdk.dir`，不需要改变全局 PATH。
2. [Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties)指定 Gradle 9.3.1。原始导出只有这份属性文件，没有 `gradlew`、`gradlew.bat` 和 `gradle-wrapper.jar`，所以不应直接让读者运行 `.\gradlew.bat`。可从 Gradle 官方获得并校验同版本发行包后，在本机使用其中的 `bin/gradle.bat`。不需要安装完整 Android Studio。
3. 首次解析 Gradle 插件和 Maven 依赖通常还需要 Google Maven、Maven Central 和 Gradle Plugin Portal 的缓存或网络；配置了 Robolectric 的测试运行时还可能需要测试镜像依赖。缓存不随仓库归档。源码为设备测试保留了入口，本次不要求安装或运行到手机。
4. 构建只应在有权使用的完整本地副本中进行。以下命令均在同一个 PowerShell 窗口的项目根目录执行；示例先记录实际的 Gradle 可执行文件路径，不设置系统变量。

```powershell
$Gradle = Read-Host '输入本机 Gradle 9.3.1 的 bin\gradle.bat 完整路径'
```

核查版本与 JDK：

```powershell
& $Gradle --version
```

运行源内 JVM/Robolectric 测试（配置课堂临时值；测试结果以本次执行为准）：

```powershell
& $Gradle :app:testDebugUnitTest
```

构建本地调试 APK（不安装到手机）：

```powershell
& $Gradle :app:assembleDebug
```

正常的单模块 debug 产物位于 `app/build/outputs/apk/debug/`，这里只给出预期目录，**本次没有生成该产物**。已有原始 APK 是另一个物证；手机自述安装又是第三类物证，三者不能互相替代。

## 4. 本次实际验证

| 项目 | 结果 |
| --- | --- |
| 已有工具 | JDK 17.0.7、Platform 35 和 Build Tools 35.0.0 可用；没有为了归档降级项目要求。 |
| 构建入口 | 项目缺 Wrapper 启动文件，本机缺相应 Gradle 和 SDK；启动尝试在调用 Gradle 前失败，未进入编译环节，不能判断 Kotlin 是否编译通过。 |
| 原始 APK | 本地包 12,028,541 字节；包名 `com.aistudio.blecarclassroom.hmrcxk`，版本 1.0（1），最低 API 24、目标 API 36；原包 v2 签名验证通过。未取得或使用私钥。 |
| 自动化及设备 | 20 个有 `@Test` 标注的方法为静态计数，13 普通单元、6 个 Robolectric、1 个设备测试，本轮未执行。未验真实手机安装版本、蓝牙传输与车辆运动。 |

源码用依赖坐标声明第三方软件，不打包上游的库、工具或许可不明的视觉材料。此次仓库没有统一开源许可；得到图片和写明功能名称，不等于取得该品牌标识的传播许可。

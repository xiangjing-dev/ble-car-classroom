# 第三方依赖、样板与素材说明

本文说明本仓库的源码展示和构建所涉及的上游材料。**没有为本项目整体授予开源许可证。** 各第三方软件仍适用其自身许可；品牌名称或标识不因软件许可而取得授权。

## 实际随源码归档的第三方构建文件

- `gradlew`、`gradlew.bat` 与 `gradle/wrapper/gradle-wrapper.jar` 来自 [Gradle 官方 v9.3.1 源码标签](https://github.com/gradle/gradle/tree/v9.3.1)，原脚本版权声明未改动。
- 随附[该版本的官方许可证原文](../gradle/wrapper/LICENSE-gradle.txt)（Apache-2.0 及上游随附的其他组件许可说明），并保留 JAR 中的许可证文件。此许可证适用于原 Gradle 材料，不是本项目的统一许可。
- Wrapper JAR 的 SHA-256 已与 Gradle 官方版本校验值核对；发行包的 SHA-256 写入 Wrapper 配置。Wrapper 用于未来获得对应工具链，仓库不包含 Gradle 发行包。

## Android 工程样板与配置

初始工程由 Google AI Studio 导出，包含常见的 Android 工程样板，例如示例设备测试、备份规则、ProGuard 规则和构建注释等。未将 Android SDK 源码、平台或工具链打包到仓库。Android SDK 示例代码与一般官方技术文档的许可请见 [Android Developers 内容许可](https://developer.android.com/license)；与相应 Apache-2.0 材料一并提供[官方 Apache-2.0 许可证文本](licenses/Apache-2.0.txt)。

样板文件没有追溯到确切的 Android Studio 模板版本，因此此处不声称每个导出文件都是某一版上游的逐字节副本；原始通用样板说明保留，品牌素材另行隔离。

## 构建系统声明的外部依赖

以下系已核实的上游许可证和出处。仓库仅声明 Maven/Gradle 依赖，依赖库及其传递依赖由构建工具单独解析，不等于已经随仓库再分发这些二进制，也不等于对未来 APK（Android 安装包）的全部传递依赖完成许可检查。

| 依赖或工具 | 主要上游许可及依据 |
| --- | --- |
| AndroidX（含 Jetpack Compose、Material 3、DataStore、Lifecycle、Activity、测试库） | [AndroidX 官方 Apache-2.0](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/LICENSE.txt) |
| Android Gradle Plugin 9.1.1 | [该发布版本的 Google Maven POM](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.1.1/gradle-9.1.1.pom) 声明 Apache-2.0 |
| Kotlin 2.2.10 | [官方版本许可](https://github.com/JetBrains/kotlin/blob/v2.2.10/license/LICENSE.txt)（Apache-2.0） |
| Kotlin Coroutines 1.10.2（协程） | [官方版本许可](https://github.com/Kotlin/kotlinx.coroutines/blob/1.10.2/LICENSE.txt)（Apache-2.0） |
| KSP（Kotlin Symbol Processing，符号处理） | [官方项目许可](https://github.com/google/ksp/blob/main/LICENSE)（Apache-2.0） |
| Gradle 及 Foojay Toolchains | [Gradle v9.3.1 许可](https://github.com/gradle/gradle/blob/v9.3.1/LICENSE)、[Foojay 工具链解析插件许可](https://github.com/gradle/foojay-toolchains/blob/main/LICENSE) |
| Google Services 构建插件 4.5.0 | [Google Maven POM](https://dl.google.com/dl/android/maven2/com/google/gms/google-services/4.5.0/google-services-4.5.0.pom)，Apache-2.0 |
| JUnit 4.13.2 | [该版本官方 EPL-1.0 许可](https://github.com/junit-team/junit4/blob/r4.13.2/LICENSE-junit.txt) |
| Robolectric 4.16.1 | [该版本官方许可](https://github.com/robolectric/robolectric/blob/robolectric-4.16.1/LICENSE)，主要 MIT，指定部分 Apache-2.0 |

真实依赖是否启用由 `app/build.gradle.kts` 等实际 Gradle 文件决定，版本目录中注释和未使用条目不代表已编译、已打包的运行依赖。后续如果发布 APK，需基于实际依赖解析结果重新核对各组件版权和通知义务。

## 视觉、字体和声音

- 原始启动标识、动画、App 图标、原矢量图标库和 AI Studio 历史附件等保留在作者本地原始 ZIP，不纳入当前公开源码候选。当前启动、图标和几何手柄使用中性程序化图形；旧的 `horse` 设置键仍可读，显示为六边形，未改动控制协议。
- 应用使用 Android/Compose 默认字体族，不随仓库分发本机字体。手机喇叭采用代码生成短促音或固定频率音调，没有外部音频样本文件。
- 对课程和标准小车协议的兼容性引用仅描述技术背景；不代表课程授权、品牌认可或学校官方产品。作者借助 Google AI Studio 进行开发，Google AI Studio 的[生成内容相关条款](https://ai.google.dev/gemini-api/terms)不构成第三方素材或课程内容的自动授权。

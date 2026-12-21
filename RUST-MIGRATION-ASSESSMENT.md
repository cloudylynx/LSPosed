# Rust 迁移可行性评估

**评估日期：** 2026-12-21  
**范围：** 在 UI 和现有功能必须完全一致的前提下，评估把 LSPosed NEXT Android 管理器迁移到 Rust 的可行性。本文件是调研报告，不包含迁移实现。

## 结论

若“整个项目迁移到 Rust”要求 Compose UI、Android 系统集成、设置行为和安装管理功能全部一致，结论是：**不能把整个 Android 应用改成 Rust，同时保留当前 Jetpack Compose UI；不建议以此为目标投入迁移。** Jetpack Compose 的界面代码由 Kotlin 编写，Android Activity、Service、Binder、SharedPreferences 等框架入口也需要 Android JVM 层承接。Rust 可以通过 Android NDK 编译成 native 库并由 JNI 调用，但这属于 Kotlin/Java Android 外壳加 Rust native 模块的混合应用，不是整个项目迁移到 Rust。

如果目标缩小为“把部分纯计算或解析代码移入 Rust”，技术上可行；不过当前没有证据表明这样能改善本项目的主要问题，JNI 边界、构建、调试和多 ABI 发布会带来持续成本。建议先保持 Kotlin/Compose 主体，只在有明确性能、安全或代码复用需求时评估单个 native 模块。

## 对当前项目的核查

本地仓库可直接验证以下事实：

- `app/build.gradle.kts` 启用了 Compose、AIDL 和 Kotlin Parcelize，并依赖 AndroidX Activity Compose、Lifecycle Compose、Compose UI/Material 3 以及 Miuix Compose UI。
- `app/src/main/java/com/sukisu/nova/ui/MainActivity.kt` 是 `ComponentActivity`，通过 `setContent` 建立 Compose 应用界面；导航图直接装载各 Compose 页面。
- 页面状态由 Kotlin `ViewModel`、`StateFlow` 和 Kotlin 协程维护；例如 `SettingsViewModel` 将 repository 数据投影为 Compose 页面状态。
- `SettingsRepositoryImpl.kt`、`MainActivityViewModel.kt`、`AccountRepository.kt` 等代码使用 Android `SharedPreferences`。
- 工程包含 Android `BroadcastReceiver`、Android `IBinder`/ServiceConnection 交互、AIDL 接口、Activity Result API、文件选择器和 Android 系统服务调用。这些都处于 Android framework 边界。
- `app/build.gradle.kts` 已包含 CMake/native 构建配置和 JNI ABI 配置。这能证明项目已有 native 构建通道，但不代表 Kotlin Compose 或 Android framework 逻辑能由 Rust 直接替代。

这些仓库证据来自本次读取的 Gradle 配置与源码，不是迁移成功率或工作量的实测数据。

## Rust 在 Android 上适合承担的部分

Android NDK 支持构建 native 代码，Rust 编译器也列出了 Android target。常见接入方式是把 Rust 编译成 Android ABI 对应的共享库，再由 Kotlin/Java 通过 JNI 调用。适合考虑的边界包括：

- 与 Android framework 无关的计算密集逻辑；
- 可独立测试的二进制格式、归档或文本解析；
- 有明确跨平台复用需求的算法实现；
- 需要由 Rust 类型和内存安全模型约束的 native 组件。

Rust 函数不能直接成为 Compose composable，也不能独立替代 Android 的 Activity 生命周期、系统权限流程、Intent、Service、Binder 或 Android UI 控件。Rust native 库可以经 JNI 请求 Kotlin/Java 层执行这些 API；框架交互仍然经过 JVM Android 层。

## 在 UI 与功能完全一致约束下不能整体重写的部分

1. **Compose UI。** 当前界面是 Kotlin Compose 页面和 Composable 组件。保留 Compose 的前提下，这些页面必须继续由 Kotlin Compose 编译器处理。用 Rust 重写 UI 意味着更换界面技术，也就无法据此承诺布局、交互、无障碍语义和系统行为完全一致。
2. **Android 应用入口和生命周期。** `MainActivity`、其他 Activity、Receiver、权限与 Activity Result 流程需要 JVM Android 组件作为入口。Rust 可被这些入口调用，不能单独注册成与当前相同的 Android 应用框架组件实现。
3. **Binder/AIDL 与系统服务适配。** 即使核心计算改为 Rust，Binder 连接、Parcelable/AIDL 边界和 Android 对象管理仍需要 Kotlin/Java glue code。
4. **Compose 状态与交互。** 页面状态、Flow 收集、生命周期感知、导航、弹窗和系统返回手势目前整合在 Compose 与 AndroidX API 中。将其留在 Kotlin 才能维持现有调用链与界面实现。
5. **Android 持久化和文件选择流程。** SharedPreferences、Content URI、Storage Access Framework、Activity Result 等均需由 Android framework 层访问。

因此，严格按约束划分，Rust 不能接管项目中最显眼的 UI，也不能取代应用的 Android framework 外壳。若把上述部分留在 Kotlin，迁移后的 Kotlin 仍是应用主体。

## 可行的混合方案

维持 Kotlin Android 应用、Compose 页面、ViewModel、repository 和框架适配。仅在找到具体收益后，将一个低耦合模块移入 Rust：

1. 先为候选逻辑定义与 Android 无关的输入/输出接口，并确认现有逻辑确实有性能或安全需求。
2. 以 Rust `cdylib` 构建每个要发布的 Android ABI；由 Kotlin JNI wrapper 负责生命周期、错误转换和数据传输。
3. Kotlin 继续负责 UI、权限、文件 URI、Binder、SharedPreferences、导航及 Android 系统 API。
4. 对 Kotlin 和 Rust 两侧分别测试，并验证 JNI 边界、ABI 打包、崩溃诊断和版本兼容。

此方案是**在 Kotlin 项目中增加 Rust native 子模块**。它可称为部分 native 化或混合实现，不应称为整个项目迁移到 Rust。

## 工作量与风险

下面是基于本地工程边界的粗略工程判断，不是对完整迁移的报价，也不是试验测量：

| 方案 | 粗略工作量 | 主要风险 |
| --- | --- | --- |
| 保留 Compose/Kotlin，仅把一个已选定的纯逻辑模块 Rust 化 | 约 2–6 周，取决于模块大小、现有测试和数据边界 | JNI 错误处理、ABI/NDK/Gradle 集成、调试复杂度；可能没有可见收益 |
| 逐步把多个业务逻辑模块移入 Rust，同时保留 Compose 和 Android 外壳 | 数月级，需按模块盘点后估算 | Kotlin/Rust 双语言维护、跨语言数据复制、重复模型、发布矩阵和故障定位成本 |
| 以“全 Rust 且 UI/功能完全一致”为目标 | 在既定约束下不可完成 | Compose 页面和 Android framework 入口仍必须保留 Kotlin/Java；改用其他 UI 技术又违反一致性约束 |

ABI 覆盖还会增加构建与发布工作。本项目当前 Gradle 配置列出 `arm64-v8a`、`armeabi-v7a`、`x86_64` 和 `riscv64`；若新增 Rust native 库，需确认其工具链、目标支持和依赖在每个实际发布 ABI 上都可用。不要只因一个 Rust 模块能在单一模拟器运行，就推断所有目标 ABI 已可发布。

## 官方参考资料

- Android Developers — Jetpack Compose：<https://developer.android.com/develop/ui/compose>
- Android Developers — Android NDK：<https://developer.android.com/ndk>
- Android Developers — JNI tips：<https://developer.android.com/training/articles/perf-jni>
- Rust Reference — Android target platforms：<https://doc.rust-lang.org/rustc/platform-support/android.html>

本次运行环境访问 Android Developers 与上游源码站点时出现 DNS 解析失败或请求超时，因此没有把网页内容下载结果伪装成已核验输出。以上链接是供复核的官方文档入口；关于本项目采用的 API、语言与模块边界的判断均对应本地源码和 Gradle 配置。Rust/Compose 的适配结论基于 Compose composable 由 Kotlin 编译器处理、Rust Android 通过 native target/JNI 集成这一工具链边界；官方文档页面内容应在网络可用时再次核对。

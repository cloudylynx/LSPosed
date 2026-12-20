# LSPosed NEXT

> **一个以「更好的 UI + 更多功能」为目标的 LSPosed 管理器分支。**
> 永久免费、开源（MIT）、禁止倒卖。

LSPosed NEXT 不是「换皮版」，而是一个**独立演进的 LSPosed 管理器分支**：
以 LSPosed 框架的数据与生态为内核，重新设计管理器界面与交互，并持续加入原版没有的功能。

## 为什么要做这个分支

- **更好的 UI**：原版管理器界面比较朴素。本项目把 SukiSU Nova 那套成熟的 Compose + Miuix 设计体系
  （动态配色、悬浮玻璃底栏、主题/外观设置、自定义背景、字体/图标/文本自定义）带进 LSPosed 管理器，
  并针对 LSPosed 的语义重做了页面结构（概览 / 模块 / 仓库 / 设置）。
- **更多功能**：尽情期待，后续持续加入。
- **尊重原作**：LSPosed 框架本体、模块机制、仓库生态完全不变；本项目只替换管理器，不修改框架行为。

## 与 LSPosed 上游的关系

LSPosed 官方仓库 `LSPosed/LSPosed` 目前只保留 `docs` 与 `archive/master` 两个分支，
管理器源码已不再公开（截至 2026-12-20，`app/` 目录返回 404），因此**无法从官方仓库直接 fork 出可编译的分支**。
社区仍在维护可编译的 fork（例如 `rogerwwx/LSPosed-Irena`，GPL-3.0，dev 分支活跃）。

本项目选择在**公开可编译的 SukiSU Nova manager 源码**基础上，把后端数据层替换为 LSPosed 的实现，
作为「LSPosed 管理器分支」独立演进。等价于一个**从上游 fork 后重写 UI 与数据层**的分支，
只是由于上游源码不公开，无法建立 GitHub 的 fork 关系（因此这里不冒充官方 fork）。

如果希望把它变成严格意义上的 GitHub fork：等上游重新公开源码，或改用活跃 fork（如 LSPosed-Irena）作为 base 再合并本项目的 UI 层即可。

## 当前功能

- **概览**：LSPosed 激活状态、API 级别、框架版本、模块数量（通过 root 读取 `/data/adb/lspd`）
- **模块**：已安装模块列表（数据源对接 LSPosed 配置）
- **仓库**：在线模块仓库
- **设置**：外观/主题系统（更多功能尽情期待）
- **启动页 / 关于页**：九鱼头像、By Sandrone、MIT 声明

## 技术栈

Kotlin + Jetpack Compose + Miuix + Material3，545 个 Kotlin 源文件、30 个页面模块、1 个 AIDL 接口。

## 构建

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export GRADLE_USER_HOME=$PWD/.gradle-home
export TMPDIR=$PWD/.gradle-home
./gradlew :app:assembleDebug
```

需要 Android SDK 37 + NDK 30.0.16248370 + JDK 21。
注意：全局 `~/.gradle` 的 JVM 堆只有 1.5G，Kotlin 编译会 OOM，必须用独立 `.gradle-home`（本项目已配 2G 堆）。

## 授权与致谢

- 本项目：**MIT License**（永久免费，禁止倒卖）
- LSPosed 框架与其贡献者
- SukiSU Nova 团队（UI 基础）
- 九鱼头像：Sandrone

本项目与 LSPosed / SukiSU 官方无隶属关系，仅作个人学习与社区分支探索。

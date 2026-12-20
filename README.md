# LSPosed next

一个换了 SukiSU Nova UI 皮的 LSPosed 管理器。

## 说明
- **UI**：完整移植 SukiSU Nova manager 的界面（Miuix 卡片、悬浮玻璃底栏、主题/外观页）
- **内容**：LSPosed 框架数据，通过 root 读取 `/data/adb/lspd`（props.txt + modules_config.db）
- **图标**：九鱼（By Sandrone）
- **署名**：By Sandrone
- **授权**：MIT License —— 永久免费，禁止倒卖

## 页面
- 概览：LSPosed 激活状态 / API / 框架版本 / 模块数
- 模块：已安装 Xposed 模块
- 仓库：模块仓库（在线）
- 设置：SukiSU 全套主题/外观设置

## 构建
```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export GRADLE_USER_HOME=$PWD/.gradle-home
export TMPDIR=$PWD/.gradle-home
./gradlew :app:assembleDebug
```
注意：全局 ~/.gradle 的 JVM 堆只有 1.5G，Kotlin 编译会 OOM，必须用独立 .gradle-home（已配 2G 堆）。
需要 Android SDK 37 + NDK 30.0.16248370 + JDK 21。

## 致谢
- LSPosed 团队
- SukiSU Nova 团队（UI）
- 九鱼头像：Sandrone

本项目与 LSPosed / SukiSU 官方无关，仅作个人学习/自用。

# Structured Barebone CMP Project

该模板是一个基于 Kotlin Multiplatform 与 Compose 的应用，提供 Android、iOS 与 desktop 入口。

**Web：** 本仓库不包含 Web 客户端。请从独立的 React 基础项目 `BaseReactFrontendProject` 开始；
两者只共享 API 契约，不共享 UI 或 data 层代码。

## 快速开始

```bash
gradlew.bat :androidApp:assembleDebug
gradlew.bat :desktopApp:run
```

请使用 JDK 17+。

Operations Workspace 演示仅使用本地 fixture 数据。基础项目是 single-tenant；如需
multi-tenant，显式接入 `:packages:tenant`。请先阅读 [tenant 架构](../tenant-architecture.md)
和 [API 契约](../../contracts/README.md)。演示界面可在英语和土耳其语之间切换，所选语言保存在设备上
（见架构决策中的本地化部分）。

# Structured Barebone CMP Project

该模板是一个基于 Kotlin Multiplatform 与 Compose 的应用，提供 Android、iOS 与 desktop 入口。

**Web：** 本仓库不包含 Web 客户端。请从独立的 React 基础项目 `BaseReactFrontendProject` 开始；
两者只共享 API 契约，不共享 UI 或 data 层代码。

> **iOS 尚未验证。** iOS 代码可以编译，但应用从未在模拟器或设备上构建或运行过。`.github/workflows/ci.yml`
> 中的 `ios` 任务会在 Mac 上完成这项工作；在该任务至少通过一次之前，请将 iOS 视为未经测试，通过后再删除此警告。
> 如需关闭该任务（macOS 分钟数费用更高），请将仓库变量 `IOS_CI` 设为 `false`。

## 平台

| 平台 | 安装包 | 登录令牌的存储位置 |
| --- | --- | --- |
| Android | APK 与 AAB | 加密文件，密钥位于 Android Keystore |
| Windows 桌面 | MSI（唯一的桌面安装包） | 由 Windows 加密的文件（DPAPI） |
| macOS 与 Linux 桌面 | 无；仅通过 Gradle 运行，用于开发，未经测试 | 仅所有者可读的**未加密**文件 |
| iOS | 发布流程中没有；尚未验证 | Keychain |

面向 macOS 或 Linux 用户的产品需要先提供自己的安装包和加密的令牌存储，参见
[data 指南](../../data/README.md)和[桌面指南](../../desktopApp/README.md)。

## 新建产品

```bash
scripts\setup.cmd new          # Windows：逐项提问，写入新文件夹
scripts/setup.sh new           # Linux、macOS
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

需要 git 和 JDK 17+。同一工具还可安装、移除和新建模块，参见[指南](../../tools/setup/README.md)。

## 快速开始

```bash
gradlew.bat :androidApp:assembleDebug
gradlew.bat :desktopApp:run
```

请使用 JDK 17+。

Operations Workspace 演示仅使用本地 fixture 数据。所有示例都在一个模块中：
[`packages/sample`](../../packages/sample/README.md)，其中说明了如何移除；没有它，应用和测试仍可正常运行。基础项目是 single-tenant；如需
multi-tenant，显式接入 `:packages:tenant`。请先阅读 [tenant 架构](../tenant-architecture.md)
和 [API 契约](../../contracts/README.md)。演示界面可在英语和土耳其语之间切换，所选语言保存在设备上
（见架构决策中的本地化部分）。

| 决策 | 默认 | 更改前请阅读 |
| --- | --- | --- |
| 注册、密码和会话 | 可选包 `:packages:account`，默认未安装 | [account 包指南](../../packages/account/README.md) |
| 用设备密钥代替账户登录 | 可选包 `:packages:device`，默认未安装；不能与 account 包同时使用 | [device 包指南](../../packages/device/README.md) |
| 服务器图片 | 可选包 `:packages:images`，默认未安装 | [images 包](../../packages/images/README.md) |

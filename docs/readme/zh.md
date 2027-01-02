<p align="center">
  <img src="../../docs/images/logo.svg" alt="CMP 标志" width="336">
</p>

<h1 align="center">Structured Barebone CMP</h1>

<p align="center">使用 Kotlin Multiplatform 与 Compose 开发 Android、iOS 和 Windows 应用的起点。</p>

<p align="center"><a href="#快速安装">快速安装</a> · <a href="#运行">运行</a> · <a href="#已经具备的内容">已经具备的内容</a> · <a href="#开发">开发</a> · <a href="#文档">文档</a></p>

<p align="center"><a href="../../README.md">English</a> · <a href="tr.md">Türkçe</a> · <a href="ru.md">Русский</a> · <b>中文</b></p>

一套代码支持三个平台，登录、导航、主题、语言和测试均已就绪。可以保持精简，也可以用模块加入账户、图片或多组织支持。

本仓库没有 Web 客户端。独立的 React 基础项目（`BaseReactFrontendProject`）与本模板共享 API 契约，而不共享代码。

## 快速安装

需要 [git](https://git-scm.com/downloads) 和 [JDK 17 或更高版本](https://adoptium.net/)；构建应用还需要
[Android SDK](https://developer.android.com/studio)。

```bash
git clone https://github.com/RidvanGNC/StructuredBareboneCmpProject.git
cd StructuredBareboneCmpProject
```

然后打开菜单。首次启动需要一两分钟。

<table align="center">
  <tr><th align="left">系统</th><th align="left">如何打开菜单</th></tr>
  <tr><td>Windows</td><td>双击 <code>scripts\setup.cmd</code>，或在终端中运行： <code>.\scripts\setup.cmd</code></td></tr>
  <tr><td>macOS, Linux</td><td><code>scripts/setup.sh</code></td></tr>
</table>

<kbd>↑</kbd> <kbd>↓</kbd> 选择，<kbd>Space</kbd> 勾选，<kbd>Enter</kbd> 继续，<kbd>Esc</kbd> 返回。不确定时按 <kbd>Enter</kbd> 即可：推荐的答案已经选好。菜单为英文。

<p align="center">
  <img src="../../docs/images/setup-menu.png" alt="终端中的安装菜单：已回答的问题和可选模块的选择" width="720">
</p>

菜单会把您的应用写入新文件夹，并带有自己的名称、标识和 git 仓库。当前文件夹不会有任何改变，新文件夹中也不会留下模板的名称。

<details>
<summary>不使用菜单：一条命令</summary>

```bash
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

`--yes` 不提任何问题；未写的选项使用默认值。在 Windows 上请写 `scripts\setup.cmd`。

| 选项 | 含义 |
| --- | --- |
| `--platforms android,desktop,ios` | 包含哪些应用；默认全部 |
| `--backend https://api.example.com` | 后端地址；默认无 |
| `--accounts auto\|none\|optional\|required` | 登录；默认有后端时必须登录，无后端时关闭 |
| `--language system\|en\|tr` | 首选语言；默认使用设备语言 |
| `--packages account,images,tenant` | 可选模块；默认不选 |
| `--no-sample`, `--no-maintenance`, `--no-git` | 不包含示例页面、每周更新或 git 仓库 |
| `--dry-run` | 只显示将要做什么，不写入任何内容 |
| `--plain` | 不使用菜单，逐行提问（也适合屏幕阅读器） |

全部选项：[安装工具](../../tools/setup/README.md)。

</details>

## 运行

这些命令在本文件夹和您创建的应用中都可以使用。在 PowerShell 中请用 `.\gradlew` 代替 `./gradlew`。

```bash
./gradlew :desktopApp:run              # 桌面窗口
./gradlew :androidApp:installDebug     # Android 设备或模拟器
./gradlew generateIosConfig            # iOS，需要 Mac；然后打开 iosApp/iosApp.xcodeproj
```

没有后端地址时，应用显示示例数据。此时它不会让真实用户登录，也不会授予任何权限。

| 平台 | 安装包 | 状态 |
| --- | --- | --- |
| Android | APK、AAB | 已构建并测试 |
| Windows | MSI | 已构建并测试；安装包本身尚未试装 |
| iOS | 暂无 | 共享代码可以编译；**应用本身未在此测试**，见下文 |
| macOS、Linux | 无 | 仅用于开发；登录令牌在其上**未加密**存储 |

> [!IMPORTANT]
> **本仓库不测试 iOS。** 在依赖 iOS 版本之前，请在您自己的环境中构建应用并运行测试：使用装有 Xcode 的 Mac，或在您自己的 GitHub 仓库中进行，
> 那里 [ci.yml](../../.github/workflows/ci.yml) 的 `ios` 任务会完成这两项工作。

## 已经具备的内容

- **应用外壳。** 适配手机和宽窗口的导航、浅色与深色主题、英语和土耳其语文本。
- **登录。** 邮箱和密码、自动续期的会话，以及由 Android、Windows 或 iOS 加密的令牌。
- **后端。** 按 OpenAPI 契约编写的客户端，支持重试、清晰的错误和过期版本检查。
- **由测试保证的规则。** 遗漏的注册、写死的颜色和文本由测试发现，而不是靠代码评审。
- **发布。** 工作流以草稿形式生成 Android 文件（添加您的密钥后即会签名）和未签名的 Windows 安装包。它是供您自己的仓库使用的模板，未在此运行过。
- **更新。** 在 Windows 上，`scripts\maintenance.cmd run` 会准备一个经过测试的提交，包含新的库版本，并且不会推送。它由您启动，例如每周一次；需要 Docker、act 和 Claude Code。

可选模块，只有选择后才会进入应用：

| 模块 | 增加的内容 |
| --- | --- |
| [`account`](../../packages/account/README.md) | 注册、重置和修改密码、会话、删除账户 |
| [`device`](../../packages/device/README.md) | 使用已配对设备的密钥登录；替代 `account` |
| [`images`](../../packages/images/README.md) | 来自服务器的图片，带缓存 |
| [`tenant`](../../packages/tenant/README.md) | 多个组织，各自拥有自己的功能 |
| [`sample`](../../packages/sample/README.md) | 示例页面；唯一默认安装的模块 |

## 开发

```bash
./gradlew jvmTest test                                    # 测试
./gradlew -q :tools:ci:run --args="local"                 # 在本机运行 CI 的主要任务；需要 Docker 和 act
```

提交之前，请运行 [ci.yml](../../.github/workflows/ci.yml) 中的任务。新建带文本和测试的页面：
`scripts/setup.sh feature new <名称>`。

## 文档

| 主题 | 文档 |
| --- | --- |
| 决策及其理由 | [docs/architecture-decisions.md](../../docs/architecture-decisions.md) |
| 页面、菜单、权限、链接 | [navigation/README.md](../../navigation/README.md) |
| 后端客户端、会话、安全存储 | [data/README.md](../../data/README.md) |
| 颜色、尺寸、自有品牌 | [theme/README.md](../../theme/README.md) |
| 多组织 | [docs/tenant-architecture.md](../../docs/tenant-architecture.md) |
| API 契约 | [contracts/README.md](../../contracts/README.md) |
| 发布文件与签名 | [docs/release.md](../../docs/release.md) |
| 版本号 | [VERSIONING.md](../../VERSIONING.md) |
| 安装工具与模块 | [tools/setup/README.md](../../tools/setup/README.md) |
| 本地 CI 与每周更新 | [tools/ci/README.md](../../tools/ci/README.md) |
| AI 贡献者规则 | [AGENTS.md](../../AGENTS.md) |

## 许可证

[MIT](../../LICENSE)：个人和商业用途均免费；您可以修改代码，也可以出售您的成果。本仓库的副本须保留版权声明。使用安装工具创建的产品无需附带该声明，其许可证由您自行选择。

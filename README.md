# Structured Barebone CMP Project

An opinionated Kotlin Multiplatform template (Android, iOS, Windows desktop) for products that may evolve
from a single-tenant application into a package-enabled SaaS platform.

There is no web client here: start web work from the separate React base, `BaseReactFrontendProject`.
It shares the API contract with this template, not code.

**Desktop means Windows:** the only installer is an MSI. On macOS and Linux the app is meant for development only
(run from Gradle, not exercised), and the sign-in tokens are stored there in a file that is not encrypted.

**iOS is tested by CI only:** a Mac runner builds the app and runs the shared tests on a simulator. Nobody has used the app on
a simulator or a device yet. Details are in the readme of your language below.

## Start a product

`scripts\setup.cmd new` (Windows) or `scripts/setup.sh new` asks for the name, id, platforms, backend address, language, account
mode and modules, and writes the product into a new folder. No name of this template is left in it. See
[the setup tool](tools/setup/README.md).

## Read in your language

- [English](docs/readme/en.md)
- [Türkçe](docs/readme/tr.md)
- [Русский](docs/readme/ru.md)
- [中文](docs/readme/zh.md)

## Start here

- [Architecture decisions](docs/architecture-decisions.md)
- [Tenant and package architecture](docs/tenant-architecture.md)
- [API contract guidance](contracts/README.md)
- [Instructions for AI contributors](AGENTS.md)

The default demos are local fixtures. They do not authenticate a user, select a tenant, or grant
access. A consuming product must explicitly integrate its backend contract and choose its tenancy
mode.

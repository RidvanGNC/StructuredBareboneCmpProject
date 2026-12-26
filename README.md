# Structured Barebone CMP Project

An opinionated Kotlin Multiplatform template (Android, iOS, Windows desktop) for products that may evolve
from a single-tenant application into a package-enabled SaaS platform.

There is no web client here: start web work from the separate React base, `BaseReactFrontendProject`.
It shares the API contract with this template, not code.

**iOS is unverified:** the app has not been built or run yet, because that needs a Mac. Details are in the readme
of your language below.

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

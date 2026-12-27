# Shared CMP logic

This module contains platform-neutral Kotlin contracts and models used by CMP modules. It must not
contain Compose UI, navigation route definitions, or Android/iOS/Desktop code.

`format/` writes numbers, percentages, money and dates the way the language of the app does (`ValueFormatter`; screens
use `rememberValueFormatter()` of `:ui`). `javaMain` holds the one implementation for desktop and Android; it uses
`java.text`, because `java.time` needs API 26 and desugaring is not set up. The iOS implementation passes the
same tests on a simulator (the `ios` CI job). `Money` is the exact decimal text plus the currency code; amounts are never a `Double`.

Before placing a model here, decide whether it is truly shared CMP business logic or merely an API
DTO. Keep cross-client DTOs in `contracts/` and generate/map them independently. Tenant identity
must not be scattered through unrelated UI models; use the optional tenant boundary when the host
product chooses multi-tenancy.

# Operations Workspace demo screen

The screen is deliberately fixture-only content that demonstrates a SaaS workspace layout on CMP.
Its labels such as “Multi-tenant demo” and “packages enabled” do not activate tenant behavior.

The "Sample records" tab (`SampleRecordList`) is the example of a list screen: 1,000 generated records behind
`TemplateRepository.records`, a `PagedList` in `TemplateViewModel`, and `PagedLazyList` or `PagedLazyGrid`
depending on the window width. A record opens `SampleRecordScreen`, the example of a sub page with a parameter; back
returns to the same place in the list. Copy it for a real list and replace the repository call.

Before replacing it, decide the product's tenant mode, feature-package registry, backend contract,
target platforms, and required loading/error/empty states. For live tenant integration, use the
optional `:packages:tenant` capability and its documented backend boundary.

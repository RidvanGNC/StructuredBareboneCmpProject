# Optional tenant package

`:packages:tenant` is a KMP capability package, not a base-app dependency. It makes an app work with a backend that
serves several organizations: it finds out where the user belongs, lets them choose, names the choice in every request
and hides features the organization is not entitled to. Without the package the app is unchanged.

## Decide before integrating

1. Is multi-tenancy required now, optional, or explicitly out of scope?
2. Which backend authorization model verifies membership and tenant selection?
3. Which local package IDs and feature IDs are entitlement-controlled?
4. Which audit, cache, background-job, and data-isolation guarantees apply?

Integrate only after these answers are documented: add the Gradle dependency to `composeApp` and `tenantFeature` to
`installedFeatures`. Do not add this module to the template's default `composeApp` dependency graph.

See `../../docs/tenant-architecture.md` for the trust boundary, what a feature has to know, how the contract is kept
current and the backend checklist.

## Parts

| Part | What it does |
| --- | --- |
| `tenantFeature` | the package as one `AppFeature`: Koin module, clean-up at the end of a session, switcher in the top bar |
| `TenantSessionStore` | which tenant is active on this device; `state`, `activeTenantId`, `select`, `load` |
| `TenantHeader` | the `SessionHeader` that sends `X-Tenant-Id` while a tenant is open |
| `TenantGate` | the `AppGate` that shows the choice, "no organization" or an error instead of the pages |
| `EntitlementVisibilityPolicy` | the entitlement filter of the feature registry (`:feature`); it follows the active tenant |

The switcher can move or go: `tenantFeature.copy(slots = …)`. `TenantAppTest` in `src/jvmTest` runs the package in the
real app shell against a server that refuses requests as the backend does, and writes screenshots to `build/ui-shots`.
The server is in `src/appTest`, because `InstalledPackagesTest` in `:composeApp` uses it too.

# Optional tenant and package architecture

The base template remains single-tenant and does not depend on `:packages:tenant`. Tenant-aware products opt in at composition time; removal is therefore a dependency
and integration change, not a search-and-replace across every feature.

## Trust boundary

The client names a tenant in the header `X-Tenant-Id` of its requests and in the request that switches the context. It
is a selector, not proof of membership or authority. The backend must authenticate the subject, validate active
membership on every request, derive the effective tenant context, apply authorization and isolate tenant-owned data.
Clients use the returned context only for navigation and experience; hiding UI never authorizes an operation.

`contracts/tenant-api.openapi.yaml` is the source contract for this boundary. The backend implements it in its
`Tenancy` module, which is **off by default**: switch it on with `Modules__tenancy__Mode=Local` and a connection string
. While it is off, the tenant addresses answer 404 and the package shows an error page.

What the backend decides , and what the package does with it:

| Backend | Package |
| --- | --- |
| The header is checked on every request; the saved choice never replaces it | every request of the signed-in user carries it while a tenant is open, except the two about tenants and the sign-out, which would be refused for a member who was just removed |
| The active tenant is the last choice of the user on any device, or the only membership | a new session starts with it; a running one keeps the tenant of this device, also after a restart |
| Permissions belong to the user and are the same in every tenant | the profile is not loaded again after a change |
| Roles in a membership and packages are information; packages do not close server endpoints | they shape the interface; protect a paid feature on the server |
| A removed member gets 403 with the next request | the memberships are asked for again, see below |

## Feature packages

A feature package is compiled into each client release and declares its local package ID, version,
and feature IDs. The feature catalog intersects that local registry with server entitlements. A
server response can enable or disable known code; it cannot make an arbitrary remote module execute.
This avoids remote-code loading and keeps mobile-store delivery rules intact.

A part of a feature is shown when the tenant is entitled to it **and** the user holds the permissions it declares
(`FeatureAccess`). A module without feature IDs, like the base, is not controlled by entitlements.

## Integration

### KMP

Add `implementation(project(":packages:tenant"))` to `composeApp/build.gradle.kts` only in a tenant-aware app, then add
the value to `installedFeatures` (`composeApp/.../InstalledFeatures.kt`), so that all three apps get it:

```kotlin
val installedFeatures = AppFeatures(
    base = baseFeature,
    features = listOf(
        // the features that are already there
        tenantFeature,
    ),
)
```

There is nothing to configure: the package uses the address, the client and the session of the app. Without a backend
or without accounts it changes nothing, and every compiled feature is visible. Guests have no tenant: they see only what
is not controlled by entitlements, and their requests carry no header.

### What the user sees

- **One membership**: the app opens, no question and no switcher.
- **Several**: the last choice is used. Without one, the user chooses first. The switcher in the header of every
  screen changes the organization.
- **None**: a page that says so, with "Check again" and "Sign out".
- **The first request fails**: an error page with "Try again" and "Sign out". The app does not open offline, because
  it does not know what the tenant may use.

### What a feature has to know

- No page is built before a tenant is open, so a page or view model just loads its data. `onSignedIn` runs earlier:
  what is loaded there must not belong to a tenant.
- A change of the tenant drops the back stack, the view models and the saved state, exactly like another user. The app
  goes back to its start page. A lost membership does the same.
- The first tenant of a session is no change: a guest who signs in finds the same page again after the choice, or the page
  the sign-in was for. Until then the user counts as a guest (`GuestAccess`), so an open page loads its data again only
  when requests name the tenant. A view model that asks the server by itself, for example every minute, does not wait; the
  server refuses what belongs to a tenant.
- A cache that lives longer than a view model (a Koin `single`, a file) must have the tenant in its key:
  `TenantSessionStore.activeTenantId`. A sign-out clears it in `onSessionEnded` as always. `:packages:images` does this
  by itself.
- A request carries the tenant that was open when it started, also when it is repeated. Between two tenants requests
  carry none, so whatever is left of the old pages is refused instead of reaching the new tenant.
- After a 403 to a request with the header the package asks for the memberships once. If the tenant is still there, a
  permission was missing and nothing changes. If it is gone, the user reads that and chooses again; only when a single
  membership is left does the app go on with that one.

### Web

The web client is the separate React base; it implements the same contract in its own repository.

## Keeping the contract current

The backend's generated document is generated with the module off, so the copy in `contracts/backend/v1.json` does not
describe these addresses, and `contracts/tenant-api.openapi.yaml` is written by hand. Three things hold it to the truth:

- `TenantContractTest` runs the client code of the package against the file, compares the models with its schemas in both
  directions, and reads the two answers the backend's own tests expect to the letter.
- `RunningTenantBackendTest` does the same against a running backend, when the environment names one (below).
- After a change in the backend's tenancy module, compare the file with
  the backend's contracts, or with a document generated with the module on:
  built
  in the backend repository.

Once `v1.json` lists the addresses, `TenantContractTest` fails and says so; the hand-written file can go then.

To try a running backend, use a test account that belongs to at least one tenant and holds `catalog.items.read`:

```bash
export APP_TEST_TENANCY=true APP_TEST_API_BASE_URL=http://localhost:5080 APP_TEST_EMAIL=... APP_TEST_PASSWORD=...
./gradlew :packages:tenant:jvmTest --tests '*RunningTenantBackendTest' --rerun
```

## Backend verification checklist

- Authorize every tenant-scoped API and data access using the server-verified subject and active
  membership, including background jobs and cache reads.
- Scope cache, storage, rate limits and audit events by verified tenant context where applicable.
- Make cross-tenant administration explicit, separately authorized and auditable.
- Add negative authorization tests proving a member of tenant A cannot read or mutate tenant B data.

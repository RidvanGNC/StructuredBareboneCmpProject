# API contract boundary

The backend owns the API. This folder holds what the client is built against; it does not make client
authorization authoritative.

- `backend/v1.json`: extract of the backend's generated OpenAPI document: the operations the clients call, without its
  texts. Sign-in, refresh, sign-out and the profile are defined here.
<!-- setup:if device -->
- `backend/v1.devices.json`: the same for a backend that signs in devices instead of accounts. Only `:packages:device`
  uses it.
<!-- setup:end -->
- `common.openapi.yaml`: the error document, the client version gate, the health probe and the guest setting, for
  contracts written in this repository. The guest setting (`GET /api/v1/guest-access`) waits for the backend (BE-01);
  replace it with the backend's own definition once `backend/v1.json` has one.
<!-- setup:if tenant -->
- `tenant-api.openapi.yaml`: optional tenant context contract. The backend's document does not describe these
  addresses, because it is generated with the tenancy module off; `docs/tenant-architecture.md` says how this file is
  kept current.
<!-- setup:end -->
- `design-tokens.json`: not an API but the design values shared with the web base, which keeps the same table.
  Values that differ on purpose (breakpoints, narrower content) are listed per platform; the web ignores the
  `compose` group. `DesignTokensTest` in `:theme` compares the table with the Compose code.

## Keeping the extract current

This repository is public and a backend need not be, so take over only what the client uses: when the backend changes, copy the
operations listed in the file and the schemas they refer to from its generated document, and leave out every other operation,
summary and description. Then run `:data:jvmTest`. `BackendContractTest` runs the real client code against a server built from the extract and
fails when an address, a method, a request field or a response field differs. The backend refuses unknown
request fields (`request.malformed`), so requests carry exactly the fields of the contract. Add a case there
for every endpoint a new repository calls. `displayName` is a known gap: the client shows it when it
arrives, the backend does not send it yet.

<!-- setup:if account -->
`AccountContractTest` in `:packages:account` does the same for the account pages; run `:packages:account:jvmTest` too. Its
known gaps are `current` in `/me/sessions` and the endpoint that deletes an account (BE-11).
<!-- setup:end -->
<!-- setup:if device -->
`DeviceContractTest` in `:packages:device` compares the device endpoints with their own copy; run `:packages:device:jvmTest`.
The document does not list the error codes; the documentation of the backend does.
<!-- setup:end -->

## Trying a running backend

`RunningBackendTest` creates, changes and deletes a catalog item on a real backend. It is skipped unless the
environment names a server and a test account with the permissions `catalog.items.read` and `catalog.items.write`.
Use a development or test system, and pass the password through the environment only:

```bash
export APP_TEST_API_BASE_URL=http://localhost:5080 APP_TEST_EMAIL=... APP_TEST_PASSWORD=...
./gradlew :data:jvmTest --tests '*RunningBackendTest' --rerun
```

## Error envelope

Failed responses carry a problem document (`application/problem+json`, RFC 9457) with the extension
members `code` (stable machine code) and `traceId` (server correlation id). Successful responses
return the resource itself, with no wrapper. Clients branch on `status` and `code` and show their own
localized text; `detail` is for logs and support and is never shown to users as is.

## Client version gate

Every request carries `X-Client-Version`. The server answers `426 Upgrade Required` when the version
is below its configured minimum, also on a refresh; clients then stop and ask the user to update. Development builds
send `9999.0.0`.

Waiting for the backend (BE-27): it does not check the header yet, so no 426 arrives today. Open is also what a request
without the header means. It must not count as an old version, because the web base sends none; the backend decides.

## Retries and idempotency

Clients repeat only idempotent requests (GET, HEAD, OPTIONS, PUT, DELETE) after a gateway error
(502 to 504) or a network failure, at most twice with exponential back-off. POST is never repeated
automatically, and neither is a request with `If-Match`: when only the answer was lost, the repetition would be refused
for the client's own change.

PUT and DELETE of a versioned record need `If-Match` with the `ETag` of the last answer, one strong tag with its quotes
(`"3"`); 412 means that the record has changed since. A POST that declares `Idempotency-Key` gets one key (a UUID) per
creation the user wants, the same one until a definite answer. `data/README.md` describes the client side of both.

## Sessions

Addresses are built from `AppConfig`: API root, `apiPrefix` (`/api/v1`) and `identityPath` (`/identity`).
Native clients use `login`, `refresh`, `logout` and `me` below them, never `/identity/browser/*`, which keeps
the refresh token in a cookie.

Access tokens are short lived. A `401` with `WWW-Authenticate: Bearer` makes the client call `refresh` once
(refresh tokens are single use, so parallel requests share the call and it is never repeated automatically)
and repeat the request. Only an explicit rejection of the refresh token ends the session: a `401`, or a `400`
with an error `code`. After 408, 426, 429, 5xx, a timeout or an unreadable answer the session stays, and the
request fails with that reason instead of "unauthorized".

The access token goes only to addresses with the scheme, host, port and path of the API root, whatever another
server answers or a redirect points to.

`me` is requested once per session and doubles as the start-up session check; its roles and permissions shape the
interface only. `logout` revokes the refresh token on sign-out. The backend answers an unknown address with 401 when
nobody is signed in, so only the code `auth.invalid_credentials` means a wrong password.

Before changing a contract, decide the API versioning, authentication mechanism, pagination and
backwards-compatibility policy. Keep external `$ref` resources reviewed and trusted. Generate Kotlin
and TypeScript models independently, each in its own repository, when a real backend is available.

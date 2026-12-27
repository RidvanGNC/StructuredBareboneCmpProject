# Optional images package

`:packages:images` shows images from a server: one component, `RemoteImage`, with a placeholder, an error state, a fixed
aspect ratio and a cache. The base app does not install it.

## Installing it

1. `implementation(project(":packages:images"))` in the modules that show images, and in `composeApp/build.gradle.kts`.
2. `imagesFeature` in `features` of `composeApp/.../InstalledFeatures.kt`. Without it `RemoteImage` stops with a missing
   Koin definition.

To remove it, take both away again; nothing else refers to it.

## Using it

The backend answers with a file id and a signed address that is valid for a few minutes (`ItemImageResponse`: `id`,
`downloadUrl`, `downloadUrlExpiresAt`). Give the address together with a name that stays the same:

```kotlin
fun ItemImage.address(renew: suspend () -> String?) = ImageAddress(url = downloadUrl, key = id, renew = renew)
```

A list row takes it in the `leading` slot of `ListRow` (`:ui`). The skeleton of the row gets a block of the same size.
The title says what the row is, so the picture is decoration:

```kotlin
ListRow(
    title = item.name,
    leading = { RemoteImage(item.image, contentDescription = null, Modifier.size(IconSize.avatar)) },
    onClick = { onOpen(item.id) },
)
ListRowSkeleton(leading = { SkeletonBlock(Modifier.size(IconSize.avatar)) })
```

A detail page, where the picture is content and a tap on the error state loads it again:

```kotlin
RemoteImage(
    address = image.address(renew = { repository.imageUrl(itemId, image.id) }),
    contentDescription = stringResource(Res.string.photo_of, item.name),
    modifier = Modifier.fillMaxWidth(),
    aspectRatio = 16f / 9f,
    retryOnTap = true,
)
```

- The size comes from `modifier` and `aspectRatio`, never from the image, so nothing moves when it arrives. `contentScale`
  says how an image of another shape fills it: `Crop` (default) or `Fit`.
- `contentDescription` has no default. Pass `null` only for decoration.
- `address = null` means the record has no image. It looks like an image that could not be loaded.
- Leave `retryOnTap` off in a row that is clickable itself; the tap would no longer open the row.
- The image fades in, unless the user asked the system for less motion.

## Addresses and keys

| `ImageAddress` | Cached |
|---|---|
| with `key` | in memory and on the device, under the key |
| without `key`, address without a query | in memory and on the device, under the address |
| without `key`, address with a query | in memory only, under a hash of the address |

The query of an address may be a signature, or it may say which image is meant (`?id=5`). The package cannot tell, so it
neither stores such an address nor leaves the query out. Always give a `key` for signed addresses. The key has to change
with the content (file id, plus a version if a file can be replaced) and must not be secret. An address with a secret in
its path needs a key too.

The session and its headers (`SessionHeader` in `:data`) are part of every name in the cache. So with `:packages:tenant`
a tenant never gets an image of another one, although ids may repeat, and the images of the tenant before are still there
when the user returns to it.

A cached image is shown without asking the server again. The `Cache-Control: no-store` of an answer keeps it off the
device; other cache headers are not read. A stored answer that turns out to be no image is deleted again, so the next
try asks the server.

A connection that breaks off during a download shows the error state; nothing is loaded again by itself.

When the server refuses an address with 403, `renew` is asked for a new one, once per attempt. It runs on a background
thread. If the new address is refused too, the error state appears. A list that was loaded again and brings a new
address for the same key does not load a shown image again, but it gives a failed one another try, also when the old
address is refused only afterwards.

## Which server learns what

Images are loaded with the HTTP client of the app. The session token, the client version and any other header of the app
go to the own backend only (`ApiRoot` in `:data`: scheme, host, port and path of `apiBaseUrl`). Every other server,
also one that the backend redirects to, gets `Accept` and nothing else. Addresses must be `https`; `http` works only while
`apiBaseUrl` itself is `http`, which means development.

Signed addresses are never written to the device, and the log masks every query value.

## Cache

- At most 100 MB on the device and 15 % of the memory the app may use, never more than 128 MB. The oldest images go first.
- Folder: the cache directory of the app on Android and iOS; on desktop `%LOCALAPPDATA%\<application id>\images`,
  `~/Library/Caches/<application id>/images` or `~/.cache/<application id>/images`, so two products never share it.
  The desktop app is open only once; in a host without that rule a second process keeps its images in memory only.
- Everything is deleted when the session ends. Names in the cache also contain the session number, so the next user
  does not get an image of the previous one even when the app was killed before it could delete them.

## Limits

Images are decoded to the size they are shown in. A download may have 20 MB; on desktop and iOS, where the decoder needs
the full picture in memory first, an image may have 64 million pixels. PNG, JPEG and WebP work; SVG does not.

## The library

[Coil 3](https://coil-kt.github.io/coil/) (Apache 2.0) decodes, caches and draws. It stays behind this package: no Coil
type is in the public API. Used are `coil-compose-core` and `coil-network-core`. The Ktor module of Coil is not used: it
cannot mark a request as an image request, which the header rule needs, and it registers a second HTTP client by itself.

Coil brings its own version of Compose Multiplatform, and Gradle takes the higher one. Coil 3.6 is built with Compose
1.12 and Coil 3.7 with 1.13, so raise `coil` and `composeMultiplatform` in `gradle/libs.versions.toml` together. The
weekly maintenance does: an update waits for the versions it was built with (`tools/ci/README.md`).

The package adds about 0.1 MB to the Android release build (R8), without any rule of its own.

On iOS the common tests pass on a simulator, but no picture has been loaded there yet.

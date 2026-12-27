package org.structured_barebone.packages.images

import coil3.PlatformContext
import okio.Path.Companion.toPath
import org.koin.core.scope.Scope
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

// Compiled by the `ios` CI job, but no test runs it.
internal actual fun Scope.imagePlatform(): ImagePlatform {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
    return ImagePlatform(PlatformContext.INSTANCE, caches?.toPath()?.resolve(CACHE_FOLDER))
}

package org.structured_barebone.packages.images

import coil3.PlatformContext
import okio.Path.Companion.toOkioPath
import org.koin.core.scope.Scope
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.implementation.DesktopIdentity
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

internal actual fun Scope.imagePlatform(): ImagePlatform = desktopPlatform(get<DesktopIdentity>(), userCachesDirectory())

/**
 * The folder is named after the application id, so two products do not share it. Two caches in one folder would damage each
 * other, so only the first one gets it. `:desktopApp` is open only once, but another host may not keep to that.
 */
internal fun desktopPlatform(identity: DesktopIdentity, caches: File): ImagePlatform {
    val appFolder = File(caches, identity.applicationId)
    val lock = lock(File(appFolder, "$CACHE_FOLDER.lock")) ?: return ImagePlatform(PlatformContext.INSTANCE, folder = null)
    return ImagePlatform(PlatformContext.INSTANCE, File(appFolder, CACHE_FOLDER).toOkioPath(), release = lock::close)
}

/** Holds the lock until it is closed; null when somebody else has it or the folder cannot be written. */
private fun lock(file: File): AutoCloseable? {
    var access: RandomAccessFile? = null
    try {
        file.parentFile.mkdirs()
        access = RandomAccessFile(file, "rw")
        if (access.channel.tryLock() != null) return access
    } catch (e: IOException) {
        AppLog.w("Images are kept in memory only", e)
    } catch (_: OverlappingFileLockException) {
        // The same process has it.
    }
    access?.close()
    return null
}

private fun userCachesDirectory(): File {
    val home = System.getProperty("user.home")
    val system = System.getProperty("os.name").orEmpty()
    return when {
        system.startsWith("Windows", ignoreCase = true) -> File(System.getenv("LOCALAPPDATA") ?: home)
        system.startsWith("Mac", ignoreCase = true) -> File(home, "Library/Caches")
        else -> File(System.getenv("XDG_CACHE_HOME") ?: "$home/.cache")
    }
}

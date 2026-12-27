package org.structured_barebone.data.implementation

import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.structured_barebone.data.domain.SecureKeyStore
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions

/**
 * Desktop store. On Windows each entry is a file protected with DPAPI (user scope), so it cannot be read
 * outside the same user account. On other operating systems the file is only restricted to its owner (0600),
 * which is weaker and meant for development and secondary platforms.
 *
 * Entries live in the folder given by [appDataDirectory]. The name has no default on purpose: two apps with the
 * same name read each other's secrets (see [DesktopStorage]).
 */
class JvmSecureKeyStore(
    private val appDirectoryName: String,
    private val baseDirectory: File? = null,
) : SecureKeyStore {
    override suspend fun load(key: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        try {
            val raw = file.readBytes()
            if (isWindows) Crypt32Util.cryptUnprotectData(raw) else raw
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The new content is complete on the disk before it takes the place of the old one. The entry can be the only copy of a
     * key the server never shows again, so neither a full disk nor a power failure may leave half of it.
     */
    override suspend fun save(key: String, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            val file = fileFor(key)
            file.parentFile.mkdirs()
            val next = nextFileOf(file)
            try {
                Files.deleteIfExists(next)
                write(next, if (isWindows) Crypt32Util.cryptProtectData(bytes) else bytes)
                Files.move(next, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                runCatching { Files.deleteIfExists(next) }
            }
        }
    }

    private fun write(path: Path, bytes: ByteArray) {
        FileChannel.open(path, CREATE_NEW, WRITE).use { channel ->
            if (!isWindows) runCatching { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------")) }
            val content = ByteBuffer.wrap(bytes)
            while (content.hasRemaining()) channel.write(content)
            channel.force(true)
        }
    }

    override suspend fun clear(key: String) {
        withContext(Dispatchers.IO) {
            val file = fileFor(key)
            file.delete()
            nextFileOf(file).toFile().delete()
        }
    }

    private fun nextFileOf(file: File): Path = File(file.parentFile, "${file.nameWithoutExtension}.tmp").toPath()

    private fun fileFor(key: String): File {
        val safeName = key.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        require(safeName.isNotEmpty()) { "The key has no usable characters." }
        return File(appDataDirectory(appDirectoryName, baseDirectory), "$safeName.bin")
    }
}

private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

/** `%APPDATA%\[name]` on Windows and `~/.[name]` elsewhere, or [name] inside [baseDirectory] when that is given. */
internal fun appDataDirectory(name: String, baseDirectory: File? = null): File {
    baseDirectory?.let { return File(it, name) }
    val home = System.getProperty("user.home")
    return if (isWindows) File(System.getenv("APPDATA") ?: home, name) else File(home, ".$name")
}

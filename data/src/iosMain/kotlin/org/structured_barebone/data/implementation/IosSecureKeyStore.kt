package org.structured_barebone.data.implementation

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.structured_barebone.data.domain.SecureKeyStore
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

/**
 * Keychain-backed store: a generic password item per key, readable only on this device while it is unlocked
 * and never moved to a backup or another device.
 *
 * Unverified: it compiles, but its simulator test (the `ios` CI job) has not passed yet.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosSecureKeyStore(private val service: String = DEFAULT_SERVICE) : SecureKeyStore {
    override suspend fun load(key: String): ByteArray? = memScoped {
        val query = baseQuery(key)
        CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
        val result = alloc<CFTypeRefVar>()
        if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) return@memScoped null
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        ByteArray(data.length.toInt()).also { bytes ->
            if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        }
    }

    override suspend fun save(key: String, bytes: ByteArray) {
        val data = bytes.usePinned { NSData.dataWithBytes(it.addressOf(0), bytes.size.toULong()) }
        // Changed in place: the entry can be the only copy of a key, so it is never deleted before the new one is written.
        val content = CFDictionaryCreateMutable(null, 0, null, null).also { it.addContent(data) }
        var status = SecItemUpdate(baseQuery(key), content)
        if (status == errSecItemNotFound) status = SecItemAdd(baseQuery(key).also { it.addContent(data) }, null)
        check(status == errSecSuccess) { "The secure entry could not be written." }
    }

    private fun CFMutableDictionaryRef?.addContent(data: NSData) {
        CFDictionaryAddValue(this, kSecValueData, CFBridgingRetain(data))
        CFDictionaryAddValue(this, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
    }

    override suspend fun clear(key: String) {
        SecItemDelete(baseQuery(key))
    }

    private fun baseQuery(key: String) = CFDictionaryCreateMutable(null, 0, null, null).also {
        CFDictionaryAddValue(it, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(it, kSecAttrService, CFBridgingRetain(service))
        CFDictionaryAddValue(it, kSecAttrAccount, CFBridgingRetain(key))
    }

    companion object {
        /** The keychain belongs to one app, so two products never meet under this name. */
        const val DEFAULT_SERVICE = "org.structured_barebone.secure_store"
    }
}

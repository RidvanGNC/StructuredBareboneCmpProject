package org.structured_barebone.data.implementation

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

/** Uses the real keychain, so it needs a booted simulator: `iosSimulatorArm64Test -PiosTestDevice=<udid>`. */
class IosSecureKeyStoreTest {
    private val store = IosSecureKeyStore("org.structured_barebone.secure_store.test")

    @AfterTest
    fun cleanUp() = runBlocking {
        listOf("first", "second").forEach { store.clear(it) }
    }

    @Test
    fun save_load_and_clear_round_trip() = runBlocking {
        val secret = ByteArray(161) { (it * 7 + 3).toByte() }

        assertNull(store.load("first"))
        store.save("first", secret)
        assertContentEquals(secret, store.load("first"))

        store.clear("first")
        assertNull(store.load("first"))
    }

    @Test
    fun saving_again_replaces_the_value() = runBlocking {
        store.save("first", byteArrayOf(1, 2, 3))
        store.save("first", byteArrayOf(4))

        assertContentEquals(byteArrayOf(4), store.load("first"))
    }

    @Test
    fun entries_are_independent() = runBlocking {
        store.save("first", byteArrayOf(1))
        store.save("second", byteArrayOf(2))
        store.clear("first")

        assertNull(store.load("first"))
        assertContentEquals(byteArrayOf(2), store.load("second"))
    }
}

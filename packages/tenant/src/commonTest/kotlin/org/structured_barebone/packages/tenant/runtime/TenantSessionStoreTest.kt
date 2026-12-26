package org.structured_barebone.packages.tenant.runtime

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.packages.tenant.data.TenantRepository
import org.structured_barebone.packages.tenant.model.TenantBootstrap
import org.structured_barebone.packages.tenant.model.TenantMembership
import org.structured_barebone.packages.tenant.model.TenantMode
import org.structured_barebone.packages.tenant.model.TenantRef
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TenantSessionStoreTest {
    /** Answers like the backend: the last choice is active, or the only membership. */
    private class Server(var user: String, var listed: List<String>, var selected: String? = null) : TenantRepository {
        val choices = mutableListOf<String>()
        var offline = false

        /** A choice is answered only when this is completed. */
        var hold: CompletableDeferred<Unit>? = null

        override suspend fun loadBootstrap(): Result<TenantBootstrap> =
            if (offline) Result.Error(AppError(ErrorKind.NETWORK_UNREACHABLE)) else answer(selected?.takeIf { it in listed } ?: listed.singleOrNull())

        override suspend fun selectActiveTenant(tenantId: String): Result<TenantBootstrap> {
            hold?.await()
            if (tenantId !in listed) return Result.Error(AppError(ErrorKind.FORBIDDEN))
            choices += tenantId
            selected = tenantId
            return answer(tenantId)
        }

        private fun answer(active: String?) = Result.Success(
            TenantBootstrap(
                tenantMode = TenantMode.MULTI_TENANT,
                subjectId = user,
                activeTenant = active?.let { TenantRef(it, it) },
                memberships = listed.map { TenantMembership(TenantRef(it, it), emptyList()) },
                packageEntitlements = emptyList(),
                authorizationVersion = "1",
            ),
        )
    }

    private val settings = MapSettings()
    private val header = TenantHeader()
    private val tokens = InMemoryTokenProvider("access", "refresh")

    private fun TestScope.store(server: Server) = TenantSessionStore(
        server, header, tokens, settings, AppMessages(), TestScope(UnconfinedTestDispatcher(testScheduler)),
    )

    private fun sent(sessionId: Long? = tokens.sessionId.value): String? = header.valueFor(sessionId!!)

    @Test
    fun a_running_session_keeps_the_tenant_of_this_device_and_a_new_one_takes_the_last_choice() = runTest {
        val server = Server("ada", listOf("a", "b", "c"), selected = "a")
        store(server).run {
            load()
            assertEquals("a", activeTenantId.value)
        }

        server.selected = "b"
        val restarted = store(server).apply { load() }
        assertEquals("a", restarted.activeTenantId.value)
        assertEquals(listOf("a"), server.choices, "the server has to name the entitlements of a")

        restarted.clear()
        server.selected = "b"
        store(server).run {
            load()
            assertEquals("b", activeTenantId.value)
        }
    }

    /** The gate is on the screen for a moment longer than the session; what it asked then met the next user as an error. */
    @Test
    fun nothing_is_asked_after_the_session() = runTest {
        val server = Server("ada", emptyList())
        store(server).run {
            load()
            tokens.clear()
            clear()
            server.offline = true
            load()
            assertEquals(TenantSessionState.Idle, state.value)
        }
    }

    @Test
    fun a_lost_tenant_is_replaced_only_when_a_single_one_is_left() = runTest {
        val server = Server("ada", listOf("a", "b", "c"), selected = "a")
        store(server).load()
        server.listed = listOf("b", "c")
        server.selected = "b"
        store(server).run {
            load()
            assertNull(activeTenantId.value)
            assertEquals(2, assertIs<TenantSessionState.Ready>(state.value).bootstrap.memberships.size)
        }

        server.listed = listOf("c")
        store(server).run {
            load()
            assertEquals("c", activeTenantId.value)
        }
    }

    @Test
    fun the_tenant_another_user_left_on_the_device_is_ignored() = runTest {
        store(Server("ada", listOf("a", "b"), selected = "a")).load()
        // The process ended before the clean-up of the session.
        val next = store(Server("bob", listOf("a", "b"))).apply { load() }

        assertNull(next.activeTenantId.value)
    }

    @Test
    fun requests_name_a_tenant_only_after_its_pages_replaced_those_of_the_one_before() = runTest {
        val store = store(Server("ada", listOf("a", "b"), selected = "a"))
        store.load()
        assertNull(sent())
        store.open("a")
        assertEquals("a", sent())

        store.select("b")
        assertNull(sent())
        // What is left of the old pages must not open their tenant again.
        store.open("a")
        assertNull(sent())
        store.open("b")
        assertEquals("b", sent())
    }

    @Test
    fun a_tenant_is_never_named_in_a_request_of_another_session() = runTest {
        val store = store(Server("ada", listOf("a")))
        store.load()
        store.open("a")
        tokens.clear()
        tokens.save("next", "next")

        assertNull(sent())
    }

    @Test
    fun a_silent_server_does_not_interrupt_whoever_is_working() = runTest {
        val server = Server("ada", listOf("a"))
        val store = store(server)
        store.load()
        store.open("a")
        server.offline = true
        header.onForbidden("a")

        assertEquals("a", store.activeTenantId.value)
        assertEquals("a", sent())
        store.load()
        assertEquals(ErrorKind.NETWORK_UNREACHABLE, assertIs<TenantSessionState.Error>(store.state.value).error.kind)
    }

    @Test
    fun a_choice_that_was_given_up_does_not_block_the_next_one() = runTest {
        val server = Server("ada", listOf("a", "b"), selected = "a").apply { hold = CompletableDeferred() }
        val store = store(server)
        store.load()
        store.select("b")
        assertTrue(store.switching.value)

        store.load()
        assertFalse(store.switching.value)
        assertEquals("a", store.activeTenantId.value)

        server.hold = null
        store.select("b")
        assertEquals("b", store.activeTenantId.value)
    }
}

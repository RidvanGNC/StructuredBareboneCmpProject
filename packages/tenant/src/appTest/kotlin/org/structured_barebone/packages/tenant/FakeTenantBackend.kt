package org.structured_barebone.packages.tenant

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A server on this computer that treats tenants as the backend does with its tenancy module on: it
 * checks the membership behind `X-Tenant-Id` on every request except the two about tenants, refuses tenant-owned data
 * without the header, refuses unknown fields, and remembers the last choice of every user.
 *
 * Whoever signs in as `ada@example.test` is the user `ada`. The catalog is the tenant-owned data.
 */
class FakeTenantBackend : AutoCloseable {
    data class Request(val method: String, val path: String, val user: String?, val tenant: String?)

    val requests = CopyOnWriteArrayList<Request>()

    /** Tenant ids by user. */
    val memberships = ConcurrentHashMap<String, List<String>>()
    val selected = ConcurrentHashMap<String, String>()

    /** The refresh tokens that were given back at a sign-out. */
    val revoked = CopyOnWriteArrayList<String>()

    /** Feature ids of the package `reports` by tenant. */
    val reports = ConcurrentHashMap<String, List<String>>()

    /** The catalog of a tenant in here answers only when the latch is opened. */
    val held = ConcurrentHashMap<String, CountDownLatch>()

    /** The choice of a tenant in here is answered only when the latch is opened. */
    val heldChoices = ConcurrentHashMap<String, CountDownLatch>()

    /** What to answer instead, by path. */
    val failures = ConcurrentHashMap<String, Int>()

    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        executor = threads
        createContext("/") { exchange -> exchange.use { answer(it) } }
        start()
    }
    val address = "http://localhost:${server.address.port}"

    fun requests(path: String) = requests.filter { it.path == path }

    override fun close() {
        (held.values + heldChoices.values).forEach { it.countDown() }
        server.stop(0)
        threads.shutdownNow()
    }

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path.removePrefix("/api/v1")
        val user = exchange.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")
        val tenants = exchange.requestHeaders["X-Tenant-Id"].orEmpty()
        val body = exchange.requestBody.readBytes().decodeToString()
        requests += Request(exchange.requestMethod, path, user, tenants.singleOrNull())
        failures[path]?.let { return exchange.send(it, """{"status":$it}""") }
        if (path == "/identity/login") {
            val name = Regex(""""email":"(\w+)@""").find(body)!!.groupValues[1]
            return exchange.send(200, """{"accessToken":"$name","refreshToken":"refresh-$name","expiresAt":"2030-01-01T00:00:00Z"}""")
        }
        if (path == "/guest-access") return exchange.send(200, """{"enabled":true,"content":[{"key":"catalog.items","level":"full"}]}""")
        // Open to guests, as the setting says: the part of the catalog that belongs to nobody.
        if (user == null && path == "/catalog/more") return exchange.send(200, "{}")
        if (user == null && path == "/catalog/items") return exchange.send(200, """{"items":[{"name":"Lamp of everybody"}],"nextCursor":null}""")
        if (user == null) {
            exchange.responseHeaders.add("WWW-Authenticate", "Bearer")
            return exchange.send(401, """{"status":401,"code":"auth.unauthenticated"}""")
        }
        when (path) {
            "/client/tenant-bootstrap" -> return exchange.send(200, bootstrap(user))
            "/client/tenant-context" -> {
                val tenant = Regex("""\{"tenantId":"([^"]*)"}""").matchEntire(body)?.groupValues?.get(1)
                    ?: return exchange.send(400, """{"status":400,"code":"request.malformed"}""")
                if (tenant !in tenantsOf(user)) return exchange.forbid()
                heldChoices[tenant]?.await(10, TimeUnit.SECONDS)
                selected[user] = tenant
                return exchange.send(200, bootstrap(user))
            }
        }
        if (tenants.isNotEmpty() && tenants.singleOrNull() !in tenantsOf(user)) return exchange.forbid()
        when (path) {
            "/identity/me" -> exchange.send(200, """{"id":"$user","email":"$user@example.test","emailConfirmed":true,"roles":[],"permissions":[]}""")
            "/identity/logout" -> {
                revoked += Regex(""""refreshToken":"([^"]*)"""").find(body)!!.groupValues[1]
                exchange.send(204, "")
            }
            "/catalog/items" -> {
                val tenant = tenants.singleOrNull() ?: return exchange.forbid()
                held[tenant]?.await(10, TimeUnit.SECONDS)
                exchange.send(200, """{"items":[{"name":"Lamp of ${NAMES[tenant]}"}],"nextCursor":null}""")
            }
            "/catalog/more" -> exchange.send(200, "{}")
            "/catalog/export" -> exchange.forbid()
            else -> exchange.send(404, """{"status":404}""")
        }
    }

    private fun tenantsOf(user: String) = memberships[user].orEmpty()

    private fun bootstrap(user: String): String {
        val mine = tenantsOf(user)
        val active = selected[user]?.takeIf { it in mine } ?: mine.singleOrNull()
        fun reference(id: String) = """{"id":"$id","displayName":"${NAMES[id]}"}"""
        val activeField = active?.let { """"activeTenant":${reference(it)},""" }.orEmpty()
        val features = active?.let { reports[it] }.orEmpty().joinToString(",") { "\"$it\"" }
        val packages = if (features.isEmpty()) "" else """{"packageId":"reports","packageVersion":"1.0.0","enabledFeatures":[$features]}"""
        return """{"tenantMode":"MULTI_TENANT","subjectId":"$user",$activeField"memberships":[${
            mine.joinToString(",") { """{"tenant":${reference(it)},"roles":[]}""" }
        }],"packageEntitlements":[$packages],"authorizationVersion":"${active ?: "none"}"}"""
    }

    private fun HttpExchange.forbid() = send(403, """{"status":403,"code":"auth.forbidden"}""")

    private fun HttpExchange.send(status: Int, body: String) {
        responseHeaders.add("Content-Type", if (status < 400) "application/json" else "application/problem+json")
        val bytes = body.encodeToByteArray()
        sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) responseBody.write(bytes)
    }

    companion object {
        const val ACME = "0191f1a0-0000-7000-8000-00000000000a"
        const val GLOBEX = "0191f1a0-0000-7000-8000-00000000000b"
        const val INITECH = "0191f1a0-0000-7000-8000-00000000000c"
        private val NAMES = mapOf(ACME to "Acme", GLOBEX to "Globex", INITECH to "Initech")
    }
}

package org.structured_barebone.cmp_project

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.UUID

/**
 * The account rules of the backend's identity module in memory: single-use mailed tokens, the same answer for known and
 * unknown addresses, and a changed password that ends every session while access tokens go on working. Account deletion
 * is the interface the client proposes for BE-11.
 */
class FakeIdentityServer {
    class User(var password: String, var confirmed: Boolean) {
        val id = UUID.randomUUID().toString()
    }

    val users: MutableMap<String, User> = Collections.synchronizedMap(mutableMapOf(OLD_USER to User(OLD_PASSWORD, confirmed = true)))

    /** The ids of the sessions that can still be refreshed; the refresh token is the id. */
    val sessions: MutableList<String> = CopyOnWriteArrayList()
    val calls: MutableList<String> = CopyOnWriteArrayList()

    /** The text of the last message sent to anybody. */
    @Volatile
    var lastMail = ""
        private set

    @Volatile
    var broken = false

    /** The server names the caller's session, the last one, as the client hopes it will. */
    @Volatile
    var tellsCurrentSession = false

    /** Answers that are kept back until they are completed, by path. The server has done its work by then. */
    val held: MutableMap<String, CompletableDeferred<Unit>> = Collections.synchronizedMap(mutableMapOf())

    /** Mailed token to the address it belongs to. */
    private val mailed = mutableMapOf<String, String>()

    fun newId() = UUID.randomUUID().toString()

    fun newToken() = (newId() + newId()).replace("-", "").take(43)

    val engine = MockEngine { request ->
        val path = request.url.encodedPath.removePrefix("/api/v1/identity")
        val body = request.body.toByteArray().decodeToString()
        val email = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer access:")
        calls += "${request.method.value} $path"
        fun field(name: String) = Regex(""""$name":"([^"]*)"""").find(body)?.groupValues?.get(1).orEmpty()

        val answer = when {
            broken -> respond("", HttpStatusCode.InternalServerError)
            // Guest access is on. The app asks only with optional accounts.
            path.endsWith("/guest-access") -> json("""{"enabled":true,"content":[]}""")
            path == "/register" -> register(field("email"), field("password"))
            path == "/resend-confirmation" -> {
                if (users[field("email")]?.confirmed == false) mail(field("email"), "confirm-email")
                accepted()
            }
            path == "/forgot-password" -> {
                if (field("email") in users) mail(field("email"), "reset-password")
                accepted()
            }
            path == "/confirm-email" -> withMailedToken(field("userId"), field("token")) { it.confirmed = true }
            path == "/reset-password" -> withMailedToken(field("userId"), field("token")) {
                it.password = field("newPassword")
                it.confirmed = true
                sessions.clear()
            }
            path == "/login" -> login(field("email"), field("password"))
            path == "/refresh" && field("refreshToken") !in sessions -> problem(401, "auth.invalid_refresh_token")
            path == "/refresh" -> problem(500, "test.unexpected_refresh")
            users[email] == null -> respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            path == "/me" -> json("""{"id":"${users[email]!!.id}","email":"$email","emailConfirmed":true}""")
            path == "/logout" -> noContent { sessions -= field("refreshToken") }
            path == "/me/sessions" -> json(sessions.joinToString(",", "[", "]") {
                """{"id":"$it","current":${tellsCurrentSession && it == sessions.last()},"lastActiveAt":"2026-03-09T12:00:00.1234567+00:00","expiresAt":"2026-04-08T12:00:00+00:00"}"""
            })
            path.startsWith("/me/sessions/") ->
                if (sessions.remove(path.substringAfterLast('/'))) noContent() else problem(404, "identity.session.not_found")
            field("currentPassword") != users[email]!!.password ->
                problem(400, "auth.current_password_invalid", """"errors":{"currentPassword":["Text of the server"]}""")
            path == "/change-password" -> noContent {
                users[email]!!.password = field("newPassword")
                sessions.clear()
            }
            path == "/delete-account" -> noContent {
                users -= email!!
                sessions.clear()
            }
            else -> error("Unknown address $path")
        }
        held[path]?.await()
        answer
    }

    private fun MockRequestHandleScope.register(email: String, password: String): HttpResponseData = when {
        email.endsWith(DISPOSABLE_DOMAIN) ->
            problem(400, "auth.email.disposable", """"errors":{"email":["Text of the server"]}""")
        email in users -> accepted().also { lastMail = "You already have an account." }
        else -> {
            users[email] = User(password, confirmed = false)
            mail(email, "confirm-email")
            accepted()
        }
    }

    private fun MockRequestHandleScope.login(email: String, password: String): HttpResponseData {
        val user = users[email]?.takeIf { it.password == password } ?: return problem(401, "auth.invalid_credentials")
        if (!user.confirmed) return problem(403, "auth.email_not_confirmed")
        val session = newId().also { sessions += it }
        return json("""{"accessToken":"access:$email","refreshToken":"$session"}""")
    }

    private fun mail(email: String, endpoint: String) {
        val token = newToken()
        mailed.values.remove(email)
        mailed[token] = email
        lastMail = "Please go on.\n\nPOST /api/v1/identity/$endpoint\n  userId: ${users.getValue(email).id}\n  token:  $token\n\nValid once."
    }

    private fun MockRequestHandleScope.withMailedToken(userId: String, token: String, change: (User) -> Unit): HttpResponseData {
        val user = users[mailed[token]]?.takeIf { it.id == userId } ?: return problem(400, "auth.invalid_token")
        mailed -= token
        return noContent { change(user) }
    }

    private fun MockRequestHandleScope.accepted() = json("""{"message":"Text of the server"}""", HttpStatusCode.Accepted)

    private fun MockRequestHandleScope.noContent(change: () -> Unit = {}): HttpResponseData {
        change()
        return respond("", HttpStatusCode.NoContent)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(status: Int, code: String, more: String? = null) = respond(
        listOfNotNull(""""status":$status,"code":"$code"""", more).joinToString(",", "{", "}"),
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, "application/problem+json"),
    )

    companion object {
        const val OLD_USER = "user@example.test"
        const val OLD_PASSWORD = "the old password"
        const val DISPOSABLE_DOMAIN = "temporary.example.test"
    }
}

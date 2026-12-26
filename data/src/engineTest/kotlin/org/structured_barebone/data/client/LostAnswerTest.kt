package org.structured_barebone.data.client

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * The engine below the client has rules of its own for a connection that breaks, which a mock engine cannot show. This
 * server reads every request; it answers a GET and closes the connection without an answer for everything else.
 */
class LostAnswerTest {
    private val received = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val connection = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    connection.use {
                        val lines = it.getInputStream().bufferedReader()
                        while (true) {
                            val request = generateSequence { lines.readLine()?.ifEmpty { null } }.toList().firstOrNull() ?: break
                            received += request.substringBefore(' ')
                            if (!request.startsWith("GET")) break
                            it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray())
                        }
                    }
                }
            }
        }
    }

    @AfterTest
    fun closeServer() = server.close()

    @Test
    fun no_engine_repeats_a_change_by_itself() = runBlocking {
        val url = "http://127.0.0.1:${server.localPort}/items/1"
        createHttpClient(HttpClientOptions(retryBaseDelayMillis = 1, retryJitterMillis = 0)).use { client ->
            // A kept connection first: engines repeat a request on a new one when an old one turns out to be closed.
            suspend fun afterAnAnswer(change: suspend () -> Unit) {
                assertEquals("ok", client.get(url).bodyAsText())
                assertFails { change() }
            }
            afterAnAnswer { client.put(url) { header(HttpHeaders.IfMatch, "\"3\""); setBody("{}") } }
            afterAnAnswer { client.delete(url) { header(HttpHeaders.IfMatch, "\"3\"") } }
            afterAnAnswer { client.post(url) { setBody("{}") } }
            afterAnAnswer { client.post(url) }
        }

        assertEquals(listOf("PUT", "DELETE", "POST", "POST"), received.filter { it != "GET" })
    }
}

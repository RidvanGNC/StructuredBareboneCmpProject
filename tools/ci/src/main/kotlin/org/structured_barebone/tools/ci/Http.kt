package org.structured_barebone.tools.ci

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/** Public registry access. A source that cannot be read throws [IOException]: "not read" must never look like "up to date". */
object Http {
    private const val ATTEMPTS = 3
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()

    /** Body text, or null for 404. */
    fun get(url: String): String? = send(url) { GET() }?.body()

    fun post(url: String, json: String): String =
        send(url) { header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)) }?.body()
            ?: throw IOException("$url: not found")

    /** Last-Modified of [url], or null when the resource or the header is missing. */
    fun lastModified(url: String): Instant? =
        send(url) { method("HEAD", HttpRequest.BodyPublishers.noBody()) }?.headers()?.firstValue("Last-Modified")?.orElse(null)
            ?.let { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }

    private fun send(url: String, configure: HttpRequest.Builder.() -> HttpRequest.Builder): HttpResponse<String>? {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
            .header("User-Agent", "dependency-maintenance").configure().build()
        var problem = ""
        repeat(ATTEMPTS) { attempt ->
            if (attempt > 0) Thread.sleep(1500L * attempt)
            try {
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                when (response.statusCode()) {
                    200 -> return response
                    404 -> return null
                    else -> problem = "HTTP ${response.statusCode()}"
                }
            } catch (e: IOException) {
                problem = "${e.javaClass.simpleName}: ${e.message}"
            }
        }
        throw IOException("$url: $problem")
    }
}

/** Maps in parallel, keeps the order and rethrows the first failure. */
fun <T, R> List<T>.parallelMap(threads: Int = 8, transform: (T) -> R): List<R> {
    if (isEmpty()) return emptyList()
    val pool = Executors.newFixedThreadPool(threads.coerceAtMost(size))
    try {
        return map { pool.submit(Callable { transform(it) }) }.map { it.get() }
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    } finally {
        pool.shutdownNow()
    }
}

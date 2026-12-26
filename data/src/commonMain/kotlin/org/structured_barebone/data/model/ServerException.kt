package org.structured_barebone.data.model

/**
 * A non-success HTTP response, with the parsed problem document when the body contained one.
 *
 * @property retryAfterSeconds the `Retry-After` header, if the server sent one.
 */
class ServerException(
    val status: Int,
    val problem: ProblemDetails? = null,
    val retryAfterSeconds: Long? = null,
) : Exception("HTTP $status" + (problem?.code?.let { " ($it)" } ?: ""))

package org.structured_barebone.data.client

/** Receives every entry of [AppLog]. Texts and causes are already free of secrets; see [redactSecrets]. */
fun interface LogSink {
    fun log(level: AppLog.Level, message: String, cause: Throwable?)
}

/**
 * The one log of the app. It is silent unless the host or a product listens: [debug] prints to the console, [sink]
 * passes the entries on, for example to an error-report service. Both get redacted entries only.
 */
object AppLog {
    /** [WARNING]: the app goes on, but something did not work. [ERROR]: a mistake in the app or its set-up. */
    enum class Level { DEBUG, WARNING, ERROR }

    /** Prints every entry, for debug builds. It also switches the network log on. */
    var debug: Boolean = false

    /** Also active in release builds. It is called on the thread that logs and must not block. */
    var sink: LogSink? = null

    fun d(message: String) = write(Level.DEBUG, message, null)

    fun w(message: String, cause: Throwable? = null) = write(Level.WARNING, message, cause)

    fun e(message: String, cause: Throwable? = null) = write(Level.ERROR, message, cause)

    private fun write(level: Level, message: String, cause: Throwable?) {
        val target = sink
        if (!debug && target == null) return
        val safeMessage = redactSecrets(message)
        val safeCause = cause?.withoutSecrets()
        if (debug) println("$level $safeMessage" + safeCause?.let { "\n" + it.stackTraceToString() }.orEmpty())
        try {
            target?.log(level, safeMessage, safeCause)
        } catch (_: Exception) {
            // A broken sink must not break what is being logged.
        }
    }
}

/** Stands in for a failure whose texts contained secrets. [originalTrace] is its redacted stack trace with all causes. */
class RedactedException(message: String, val originalTrace: String) : Exception(message)

/** The failure itself, with its stack trace, unless one of its texts (or of its causes) contains a secret. */
internal fun Throwable.withoutSecrets(): Throwable {
    val trace = stackTraceToString()
    val safeTrace = redactSecrets(trace)
    return if (safeTrace == trace) this else RedactedException(redactSecrets(toString()), safeTrace)
}

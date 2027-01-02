package org.structured_barebone.tools.ci

import java.io.File
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ProcessResult(val code: Int, val output: String)

/** Runs [command] in [dir] and returns its exit code with stdout and stderr merged (trimmed). */
fun capture(dir: File, vararg command: String): ProcessResult = try {
    val process = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).start()
    process.outputStream.close()
    val output = process.inputStream.bufferedReader().readText()
    ProcessResult(process.waitFor(), output.trim())
} catch (e: java.io.IOException) {
    ProcessResult(127, e.message.orEmpty())
}

/**
 * Runs [command] in [dir], writes every output line to [log] and echoes the lines [echo] selects.
 * Returns the exit code (124 after [timeout], 127 when the program cannot start).
 */
fun stream(
    dir: File,
    command: List<String>,
    log: File,
    environment: Map<String, String?> = emptyMap(),
    stdin: String? = null,
    timeout: Duration = Duration.ofHours(6),
    echo: (String) -> Boolean = { false },
): Int {
    log.absoluteFile.parentFile.mkdirs()
    return try {
        val builder = ProcessBuilder(command).directory(dir).redirectErrorStream(true)
        environment.forEach { (key, value) -> if (value == null) builder.environment().remove(key) else builder.environment()[key] = value }
        val process = builder.start()
        val reader = thread {
            log.bufferedWriter().use { writer ->
                process.inputStream.bufferedReader().forEachLine { line ->
                    writer.appendLine(line)
                    writer.flush()
                    if (echo(line)) println("  $line")
                }
            }
        }
        process.outputStream.use { out -> stdin?.let { out.write(it.toByteArray()) } }
        val finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
        if (!finished) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
        }
        reader.join(Duration.ofSeconds(30).toMillis())
        if (finished) process.exitValue() else 124.also { log.appendText("timed out after ${timeout.toMinutes()} minutes\n") }
    } catch (e: java.io.IOException) {
        log.appendText("cannot start ${command.first()}: ${e.message}\n")
        127
    }
}

fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

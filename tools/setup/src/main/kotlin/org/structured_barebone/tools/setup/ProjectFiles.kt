package org.structured_barebone.tools.setup

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.TreeMap

/** Stops a command with a message for the user. Commands throw it before they write anything. */
class SetupError(message: String) : Exception(message)

/**
 * The files of a project in memory, by path with `/`. A command changes this copy and writes it at the end, when every
 * check has passed. Text is read with `\n` and written with the line ending the file had; other files keep their bytes.
 */
class ProjectFiles private constructor(private val entries: TreeMap<String, Entry>) {
    /** [text] is null for a file that is not text. */
    private class Entry(val bytes: ByteArray, val text: String?, val crlf: Boolean)

    val paths: List<String> get() = entries.keys.toList()

    fun copy() = ProjectFiles(TreeMap(entries))

    /** The text of a file, or null when there is none or it is not text. */
    fun textOrNull(path: String): String? = entries[path]?.text

    fun text(path: String): String = textOrNull(path) ?: throw SetupError("$path not found")

    fun bytes(path: String): ByteArray = entries.getValue(path).bytes

    /** Every text file with its path. */
    fun texts(): List<Pair<String, String>> = entries.mapNotNull { (path, entry) -> entry.text?.let { path to it } }

    fun write(path: String, text: String) {
        val old = entries[path]
        if (old?.text == text) return
        val crlf = old?.crlf ?: (path.endsWith(".cmd") || path.endsWith(".bat"))
        entries[path] = Entry((if (crlf) text.replace("\n", "\r\n") else text).toByteArray(), text, crlf)
    }

    fun rename(from: String, to: String) {
        if (from == to) return
        val entry = entries.remove(from) ?: throw SetupError("$from not found")
        if (entries.put(to, entry) != null) throw SetupError("Two files would become $to")
    }

    fun existsIn(directory: String): Boolean = entries.ceilingKey("$directory/")?.startsWith("$directory/") == true

    /** Deletes a file or a folder with everything in it. */
    fun delete(path: String) {
        entries.keys.removeAll { it == path || it.startsWith("$path/") }
    }

    /** Writes everything into [directory], which must not exist or be empty. After a failure it is as before. */
    fun writeNew(directory: File) {
        val existed = directory.isDirectory
        if (directory.exists() && directory.list().orEmpty().isNotEmpty()) throw SetupError("$directory is not empty")
        try {
            entries.forEach { (path, entry) -> File(directory, path).writeEntry(entry) }
        } catch (e: IOException) {
            if (existed) directory.listFiles().orEmpty().forEach { it.deleteRecursively() } else directory.deleteRecursively()
            throw SetupError("$directory could not be written, nothing was kept: ${e.message}")
        }
    }

    /** Brings the folder these files were read from up to date; [before] is what was read. After a failure it is as before. */
    fun writeChanges(root: File, before: ProjectFiles) {
        val changed = changes(before)
        try {
            changed.forEach { apply(root, it.path) }
        } catch (e: IOException) {
            changed.forEach {
                try {
                    before.apply(root, it.path)
                } catch (_: IOException) {
                    // The others are still taken back.
                }
            }
            throw SetupError("The change was taken back: ${e.message}")
        }
    }

    private fun apply(root: File, path: String) {
        val file = File(root, path)
        val entry = entries[path]
        if (entry != null) file.writeEntry(entry) else if (file.exists() && !file.delete()) throw IOException("cannot delete $file")
    }

    private fun File.writeEntry(entry: Entry) {
        if (!parentFile.isDirectory && !parentFile.mkdirs()) throw IOException("cannot create $parentFile")
        writeBytes(entry.bytes)
        // Git does not tell Windows about this bit; whoever runs these on Linux or macOS needs it.
        if (name == "gradlew" || extension == "sh") setExecutable(true)
    }

    fun changes(before: ProjectFiles): List<Change> = (entries.keys + before.entries.keys).toSortedSet()
        .filterNot { path -> entries[path]?.bytes.contentEquals(before.entries[path]?.bytes) }
        .map { Change(it, before.entries[it]?.let { old -> old.text.orEmpty() }, entries[it]?.let { new -> new.text.orEmpty() }) }

    companion object {
        private val IGNORED_DIRECTORIES = setOf("build", ".git", ".gradle", ".kotlin", ".idea", ".fleet", ".claude", "xcuserdata")

        fun of(files: Map<String, String>) = ProjectFiles(files.mapValuesTo(TreeMap()) { read(it.value.toByteArray()) })

        /** What lies in the folder now, without build output and the files of tools. */
        fun inFolder(root: File) = read(
            root,
            root.walkTopDown().onEnter { it == root || it.name !in IGNORED_DIRECTORIES }
                .filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toList(),
        )

        fun read(root: File, paths: List<String>) =
            ProjectFiles(paths.associateWithTo(TreeMap()) { read(File(root, it).readBytes()) })

        private fun read(bytes: ByteArray): Entry {
            val text = decode(bytes) ?: return Entry(bytes, null, false)
            val lines = text.count { it == '\n' }
            val crlf = lines > 0 && Regex("\r\n").findAll(text).count() == lines
            return Entry(bytes, if (crlf) text.replace("\r\n", "\n") else text, crlf)
        }

        private fun decode(bytes: ByteArray): String? = if (bytes.contains(0)) null else try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}

/** A file that is new ([before] is null), gone ([after] is null) or different. */
class Change(val path: String, val before: String?, val after: String?) {
    /** For the plan a command prints: one line per file, and the changed lines of an edited one. */
    fun describe(): String = when {
        before == null -> "+ $path"
        after == null -> "- $path"
        else -> {
            val old = before.lines()
            val new = after.lines()
            (listOf("~ $path") + (old - new.toSet()).map { "    - ${it.trim()}" } + (new - old.toSet()).map { "    + ${it.trim()}" })
                .joinToString("\n")
        }
    }
}

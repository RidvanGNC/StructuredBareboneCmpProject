package org.structured_barebone.tools.setup

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectFilesTest {
    private val root = createTempDirectory("project-files-test").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun file(path: String, content: ByteArray) = File(root, path).apply { parentFile.mkdirs(); writeBytes(content) }

    @Test
    fun anEditKeepsTheLineEndingOfTheFile() {
        file("windows.txt", "a\r\nb\r\n".toByteArray())
        file("unix.txt", "a\nb\n".toByteArray())
        val before = ProjectFiles.inFolder(root)
        val after = before.copy()
        after.paths.forEach { after.write(it, after.text(it).replace("b", "c")) }

        after.writeChanges(root, before)

        assertEquals("a\r\nc\r\n", File(root, "windows.txt").readText())
        assertEquals("a\nc\n", File(root, "unix.txt").readText())
    }

    @Test
    fun filesNobodyEditsKeepEveryByte() {
        val image = byteArrayOf(0x50, 0, 0x0D, 0x0A, 0x7F)
        val mixed = "a\r\nb\nc".toByteArray()
        val latin = byteArrayOf(0x61, 0xE7.toByte())
        file("image.png", image)
        file("mixed.txt", mixed)
        file("latin.txt", latin)
        val files = ProjectFiles.inFolder(root)
        val copy = File(root, "build/copy")

        files.writeNew(copy)

        assertNull(files.textOrNull("image.png"))
        assertNull(files.textOrNull("latin.txt"))
        assertContentEquals(image, File(copy, "image.png").readBytes())
        assertContentEquals(mixed, File(copy, "mixed.txt").readBytes())
        assertContentEquals(latin, File(copy, "latin.txt").readBytes())
    }

    @Test
    fun aNewProjectNeedsAnEmptyFolder() {
        file("target/notes.txt", byteArrayOf())

        assertFailsWith<SetupError> { ProjectFiles.of(mapOf("a" to "b")).writeNew(File(root, "target")) }

        assertEquals(listOf("notes.txt"), File(root, "target").list()?.toList())
    }

    @Test
    fun aFailureLeavesNothingHalfWritten() {
        // The folder of the second file cannot be made, because the first file has its name.
        val impossible = ProjectFiles.of(mapOf("a" to "text", "a/b" to "text"))
        val target = File(root, "target")

        assertFailsWith<SetupError> { impossible.writeNew(target) }
        assertFalse(target.exists())

        target.mkdirs()
        assertFailsWith<SetupError> { impossible.writeNew(target) }
        assertTrue(target.isDirectory && target.list().orEmpty().isEmpty())
    }

    @Test
    fun aChangeThatFailsIsTakenBack() {
        file("a", "old".toByteArray())
        val before = ProjectFiles.inFolder(root)
        val after = before.copy()
        after.write("a", "new")
        after.write("a/b", "impossible")

        assertFailsWith<SetupError> { after.writeChanges(root, before) }

        assertEquals("old", File(root, "a").readText())
    }
}

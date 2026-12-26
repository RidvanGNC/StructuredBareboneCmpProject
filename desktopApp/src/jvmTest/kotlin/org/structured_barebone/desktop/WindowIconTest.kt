package org.structured_barebone.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowIconTest {
    /** The Windows installer needs an .ico file, so the same file must work for the window. */
    @Test
    fun an_ico_file_is_shown_in_its_largest_size() {
        val images = listOf(16, 64).map { it to png(it) }
        val header = ByteBuffer.allocate(6 + 16 * images.size).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0).putShort(1).putShort(images.size.toShort())
        var offset = header.capacity()
        images.forEach { (size, bytes) ->
            header.put(size.toByte()).put(size.toByte()).putShort(0).putShort(1).putShort(32).putInt(bytes.size).putInt(offset)
            offset += bytes.size
        }

        val icon = decodeIcon(images.fold(header.array()) { file, (_, bytes) -> file + bytes })

        assertEquals(64f, icon.intrinsicSize.width)
    }

    private fun png(size: Int): ByteArray = ByteArrayOutputStream()
        .also { ImageIO.write(BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()
}

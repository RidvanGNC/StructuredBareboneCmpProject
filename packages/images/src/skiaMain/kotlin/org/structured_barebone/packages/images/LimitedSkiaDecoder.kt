package org.structured_barebone.packages.images

import coil3.decode.Decoder
import coil3.decode.SkiaImageDecoder
import okio.IOException
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.impl.use

/**
 * Skia decodes an image in full before it makes the small version that is shown, so a small file with huge dimensions
 * could take all the memory. The header tells the dimensions; an image beyond [MAX_PIXELS] is refused.
 */
internal actual val platformDecoders: List<Decoder.Factory> = listOf(
    Decoder.Factory { result, options, _ ->
        Decoder {
            val bytes = result.source.source().peek().readByteArray()
            val pixels = Codec.makeFromData(Data.makeFromBytes(bytes)).use { it.width.toLong() * it.height }
            if (pixels > MAX_PIXELS) throw IOException("The image has $pixels pixels, more than $MAX_PIXELS")
            SkiaImageDecoder(result.source, options).decode()
        }
    },
)

/** A photo of a phone has 12 to 50 million. */
private const val MAX_PIXELS = 64_000_000L

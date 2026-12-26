package org.structured_barebone.packages.images

import android.content.Context
import coil3.decode.Decoder
import okio.Path.Companion.toOkioPath
import org.koin.core.scope.Scope

internal actual fun Scope.imagePlatform(): ImagePlatform {
    val context = get<Context>()
    return ImagePlatform(context, context.cacheDir.resolve(CACHE_FOLDER).toOkioPath())
}

/** Android reads the dimensions first and decodes a smaller version of a large image. */
internal actual val platformDecoders: List<Decoder.Factory> = emptyList()

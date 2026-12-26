package org.structured_barebone.packages.images

import coil3.PlatformContext
import coil3.decode.Decoder
import okio.Path
import org.koin.core.scope.Scope

/**
 * What the image loader needs from the platform.
 *
 * @property folder cache folder of this app alone; null keeps images in memory only.
 * @property release gives the folder free again.
 */
internal class ImagePlatform(val context: PlatformContext, val folder: Path?, val release: () -> Unit = {})

internal expect fun Scope.imagePlatform(): ImagePlatform

/** Decoders asked before those of Coil. */
internal expect val platformDecoders: List<Decoder.Factory>

internal const val CACHE_FOLDER = "images"

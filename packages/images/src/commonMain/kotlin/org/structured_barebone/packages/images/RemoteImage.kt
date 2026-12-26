package org.structured_barebone.packages.images

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.packages.images.resources.Res
import org.structured_barebone.packages.images.resources.ic_image_unavailable
import org.structured_barebone.packages.images.resources.image_unavailable
import org.structured_barebone.theme.IconSize
import org.structured_barebone.theme.LocalExtendedColors
import org.structured_barebone.theme.LocalReduceMotion
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_retry

/**
 * An image from a server. Its size comes from [modifier] and [aspectRatio] alone, so nothing around it moves when the
 * placeholder gives way to the image or to the error state.
 *
 * @param address null when the record has no image; that looks like an image that could not be loaded.
 * @param contentDescription what the image shows, for screen readers; null only when it is decoration.
 * @param aspectRatio width divided by height. A [modifier] that fixes both sides wins.
 * @param retryOnTap a tap on the error state loads the image again. Leave it off inside a row that is clickable itself.
 */
@Composable
fun RemoteImage(
    address: ImageAddress?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 1f,
    contentScale: ContentScale = ContentScale.Crop,
    shape: Shape = MaterialTheme.shapes.small,
    retryOnTap: Boolean = false,
) {
    val content = address?.let { it.key ?: it.url }
    var attempt by remember(content) { mutableIntStateOf(0) }
    var failed by remember(content, attempt) { mutableStateOf(false) }
    // The data was loaded again and brought a new address, before or after the old one failed.
    val tried = remember(content, attempt) { address?.url }
    LaunchedEffect(address?.url, failed) { if (failed && address?.url != tried) attempt++ }

    val unavailable = address == null || failed
    val unavailableText = stringResource(Res.string.image_unavailable)
    val offersRetry = failed && retryOnTap
    val retry = if (offersRetry) {
        Modifier.clickable(onClickLabel = stringResource(UiRes.string.action_retry), role = Role.Button) { attempt++ }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(shape)
            .then(retry)
            .imageSemantics(
                // A button needs a name, even in place of a decoration.
                description = contentDescription ?: unavailableText.takeIf { offersRetry },
                problem = unavailableText.takeIf { unavailable },
                isButton = offersRetry,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (address != null) {
            key(content, attempt) { LoadedImage(address, contentScale) { failed = it } }
        }
        if (unavailable) {
            Box(Modifier.fillMaxSize().background(LocalExtendedColors.current.skeleton), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(Res.drawable.ic_image_unavailable),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(IconSize.md),
                )
            }
        }
    }
}

/** Loads the [address] it was first called with; a new signature for the same content must not load it again. */
@Composable
private fun LoadedImage(address: ImageAddress, contentScale: ContentScale, onResult: (failed: Boolean) -> Unit) {
    val images = koinInject<RemoteImages>()
    val fade = !LocalReduceMotion.current
    val request = remember(images) { images.request(address, fade) }
    AsyncImage(
        model = request,
        contentDescription = null,
        imageLoader = images.loader,
        modifier = Modifier.fillMaxSize(),
        placeholder = ColorPainter(LocalExtendedColors.current.skeleton),
        onSuccess = { onResult(false) },
        onError = { state: AsyncImagePainter.State.Error ->
            AppLog.d("An image could not be loaded: ${state.result.throwable}")
            onResult(true)
        },
        contentScale = contentScale,
    )
}

/** Without a [description] the image is decoration, and so is its error state. */
private fun Modifier.imageSemantics(description: String?, problem: String?, isButton: Boolean): Modifier =
    if (description == null) this
    else semantics {
        contentDescription = description
        if (!isButton) role = Role.Image
        if (problem != null) stateDescription = problem
    }

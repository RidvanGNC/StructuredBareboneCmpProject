package org.structured_barebone.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import org.structured_barebone.theme.AppLayout
import org.structured_barebone.theme.LocalReduceMotion
import org.structured_barebone.theme.Spacing

/** A gray area in place of content that is loading; [modifier] gives it the size of that content. */
@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    content: @Composable () -> Unit = {},
) {
    val alpha by skeletonAlpha()
    Box(
        modifier
            .graphicsLayer { this.alpha = alpha }
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = BLOCK_ALPHA), shape),
    ) { content() }
}

/** A [SkeletonBlock] exactly as high as one line of text in [style], also with a larger system font. */
@Composable
fun SkeletonLine(style: TextStyle, widthFraction: Float, modifier: Modifier = Modifier) {
    SkeletonBlock(modifier.fillMaxWidth(widthFraction)) { Text(BLANK, style = style) }
}

/** The skeleton of a [ListRow] with the same height; keep [subtitle] and [leading] the same as in the real row. */
@Composable
fun ListRowSkeleton(
    modifier: Modifier = Modifier,
    subtitle: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppLayout.minTouchTarget)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            SkeletonLine(MaterialTheme.typography.bodyLarge, TITLE_WIDTH)
            if (subtitle) SkeletonLine(MaterialTheme.typography.bodyMedium, SUBTITLE_WIDTH)
        }
    }
}

/** Pulses, unless the user asked for less motion. */
@Composable
private fun skeletonAlpha(): State<Float> {
    if (LocalReduceMotion.current) return remember { mutableFloatStateOf(1f) }
    return rememberInfiniteTransition().animateFloat(
        initialValue = 1f,
        targetValue = PULSE_ALPHA,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
    )
}

private const val BLANK = " "
private const val TITLE_WIDTH = 0.6f
private const val SUBTITLE_WIDTH = 0.4f

/** Translucent, so a block is visible on the page as well as on a card. */
private const val BLOCK_ALPHA = 0.14f
private const val PULSE_ALPHA = 0.4f
private const val PULSE_MILLIS = 900

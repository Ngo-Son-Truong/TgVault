package com.tgvault.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Midnight-cobalt canvas with low-contrast ambient light pools from the TeleVault design. */
@Composable
fun Modifier.liquidBackdrop(): Modifier {
    val background = MaterialTheme.colorScheme.background
    val dark = background.luminance() < 0.5f
    return drawBehind {
        drawRect(background)
        val glowAlpha = if (dark) 0.26f else 0.075f
        val pool = size.minDimension * 0.82f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF5F8BFF).copy(alpha = glowAlpha), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.08f),
                radius = pool,
            ),
            radius = pool,
            center = Offset(size.width * 0.12f, size.height * 0.08f),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF38BDF8).copy(alpha = glowAlpha * 0.72f), Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.28f),
                radius = pool * 0.86f,
            ),
            radius = pool * 0.86f,
            center = Offset(size.width * 0.92f, size.height * 0.28f),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF6366F1).copy(alpha = glowAlpha * 0.7f), Color.Transparent),
                center = Offset(size.width * 0.8f, size.height * 0.76f),
                radius = pool,
            ),
            radius = pool,
            center = Offset(size.width * 0.8f, size.height * 0.76f),
        )
    }
}

/** Frosted-glass approximation: translucent midnight fill, specular rim and soft shadow. */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 10.dp,
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fill =
        if (dark) {
            Color(0xFF121622).copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
        }
    val rim =
        if (dark) {
            Color.White.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        }
    return this
        .shadow(elevation, shape, clip = false)
        .clip(shape)
        .background(fill)
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (dark) 0.105f else 0.38f),
                    Color.White.copy(alpha = if (dark) 0.025f else 0.12f),
                    Color.White.copy(alpha = if (dark) 0.065f else 0.24f),
                ),
            ),
        )
        .border(1.dp, rim, shape)
}

@Composable
fun LiquidBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().liquidBackdrop(), content = content)
}

package com.nxthub.wabridge.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nxthub.wabridge.R

@Composable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Soft aurora behind the whole app: the "glass" cards frost whatever is behind them. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val dark = isDarkSurface()
    val base = if (dark) listOf(Color(0xFF06141A), Color(0xFF0A2229), Color(0xFF110D27))
    else listOf(Color(0xFFDDF7EF), Color(0xFFE4EEFF), Color(0xFFF1EAFD))
    val glowA = if (dark) Color(0x6617D6A5) else Color(0x8842E8B4)
    val glowB = if (dark) Color(0x668A5CFF) else Color(0x77B79CFF)
    val glowC = if (dark) Color(0x552F80ED) else Color(0x6657B8FF)
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(base, start = Offset(0f, 0f), end = Offset(w, h)))
        fun glow(color: Color, cx: Float, cy: Float, r: Float) {
            drawCircle(
                brush = Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r,
                center = Offset(cx, cy)
            )
        }
        glow(glowA, w * 0.10f, h * 0.08f, w * 0.95f)
        glow(glowB, w * 0.95f, h * 0.92f, w * 1.0f)
        glow(glowC, w * 0.98f, h * 0.38f, w * 0.7f)
    }
}

/**
 * A frosted-glass card: translucent tinted fill, a bright edge that fades around the corner, no shadow.
 * Drop-in replacement for Material's Card (the old colors/elevation arguments are accepted and ignored).
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color? = null,
    colors: CardColors? = null,
    elevation: CardElevation? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = isDarkSurface()
    val base = tint ?: MaterialTheme.colorScheme.surface
    val fill = Brush.linearGradient(
        listOf(base.copy(alpha = if (dark) 0.50f else 0.80f), base.copy(alpha = if (dark) 0.28f else 0.50f))
    )
    val edge = Brush.linearGradient(
        listOf(Color.White.copy(alpha = if (dark) 0.34f else 0.95f), Color.White.copy(alpha = if (dark) 0.06f else 0.25f))
    )
    Card(
        modifier = modifier.background(fill, shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, edge),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content
    )
}

/** The WABridge logo: a glass chat bubble with a bridge and a forward arrow, on a gradient tile. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF14D9A5), Color(0xFF0C9FA8), Color(0xFF2F5FE0))))
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.8f), Color.White.copy(alpha = 0.1f))),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_logo_mark),
            contentDescription = "WABridge logo",
            modifier = Modifier.fillMaxSize(0.82f)
        )
    }
}

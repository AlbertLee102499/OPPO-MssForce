package io.xswl.mssforce.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.xswl.mssforce.ui.LocalPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 缓慢流动的极光背景。被 layerBackdrop 录制后，上层的玻璃会折射它。
 * 只在绘制阶段读取动画值，不会触发重组。
 */
@Composable
fun Aurora(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val t by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(36_000, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(p.baseTop, p.baseBottom)))
        val w = size.width
        val h = size.height
        p.blobs.forEachIndexed { i, c ->
            val a = (t + i * 0.27f) * 2f * PI.toFloat()
            val dir = if (i % 2 == 0) 1f else -1f
            val cx = w * (0.5f + 0.42f * cos(a * dir))
            val cy = h * (0.12f + 0.26f * i + 0.07f * sin(a * 2f))
            val r = w * (0.62f + 0.12f * sin(a + i))
            drawCircle(
                Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(cx, cy), r),
                radius = r,
                center = Offset(cx, cy),
            )
        }
    }
}

/** 主卡片：模糊 + 透镜折射 + 边缘高光。 */
fun Modifier.glassCard(
    backdrop: Backdrop,
    surface: Color,
    shadow: Color,
    corner: Dp = 28.dp,
    lens: Boolean = true,
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { RoundedRectangle(corner) },
    effects = {
        vibrancy()
        blur(18.dp.toPx())
        if (lens) lens(12.dp.toPx(), 24.dp.toPx())
    },
    highlight = { Highlight.Default },
    shadow = { Shadow(radius = 28.dp, color = shadow) },
    onDrawSurface = { drawRect(surface) },
)

@Composable
fun GlassCard(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    corner: Dp = 28.dp,
    lens: Boolean = true,
    surface: Color = LocalPalette.current.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(backdrop, surface, p.shadow, corner, lens),
        content = content,
    )
}

/** 圆形玻璃小按钮（返回、移除）。 */
@Composable
fun GlassCircle(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        modifier
            .size(size)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(8.dp.toPx())
                    lens(6.dp.toPx(), 12.dp.toPx())
                },
                shadow = { Shadow(radius = 12.dp, color = p.shadow) },
                onDrawSurface = {
                    drawRect(if (tint == Color.Unspecified) p.surface else tint)
                },
            )
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(0.6.dp)
            .background(LocalPalette.current.hairline)
    )
}

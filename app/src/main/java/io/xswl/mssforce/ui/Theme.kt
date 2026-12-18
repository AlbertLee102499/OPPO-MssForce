package io.xswl.mssforce.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class Palette(
    val dark: Boolean,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    /** 玻璃表面叠加色 */
    val surface: Color,
    val surfaceSelected: Color,
    val hairline: Color,
    val accent: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    val baseTop: Color,
    val baseBottom: Color,
    val blobs: List<Color>,
    val shadow: Color,
)

val DarkPalette = Palette(
    dark = true,
    text = Color(0xFFF5F7FF),
    textDim = Color(0xB3E4E9FF),
    textFaint = Color(0x73E4E9FF),
    surface = Color(0x1FFFFFFF),
    surfaceSelected = Color(0x553D7BFF),
    hairline = Color(0x22FFFFFF),
    accent = Color(0xFF4C8DFF),
    ok = Color(0xFF34D399),
    warn = Color(0xFFFFB547),
    danger = Color(0xFFFF6B7A),
    baseTop = Color(0xFF070B18),
    baseBottom = Color(0xFF0D1330),
    blobs = listOf(Color(0xCC3D6BFF), Color(0xB39B5CFF), Color(0x9926C6C0), Color(0x99FF5C9A)),
    shadow = Color(0x40000000),
)

val LightPalette = Palette(
    dark = false,
    text = Color(0xFF0E1426),
    textDim = Color(0xB30E1426),
    textFaint = Color(0x730E1426),
    surface = Color(0x66FFFFFF),
    surfaceSelected = Color(0x664C8DFF),
    hairline = Color(0x1A0E1426),
    accent = Color(0xFF2F6BFF),
    ok = Color(0xFF0F9F6E),
    warn = Color(0xFFD97A00),
    danger = Color(0xFFE0354B),
    baseTop = Color(0xFFEAF0FF),
    baseBottom = Color(0xFFF6EEFF),
    blobs = listOf(Color(0xCC7FA6FF), Color(0xB3C59BFF), Color(0x9970E0D4), Color(0x99FFA3C4)),
    shadow = Color(0x1A1B2A55),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

@Composable
fun MssTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) DarkPalette else LightPalette
    CompositionLocalProvider(LocalPalette provides p, content = content)
}

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    color: Color = LocalPalette.current.text,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: TextUnit = TextUnit.Unspecified,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontSize = size, fontWeight = weight, lineHeight = lineHeight),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Glyph(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Image(icon, contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** 线条图标，24×24 网格，2dp 圆头描边。 */
object Icons {
    private fun stroke(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val Plus = stroke("plus", "M12 5v14", "M5 12h14")
    val Back = stroke("back", "M15 5l-7 7 7 7")
    val Close = stroke("close", "M7 7l10 10", "M17 7L7 17")
    val Check = stroke("check", "M5 12.5l4.5 4.5L19 7")
    val Search = stroke("search", "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13", "M15.5 15.5L20 20")
    val Edit = stroke("edit", "M4 20h4L18.5 9.5l-4-4L4 16v4z", "M13 7l4 4")
    val Warning = stroke("warn", "M12 4L2.8 19.5h18.4L12 4z", "M12 10v4.2", "M12 17v0.2")
    val Shield = stroke("shield", "M12 3l7 3v5.2c0 4.3-2.9 7.8-7 9.8-4.1-2-7-5.5-7-9.8V6l7-3z", "M8.8 12l2.2 2.2 4.2-4.4")
    val Wave = stroke("wave", "M3 12h2", "M7 8v8", "M11 5v14", "M15 9v6", "M19 11v2")
}

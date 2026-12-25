package app.ludo.p2p.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ludo.p2p.look.Dye as Vat
import app.ludo.p2p.look.Studio

private fun tiled(image: ImageBitmap) = ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))

/** Draw what follows once and keep the picture, instead of sewing it again for every frame that something else moves in. */
private fun Modifier.once(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** The dark table everything lies on, with the lamp's pool of light in the middle of it. */
@Composable
fun Modifier.table(): Modifier {
    val scale = LocalDensity.current.density
    val tile by produceState<ImageBitmap?>(null, scale) { value = Studio.table(scale) }
    return this.once().drawBehind {
        drawRect(Ink.Table)
        tile?.let { drawRect(tiled(it)) }
        drawRect(
            Brush.radialGradient(
                0f to Color(0x2E8F9BFF), 0.45f to Color(0x0A8F9BFF), 1f to Color(0x7A05061A),
                center = Offset(size.width * 0.46f, size.height * 0.42f), radius = size.maxDimension * 0.62f,
            ),
        )
    }
}

/** The game's own cloth, from one edge of the screen to the other. */
@Composable
fun Modifier.linen(): Modifier {
    val scale = LocalDensity.current.density
    val tile by produceState<ImageBitmap?>(null, scale) { value = Studio.linen(scale) }
    return this.once().drawBehind {
        drawRect(Ink.Kora)
        tile?.let { drawRect(tiled(it)) }
    }
}

/** Running stitch along any line. */
fun DrawScope.sewnLine(line: Path, colour: Color, thread: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(thread * 2.6f, thread * 2.2f))
    translate(thread * 0.25f, thread * 0.4f) { drawPath(line, Color.Black.copy(alpha = 0.34f), style = Stroke(thread, cap = StrokeCap.Round, pathEffect = dash)) }
    drawPath(line, colour, style = Stroke(thread, cap = StrokeCap.Round, pathEffect = dash))
    translate(-thread * 0.12f, -thread * 0.18f) { drawPath(line, Color.White.copy(alpha = 0.30f), style = Stroke(thread * 0.3f, cap = StrokeCap.Round, pathEffect = dash)) }
}

/** Running stitch along the edge of a rounded box, a little inside it. */
fun DrawScope.stitched(colour: Color, inset: Float, corner: Float, thread: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(thread * 2.6f, thread * 2.4f))
    val at = Size(size.width - 2 * inset, size.height - 2 * inset)
    val radius = CornerRadius((corner - inset).coerceAtLeast(0f))
    val line = Stroke(thread, cap = StrokeCap.Round, pathEffect = dash)
    drawRoundRect(Color.Black.copy(alpha = 0.30f), Offset(inset + thread * 0.28f, inset + thread * 0.40f), at, radius, line)
    drawRoundRect(colour, Offset(inset, inset), at, radius, line)
    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(inset - thread * 0.12f, inset - thread * 0.18f), at, radius, Stroke(thread * 0.32f, cap = StrokeCap.Round, pathEffect = dash))
}

/**
 * A piece of cloth cut to size and sewn down round the edge: what labels and
 * buttons are made of. [cloth] is one of the colours in look/Dyes.kt.
 */
@Composable
fun Modifier.patch(cloth: Int = Vat.BLEACHED, thread: Color = Ink.Iron, corner: Dp = 10.dp, inset: Dp = 5.dp): Modifier {
    val scale = LocalDensity.current.density
    val tile by produceState<ImageBitmap?>(null, cloth, scale) { value = Studio.swatch(cloth, scale) }
    val plain = Color(0xFF000000.toInt() or cloth)
    return this.once().drawBehind {
        val r = CornerRadius(corner.toPx())
        for (k in 3 downTo 1) drawRoundRect(Color.Black.copy(alpha = 0.13f), Offset(k * 0.8f * scale, k * 1.2f * scale), size, r)
        drawRoundRect(plain, cornerRadius = r)
        tile?.let { drawRoundRect(tiled(it), cornerRadius = r) }
        stitched(thread, inset.toPx(), corner.toPx(), 1.7f * scale)
    }
}

/** A line of running stitch under a word that can be tapped. */
fun Modifier.underlined(colour: Color): Modifier = drawBehind {
    val t = 1.5.dp.toPx()
    tacked(colour, size.height - t, t, size.width - t, t)
}

/** A row of stitches from [x0] to [x1], whole ones only, as anyone sewing it would make them. */
fun DrawScope.tacked(colour: Color, y: Float, x0: Float, x1: Float, thread: Float) {
    val n = ((x1 - x0) / (thread * 5.2f)).toInt().coerceAtLeast(1)
    val step = (x1 - x0) / n
    val long = step * 0.54f
    for (i in 0 until n) {
        val from = x0 + step * i + (step - long) / 2
        val dip = if (i % 2 == 0) 0f else thread * 0.14f
        drawLine(Color.Black.copy(alpha = 0.34f), Offset(from + thread * 0.25f, y + dip + thread * 0.45f), Offset(from + long + thread * 0.25f, y + dip + thread * 0.45f), thread, StrokeCap.Round)
        drawLine(colour, Offset(from, y + dip), Offset(from + long, y + dip), thread, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.30f), Offset(from, y + dip - thread * 0.2f), Offset(from + long, y + dip - thread * 0.2f), thread * 0.3f, StrokeCap.Round)
    }
}

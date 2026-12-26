package app.ludo.p2p.look

import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Sews the app's icon: the board itself, seen close, with a yard for each
 * player, the path between them and home in the middle. A launcher wants pictures and not code, so this
 * leaves them in app/build/look and scripts/icon.sh puts them where they go.
 */
class IconPainter {
    // 108 dp at the largest density. A launcher may cut away all but the middle 72.
    private val size = 432
    private val dp = size / 108f
    private val c = size / 2f

    private fun keep(p: Picture, name: String) {
        val img = BufferedImage(p.w, p.h, BufferedImage.TYPE_INT_ARGB)
        img.setRGB(0, 0, p.w, p.h, p.pixels, 0, p.w)
        File("build/look").mkdirs()
        ImageIO.write(img, "png", File("build/look/$name.png"))
    }

    /** Clockwise from the lower left, as the players sit: which way their yard lies from the middle. */
    private val yards = listOf(-1 to 1, -1 to -1, 1 to -1, 1 to 1)

    /** And which way their own column does. */
    private val columns = listOf(0 to 1, -1 to 0, 0 to -1, 1 to 0)

    private fun Fabric.piece(x: Float, y: Float, half: Float, dye: Tint, lift: Float, edge: (Float, Float) -> Float) {
        val cx = c + x * dp
        val cy = c + y * dp
        val r = half * dp
        lay(cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2, dye, lift * dp, uneven = 0.08f) { px, py -> edge((px - cx) / dp, (py - cy) / dp) * dp }
    }

    private fun round(r: Float) = { x: Float, y: Float -> sqrt(x * x + y * y) - r }

    private fun board(): Fabric {
        val f = Fabric(size, size, dp * 14, 17)
        val ivory = Tint(Dye.IVORY)
        // The path runs under everything, and off every side: a launcher cuts the shape.
        f.piece(0f, 0f, 60f, Tint(Dye.BLEACHED), 0f) { _, _ -> -99f }
        val lines = Needle(f, c, c, dp, 0f, 1f, dp * 0.75f, Chance(8), rise = 0.5f)
        val pale = Tint(Dye.KORA).times(0.86f)
        for (k in 0..7) for (side in listOf(-1f, 1f)) {
            val d = side * (HOME + k * CELL)
            lines.running(2, pale, stitch = 3.4f, gap = 1.6f, curve = straight(-HOME, d, HOME, d))
            lines.running(2, pale, stitch = 3.4f, gap = 1.6f, curve = straight(d, -HOME, d, HOME))
        }
        for (side in listOf(-1f, 1f)) for (end in listOf(-1f, 1f)) {
            val a = side * CELL / 2
            lines.running(2, pale, stitch = 3.4f, gap = 1.6f, curve = straight(a, end * HOME, a, end * 54))
            lines.running(2, pale, stitch = 3.4f, gap = 1.6f, curve = straight(end * HOME, a, end * 54, a))
        }
        for (seat in 0 until 4) {
            val dye = Tint(Dye.base[seat])
            val deep = Tint(Dye.deep[seat])
            val (ax, ay) = columns[seat]
            for (k in 0 until 4) {
                val d = HOME + (k + 0.5f) * CELL
                f.piece(ax * d, ay * d, CELL / 2, dye, 0.5f) { x, y -> box(x, y, CELL * 0.46f, CELL * 0.46f, 0.7f) }
            }
            // Their quarter of the middle.
            f.piece(0f, 0f, HOME, dye, 0.5f) { x, y ->
                val along = x * ax + y * ay
                val across = abs(x * ay) + abs(y * ax)
                max((across - along) * 0.7071f + 0.35f, along - HOME + 0.4f)
            }
            val (sx, sy) = yards[seat]
            val far = HOME + 0.7f + 30f
            f.piece(sx * far, sy * far, 30f, dye, 1.3f) { x, y -> box(x, y, 30f, 30f, 3.5f) }
            val n = Needle(f, c + sx * YARD * dp, c + sy * YARD * dp, dp, 0f, 1f, dp * 1.1f, Chance(seat + 3L))
            // One token waiting. Four would be specks on a phone.
            f.piece(sx * YARD, sy * YARD, 7.4f, ivory, 0.9f, round(7.2f))
            f.piece(sx * YARD, sy * YARD, 4.2f, dye, 1.2f, round(4.0f))
            n.stem(48, deep, 0.9f, circle(4.0f))
        }
        return f
    }

    @Test
    fun paint() {
        val cloth = Fabric(size, size, dp * 14, 17)
        cloth.lay(0f, 0f, size.toFloat(), size.toFloat(), Tint(Dye.KORA), 0f, uneven = 0.07f) { _, _ -> -99f }
        val weave = Weave(size, size, dp * 1.05f, 5, dp * 0.30f, 0.07f)
        keep(Picture(size, size, cloth.lit(weave = weave)), "icon_back")
        keep(Picture(size, size, board().lit(weave = weave)), "icon_front")
    }

    private companion object {
        /** From the middle of the board to where the yards begin, in dp: three squares are twice this. */
        const val HOME = 9f
        const val CELL = 6f

        /** The middle of what is left of a yard once the launcher has cut a circle. */
        const val YARD = 18.6f
    }
}

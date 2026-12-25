package app.ludo.p2p.look

import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Sews the app's icon: the flower from the middle of the board, two petals for
 * each player, on plain cloth. A launcher wants pictures and not code, so this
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

    private fun petals(f: Fabric, shades: (Int) -> Pair<Tint, Tint>) {
        for (seat in 0 until 4) for (k in 0..1) {
            // Clockwise from the lower left, as the players sit.
            val turn = ((225 + seat * 90 + (k - 0.5f) * 45) * PI / 180).toFloat()
            val (dye, deep) = shades(seat)
            val n = Needle(f, c, c, dp, turn, 1f, dp * 1.25f, Chance(seat * 2L + k))
            n.leaf(0f, -5.0f, 0f, -26.6f, 7.0f, dye, fat = 0.60f, slant = 0.22f)
            for (side in listOf(-1f, 1f)) n.stem(30, deep, 0.95f) { t ->
                val q = if (t < 0.6f) t / 0.6f else (1 - t) / 0.4f
                (side * 7.3f * sqrt((q * (2 - q)).coerceAtLeast(0f))) to -(5.0f + 21.9f * t)
            }
        }
    }

    @Test
    fun paint() {
        val cloth = Fabric(size, size, dp * 14, 17)
        cloth.lay(0f, 0f, size.toFloat(), size.toFloat(), Tint(Dye.KORA), 0f, uneven = 0.07f) { _, _ -> -99f }
        Needle(cloth, c, c, dp, 0f, 1f, dp * 1.5f, Chance(3)).running(90, Tint(Dye.IVORY), stitch = 2.9f, gap = 1.7f, curve = circle(31.6f))
        keep(Picture(size, size, cloth.lit(weave = Weave(size, size, dp * 1.05f, 5, dp * 0.30f, 0.07f))), "icon_back")

        val flower = Fabric(size, size, dp * 14, 17)
        petals(flower) { Tint(Dye.base[it]) to Tint(Dye.deep[it]) }
        val eye = Needle(flower, c, c, dp, 0f, 1f, dp * 1.3f, Chance(3))
        eye.knot(0f, 0f, Tint(Dye.IRON), 4.0f)
        eye.stem(40, Tint(Dye.IVORY), 0.9f, circle(5.3f))
        keep(Picture(size, size, flower.lit()), "icon_front")
    }
}

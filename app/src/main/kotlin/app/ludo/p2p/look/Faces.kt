package app.ludo.p2p.look

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The six reactions as embroidered patches: thumbs up, joined hands, laughing,
 * surprised, crying, angry, in the order phones know them by. Each is a round
 * of undyed cloth edged in rope, with a face or a hand in a few thick stitches,
 * so that it can be read at the size of a thumbnail. They are nobody's colour.
 */
fun mask(which: Int, size: Int): Picture {
    val u = size / 2.3f
    val f = Fabric(size, size, u * 0.62f, 17)
    val c = size / 2f
    val iron = Tint(Dye.IRON).times(0.85f)
    val ivory = Tint(Dye.IVORY)
    val skin = Tint(0xEBC98A)
    val blush = Tint(0xD9825B)
    val water = Tint(0x9CC4DA)
    val thread = maxOf(2f, u * 0.115f)
    f.lay(0f, 0f, size.toFloat(), size.toFloat(), skin, u * 0.06f, uneven = 0.04f) { x, y -> sqrt((x - c) * (x - c) + (y - c) * (y - c)) - u }
    val n = Needle(f, c, c, u, 0f, 1f, thread, Chance(4))
    n.stem(80, iron, 1.05f, circle(0.965f))

    fun eye(x: Float, y: Float, r: Float) = n.leaf(x, y - r, x, y + r, r * 0.72f, iron, slant = 0f)
    fun arc(x: Float, y: Float, rx: Float, ry: Float, from: Float, to: Float, colour: Tint = iron, w: Float = 1.15f) =
        n.stem(24, colour, w) { t -> ((from + (to - from) * t) * PI.toFloat()).let { a -> (x + cos(a) * rx) to (y + sin(a) * ry) } }

    /** A closed shape filled in satin stitch. */
    fun fill(colour: Tint, angle: Float, x0: Float, y0: Float, x1: Float, y1: Float, edge: (Float, Float) -> Float) {
        val left = (c + x0 * u).toInt()
        val top = (c + y0 * u).toInt()
        val w = ((x1 - x0) * u).toInt() + 1
        val h = ((y1 - y0) * u).toInt() + 1
        val inside = FloatArray(w * h) { i -> (0.5f - edge((left + i % w + 0.5f - c) / u, (top + i / w + 0.5f - c) / u) * u).coerceIn(0f, 1f) }
        f.satin(inside, w, h, left, top, colour, thread * 0.62f, angle, u * 0.05f)
    }

    fun thumb(x: Float, y: Float, k: Float) {
        val h = Needle(f, c + x * u, c + y * u, u * k, 0f, 1f, thread, Chance(6))
        h.leaf(-0.34f, 0.10f, -0.10f, -0.66f, 0.17f, ivory, fat = 0.45f, slant = 0.2f)
        for (i in 0..3) h.leaf(-0.36f, 0.02f + i * 0.165f, 0.42f - i * 0.05f, -0.04f + i * 0.17f, 0.12f, ivory, fat = 0.55f, slant = 0.1f)
        for (i in 0..2) h.line(-0.02f, 0.06f + i * 0.17f, 0.38f - i * 0.04f, 0.04f + i * 0.17f, iron, 0.55f)
        h.leaf(-0.56f, 0.02f, -0.56f, 0.56f, 0.12f, iron, slant = 0f)
    }

    when (which) {
        0 -> thumb(0.06f, 0.04f, 1.08f)
        1 -> {
            // Joined hands, seen from the front: two palms meeting, thumbs crossed, sleeves below.
            val far = ivory.times(0.86f)
            for (s in listOf(-1f, 1f)) {
                val h = Needle(f, c, c, u, 0f, s, thread, Chance(6))
                val tone = if (s < 0) far else ivory
                h.leaf(0.30f, 0.44f, 0.075f, -0.70f, 0.17f, tone, fat = 0.42f, slant = 0.12f)
                h.leaf(0.20f, 0.46f, 0.055f, -0.76f, 0.115f, tone, fat = 0.45f, slant = 0.12f)
                h.leaf(0.36f, 0.34f, 0.06f, 0.06f, 0.075f, tone, fat = 0.5f, slant = 0.1f)
                h.leaf(0.62f, 0.62f, 0.17f, 0.40f, 0.15f, blush, fat = 0.45f, slant = 0.1f)
                // A little light coming off them.
                for (a in listOf(0.18f, 0.32f)) h.line(sin(a * PI.toFloat()) * 0.66f, -0.10f - cos(a * PI.toFloat()) * 0.62f, sin(a * PI.toFloat()) * 0.82f, -0.10f - cos(a * PI.toFloat()) * 0.77f, iron, 0.75f)
            }
            n.stem(20, iron, 0.55f, straight(0f, -0.70f, 0f, 0.42f))
        }
        2 -> {
            arc(-0.38f, -0.12f, 0.20f, 0.20f, 1.05f, 1.95f)
            arc(0.38f, -0.12f, 0.20f, 0.20f, 1.05f, 1.95f)
            fill(iron, 1.57f, -0.56f, 0.10f, 0.56f, 0.72f) { x, y -> maxOf(0.14f - y, sqrt(x * x + (y - 0.14f) * (y - 0.14f)) - 0.50f) }
            fill(ivory, 0f, -0.42f, 0.14f, 0.42f, 0.30f) { x, y -> box(x, y - 0.215f, 0.37f, 0.055f, 0.03f) }
            for (s in listOf(-1f, 1f)) n.leaf(s * 0.62f, -0.10f, s * 0.80f, 0.26f, 0.11f, water, fat = 0.7f, slant = 0f)
        }
        3 -> {
            eye(-0.33f, -0.18f, 0.14f)
            eye(0.33f, -0.18f, 0.14f)
            arc(-0.34f, -0.46f, 0.18f, 0.12f, 1.1f, 1.9f, w = 0.95f)
            arc(0.34f, -0.46f, 0.18f, 0.12f, 1.1f, 1.9f, w = 0.95f)
            fill(iron, 1.57f, -0.3f, 0.10f, 0.3f, 0.74f) { x, y -> (sqrt(x * x / 0.048f + (y - 0.40f) * (y - 0.40f) / 0.080f) - 1f) * 0.23f }
        }
        4 -> {
            arc(-0.36f, -0.16f, 0.19f, 0.13f, 0.05f, 0.95f)
            arc(0.36f, -0.16f, 0.19f, 0.13f, 0.05f, 0.95f)
            arc(0f, 0.62f, 0.27f, 0.24f, 1.1f, 1.9f)
            for (s in listOf(-1f, 1f)) {
                n.leaf(s * 0.40f, 0.02f, s * 0.44f, 0.46f, 0.10f, water, fat = 0.62f, slant = 0f)
                n.leaf(s * 0.46f, 0.46f, s * 0.50f, 0.72f, 0.075f, water, fat = 0.62f, slant = 0f)
            }
        }
        else -> {
            n.stem(10, iron, 1.5f) { t -> (-0.60f + 0.46f * t) to (-0.42f + 0.24f * t) }
            n.stem(10, iron, 1.5f) { t -> (0.60f - 0.46f * t) to (-0.42f + 0.24f * t) }
            eye(-0.33f, -0.03f, 0.11f)
            eye(0.33f, -0.03f, 0.11f)
            arc(0f, 0.66f, 0.32f, 0.26f, 1.08f, 1.92f, w = 1.3f)
            for (s in listOf(-1f, 1f)) n.leaf(s * 0.48f, 0.28f, s * 0.76f, 0.24f, 0.10f, blush, slant = 0f)
        }
    }
    return Picture(size, size, f.lit(weave = Weave(size, size, maxOf(2.2f, u * 0.06f), 5, u * 0.012f, 0.05f)))
}

package app.ludo.p2p.look

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * The embroidery along the two ends of the cloth. Which figures, in what order
 * and in which threads all follow from [seed], so every phone at the table
 * sews the same border and no two matches look alike. It is white and brown
 * thread on brown cloth: there to be found, never to be mistaken for a piece.
 */
class Border(seed: Long) {
    private val chance = Chance(seed)
    private val figure = Figure.entries[chance.below(Figure.entries.size)]
    private val between = Between.entries[chance.below(Between.entries.size)]
    private val pairs = chance.next() < 0.5f
    private val main = Tint(Dye.IVORY)
    private val second = if (chance.next() < 0.5f) Tint(Dye.IRON).mix(Tint(Dye.KORA), 0.25f) else Tint(Dye.TWINE).mix(Tint(Dye.IRON), 0.25f)
    private val swap = chance.next() < 0.3f

    /** What this border is made of, for anyone who wants to compare two. */
    val words: String get() = "$figure $between ${if (pairs) "facing" else "following"} ${if (swap) "dark" else "white"} ${second.r}"

    private enum class Figure { FISH, BIRD, DIAMOND, FLOWER, PEACOCK, TREE }
    private enum class Between { VINE, WAVE, LADDER, BUDS }

    /** Sew one strip, [wide] by [high] pixels, centred at ([x], [y]), the right way up from [turn]. */
    fun sew(f: Fabric, x: Float, y: Float, wide: Float, high: Float, turn: Float, thread: Float) {
        val half = wide / 2 / high
        val n = Needle(f, x, y, high, turn, 1f, thread, Chance(5))
        val lead = if (swap) second else main
        val other = if (swap) main else second
        if (high < thread * 9) {
            // No room for figures: two plain lines and the buds between them.
            n.running(8, lead, curve = straight(-half, -0.32f, half, -0.32f))
            n.running(8, lead, curve = straight(-half, 0.32f, half, 0.32f))
            return
        }
        n.stem(60, other, 0.8f, straight(-half, -0.47f, half, -0.47f))
        n.stem(60, other, 0.8f, straight(-half, 0.47f, half, 0.47f))

        // An odd number of figures, so one stands in the middle, with the filling in the gaps.
        val each = 2.05f
        val count = max(3, ((2 * half) / each).toInt() or 1)
        val step = 2 * half / count
        for (i in 0 until count) {
            val u = (i - (count - 1) / 2f) * step
            val side = if (pairs && u != 0f) (if (u < 0) 1f else -1f) else 1f
            fun at(du: Float) = Needle(f, px(x, u + du, high, turn), py(y, u + du, high, turn), high, turn, side, thread, Chance(i + 9L))
            figure(at(0f), figure, lead, other)
            if (i < count - 1) between(Needle(f, px(x, u + step / 2, high, turn), py(y, u + step / 2, high, turn), high, turn, 1f, thread, Chance(i + 77L)), step - 1.34f, lead, other)
        }
    }

    private fun px(x: Float, u: Float, high: Float, turn: Float) = x + u * high * kotlin.math.cos(turn)
    private fun py(y: Float, u: Float, high: Float, turn: Float) = y + u * high * sin(turn)

    private fun figure(n: Needle, what: Figure, a: Tint, b: Tint) = when (what) {
        Figure.FISH -> {
            n.leaf(-0.50f, 0f, 0.28f, 0f, 0.23f, a, fat = 0.38f, slant = 0.5f)
            n.leaf(0.24f, 0f, 0.58f, -0.26f, 0.09f, a, fat = 0.65f)
            n.leaf(0.24f, 0f, 0.58f, 0.26f, 0.09f, a, fat = 0.65f)
            n.leaf(-0.10f, -0.20f, 0.16f, -0.36f, 0.06f, b)
            n.leaf(-0.08f, 0.20f, 0.14f, 0.34f, 0.05f, b)
            n.knot(-0.33f, -0.05f, b, 0.95f)
        }
        Figure.BIRD -> {
            n.leaf(-0.36f, -0.10f, 0.30f, 0.10f, 0.20f, a, fat = 0.42f, slant = 0.5f)
            n.leaf(-0.46f, -0.30f, -0.22f, -0.06f, 0.12f, a, fat = 0.45f)
            n.leaf(-0.08f, -0.04f, 0.38f, -0.36f, 0.12f, b, fat = 0.4f)
            n.leaf(0.24f, 0.08f, 0.68f, 0.06f, 0.06f, a, fat = 0.6f)
            n.leaf(0.22f, 0.12f, 0.62f, 0.24f, 0.05f, b, fat = 0.6f)
            n.line(-0.46f, -0.26f, -0.60f, -0.20f, b, 0.9f)
            n.line(-0.06f, 0.24f, -0.10f, 0.42f, b, 0.8f)
            n.line(0.06f, 0.26f, 0.06f, 0.42f, b, 0.8f)
            n.knot(-0.38f, -0.25f, b, 0.75f)
        }
        Figure.DIAMOND -> {
            n.leaf(0f, -0.38f, 0f, 0.38f, 0.25f, a, fat = 0.5f, slant = 0f)
            for (k in listOf(-1f, 1f)) {
                n.leaf(0.32f * k, 0f, 0.62f * k, 0f, 0.09f, b)
                n.leaf(0.26f * k, -0.20f, 0.46f * k, -0.38f, 0.06f, a)
                n.leaf(0.26f * k, 0.20f, 0.46f * k, 0.38f, 0.06f, a)
            }
            n.knot(0f, 0f, b, 1.3f)
        }
        Figure.FLOWER -> {
            for (k in 0 until 8) {
                val t = (k * PI / 4 + PI / 8).toFloat()
                val c = kotlin.math.cos(t)
                val s = sin(t)
                n.leaf(c * 0.12f, s * 0.12f, c * 0.40f, s * 0.40f, 0.095f, if (k % 2 == 0) a else b, fat = 0.6f, slant = 0f)
            }
            n.knot(0f, 0f, b, 1.5f)
            n.leaf(-0.70f, 0.24f, -0.42f, 0.06f, 0.07f, a)
            n.leaf(0.70f, 0.24f, 0.42f, 0.06f, 0.07f, a)
        }
        Figure.PEACOCK -> {
            n.leaf(-0.30f, 0.20f, 0.06f, 0.06f, 0.14f, a, fat = 0.45f, slant = 0.4f)
            n.stem(12, a, 1.1f) { t -> (-0.30f - 0.10f * sin(t * 3.0f)) to (0.16f - 0.46f * t) }
            n.knot(-0.32f, -0.34f, a, 1.25f)
            n.line(-0.37f, -0.33f, -0.48f, -0.28f, b, 0.8f)
            for (k in 0..3) {
                val t = -0.62f + k * 0.36f
                val c = kotlin.math.cos(t)
                val s = sin(t)
                n.stem(6, b, 0.8f, straight(0.04f, 0.08f, 0.04f + c * 0.48f, 0.08f + s * 0.48f))
                n.leaf(0.04f + c * 0.44f, 0.08f + s * 0.44f, 0.04f + c * 0.64f, 0.08f + s * 0.64f, 0.08f, a, slant = 0f)
            }
        }
        Figure.TREE -> {
            n.stem(10, b, 1.2f, straight(0f, 0.42f, 0f, -0.16f))
            n.leaf(0f, -0.14f, 0f, -0.42f, 0.09f, a, slant = 0f)
            for (k in listOf(-1f, 1f)) {
                n.leaf(0f, 0.02f, 0.30f * k, -0.32f, 0.085f, a)
                n.leaf(0f, 0.18f, 0.44f * k, -0.04f, 0.085f, b)
                n.leaf(0f, 0.32f, 0.42f * k, 0.24f, 0.075f, a)
                n.knot(0.50f * k, -0.26f, b, 0.85f)
            }
        }
    }

    private fun between(n: Needle, room: Float, a: Tint, b: Tint) {
        val r = room / 2
        if (r < 0.12f) return
        when (between) {
            Between.VINE -> {
                n.stem(24, b, 0.9f) { t -> (-r + 2 * r * t) to (0.17f * sin(t * 2 * PI).toFloat()) }
                n.leaf(-r * 0.5f, 0.12f, -r * 0.2f, -0.24f, 0.07f, a)
                n.leaf(r * 0.5f, -0.12f, r * 0.2f, 0.24f, 0.07f, a)
            }
            Between.WAVE -> for (k in -1..1) n.stem(18, if (k == 0) a else b, 0.8f) { t -> (-r + 2 * r * t) to (k * 0.20f + 0.07f * sin(t * 4 * PI).toFloat()) }
            Between.LADDER -> {
                val c = max(2, (room / 0.16f).toInt())
                for (k in 0..c) {
                    val u = -r + room * k / c
                    n.line(u, -0.20f, u, 0.20f, if (k % 2 == 0) a else b, 0.9f)
                }
            }
            Between.BUDS -> {
                val c = max(1, (room / 0.34f).toInt())
                for (k in 0 until c) {
                    val u = -r + room * (k + 0.5f) / c
                    n.leaf(u, 0.20f, u, -0.12f, 0.08f, if (k % 2 == 0) a else b, slant = 0f)
                    n.knot(u, -0.24f, a, 0.8f)
                }
            }
        }
    }
}

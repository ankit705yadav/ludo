package app.ludo.p2p.look

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sqrt

/** The four dyes have to be told apart by everyone, and everything written has to be readable. */
class PaletteTest {
    private fun linear(rgb: Int) = DoubleArray(3) { i ->
        val c = ((rgb shr (16 - 8 * i)) and 255) / 255.0
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** How the eye measures a colour, so that distances mean something. */
    private fun lab(c: DoubleArray): DoubleArray {
        fun f(t: Double) = if (t > 0.008856) Math.cbrt(t) else 7.787 * t + 16.0 / 116
        val x = f((0.4124 * c[0] + 0.3576 * c[1] + 0.1805 * c[2]) / 0.95047)
        val y = f(0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2])
        val z = f((0.0193 * c[0] + 0.1192 * c[1] + 0.9505 * c[2]) / 1.08883)
        return doubleArrayOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
    }

    // Machado, Oliveira and Fernandes (2009), complete loss of one kind of cone.
    private val eyes = mapOf(
        "all three cones" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
        "protanopia" to doubleArrayOf(0.152286, 1.052583, -0.204868, 0.114503, 0.786281, 0.099216, -0.003882, -0.048116, 1.051998),
        "deuteranopia" to doubleArrayOf(0.367322, 0.860646, -0.227968, 0.280085, 0.672501, 0.047413, -0.011820, 0.042940, 0.968881),
        "tritanopia" to doubleArrayOf(1.255528, -0.076749, -0.178779, -0.078411, 0.930809, 0.147602, 0.004733, 0.691367, 0.303900),
    )

    private fun apart(a: Int, b: Int, eye: DoubleArray): Double {
        fun seen(rgb: Int) = linear(rgb).let { c -> lab(DoubleArray(3) { r -> (0..2).sumOf { eye[r * 3 + it] * c[it] }.coerceIn(0.0, 1.0) }) }
        val p = seen(a)
        val q = seen(b)
        return sqrt((0..2).sumOf { (p[it] - q[it]) * (p[it] - q[it]) })
    }

    @Test
    fun theFourDyesStayApartForEveryone() {
        for ((name, eye) in eyes) for (a in 0 until 4) for (b in a + 1 until 4) {
            val d = apart(Dye.base[a], Dye.base[b], eye)
            assertTrue("dyes $a and $b are ${d.toInt()} apart with $name", d >= 25)
        }
    }

    private fun contrast(a: Int, b: Int): Double {
        fun light(rgb: Int) = linear(rgb).let { 0.2126 * it[0] + 0.7152 * it[1] + 0.0722 * it[2] }
        val (hi, lo) = listOf(light(a), light(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun atLeast(k: Double, what: String, a: Int, b: Int) =
        assertTrue("$what is ${"%.2f".format(contrast(a, b))} to 1", contrast(a, b) >= k)

    @Test
    fun wordsCanBeRead() {
        for (on in listOf(Dye.TABLE, Dye.TABLE_LIFT)) {
            atLeast(4.5, "ivory on the table", Dye.IVORY, on)
            atLeast(4.5, "quiet words on the table", Dye.QUIET, on)
            atLeast(4.5, "bad news on the table", Dye.ALERT, on)
        }
        for (seat in 0 until 4) atLeast(4.5, "name $seat on the table", Dye.light[seat], Dye.TABLE)
        atLeast(4.5, "words on a label", Dye.IRON, Dye.BLEACHED)
        atLeast(4.5, "words on the cloth", Dye.IRON, Dye.KORA)
        // Names are large, and sewn.
        for (seat in 0 until 4) atLeast(3.0, "name $seat on the cloth", Dye.deep[seat], Dye.KORA)
        // The mark on a piece is ivory in the dark of its dye.
        for (seat in 0 until 4) atLeast(3.0, "mark $seat", Dye.IVORY, Dye.deep[seat])
        // The rim of a piece against the squares it stands on.
        for (seat in 0 until 4) atLeast(3.0, "piece $seat", Dye.deep[seat], Dye.BLEACHED)
        atLeast(3.0, "pips", Dye.PIP, Dye.BONE)
    }
}

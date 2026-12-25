package app.ludo.p2p.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Nobody can listen in a test, but a sound that clicks, clips or drones can be caught by measuring it. */
class SynthTest {
    private fun all(check: (Sound, Int, FloatArray) -> Unit) {
        for (s in Sound.entries) for (k in 0 until s.kinds) check(s, k, Synth.make(s, k))
    }

    @Test
    fun everySoundIsClean() = all { s, k, w ->
        val name = "$s $k"
        val peak = w.maxOf { abs(it) }
        assertTrue("$name peaks at $peak", peak in 0.2f..0.9f)
        assertTrue("$name leans to one side by ${w.average()}", abs(w.average()) < 0.004)
        assertTrue("$name begins with a click", abs(w[0]) < 0.08f)
        assertTrue("$name is cut off", w.takeLast(60).all { abs(it) < 0.004f })
        assertTrue("$name has something in it that is not a number", w.all { it.isFinite() })
        // Left in app/build/sound, to be listened to.
        File("build/sound").mkdirs()
        File("build/sound/${s.name.lowercase()}-$k.wav").writeBytes(wav(w))
    }

    /** How much of a pitch there is. */
    private fun part(w: FloatArray, hz: Double): Double {
        var re = 0.0
        var im = 0.0
        for (i in w.indices) {
            re += w[i] * cos(2 * PI * hz * i / Synth.RATE)
            im += w[i] * sin(2 * PI * hz * i / Synth.RATE)
        }
        return sqrt(re * re + im * im)
    }

    @Test
    fun theDieIsSoft() {
        fun bright(w: FloatArray) = (0..12).sumOf { part(w, 2500.0 + it * 300) } / (0..12).sumOf { part(w, 220.0 + it * 60) }
        for (s in listOf(Sound.SHAKE, Sound.KNOCK, Sound.SETTLE)) for (k in 0 until s.kinds) {
            val w = Synth.make(s, k)
            assertTrue("$s has an edge to it: ${bright(w)}", bright(w) < 0.03)
            // No blow is over in less than a few thousandths of a second.
            val top = w.maxOf { abs(it) }
            assertTrue("$s starts too sharply", w.take(20).all { abs(it) < 0.6f * top })
        }
    }

    @Test
    fun theMelodyKeepsToItsScale() {
        val w = Synth.make(Sound.WIN, 0)
        val inside = listOf(587.33, 659.26, 739.99, 880.0, 987.77, 1174.66).minOf { part(w, it) }
        val outside = listOf(622.25, 698.46, 830.61, 932.33, 1108.73).maxOf { part(w, it) }
        assertTrue("$inside in the scale, $outside outside it", inside > 2.5 * outside)
        assertEquals("an octave", 2f, Synth.climb(5), 1e-4f)
        for (n in 0 until 5) assertTrue(Synth.climb(n) < Synth.climb(n + 1))
    }

    @Test
    fun noTwoInARowAreAlike() {
        for (s in Sound.entries.filter { it.kinds > 1 }) assertFalse("$s", Synth.make(s, 0).contentEquals(Synth.make(s, 1)))
        assertArrayEquals("and each is always the same", Synth.make(Sound.KNOCK, 2), Synth.make(Sound.KNOCK, 2), 0f)
    }
}

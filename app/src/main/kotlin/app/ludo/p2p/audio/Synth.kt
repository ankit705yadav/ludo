package app.ludo.p2p.audio

import app.ludo.p2p.look.Chance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Everything that can be heard. Where there are several of one, no two in a row are alike, as in life. */
enum class Sound(val kinds: Int = 1) {
    /** The die leaving the hand, turning over and over. */
    SHAKE(2),

    /** The die striking the cloth on its way across. */
    KNOCK(4),

    /** The die coming to rest. */
    SETTLE(2),

    /** A piece put down on the next square. */
    HOP(3),

    /** A piece leaving its yard. */
    OUT,

    /** A thread snapping, and the piece on it dragged off. */
    SNAP,

    /** A petal being sewn. */
    PETAL,

    /** A roll that gives no move. */
    NOTHING,
    WIN,

    /** It is your turn. */
    TURN,

    /** Somebody spoke, or pulled a face. */
    TALK,
    FACE,

    /** The cloth being laid out, and put away. */
    UNROLL,
    ROLLUP,
}

/**
 * The game's sounds, worked out from what things are made of. Something struck
 * rings at a few pitches of its own, each dying away at its own speed: that is
 * all that tells wood from thread. Notes come from a hammered string and stay
 * within one scale, so whatever happens at once agrees.
 *
 * Plain Kotlin, so that a test can measure them.
 */
object Synth {
    const val RATE = 44_100

    fun make(sound: Sound, kind: Int): FloatArray {
        val c = Chance(sound.ordinal * 31L + kind + 5)
        val loud = when (sound) {
            Sound.SHAKE -> tape(0.62) { tumble(c) } to 0.40f
            Sound.KNOCK -> tape(0.40) { mellow(0.0, 1.0, listOf(D4, B3, A3, E4)[kind]) } to 0.44f
            Sound.SETTLE -> tape(0.60) {
                // Two falling notes, the second hardly more than a breath.
                mellow(0.0, 0.85, if (kind == 0) FS4 else E4)
                mellow(0.105, 0.60, D4)
            } to 0.46f
            Sound.HOP -> tape(0.24) { wood(0.0, 1.0, c, 1f + 0.02f * c.either()) } to 0.50f
            Sound.OUT -> tape(1.0) {
                wood(0.0, 0.9, c, 0.94f)
                string(0.03, D4, 0.55, 0.9)
                string(0.12, A4, 0.60, 1.0)
            } to 0.58f
            Sound.SNAP -> tape(0.62) {
                snap(0.0, c)
                cloth(0.03, 0.30, 0.55, 2600.0, 700.0, c)
                wood(0.375, 0.55, c, 0.86f)
            } to 0.66f
            Sound.PETAL -> tape(1.25) {
                // The needle five times, drawing up into two notes.
                for (k in 0 until 5) thread(k * 0.085, 0.055, 0.12 + 0.02 * k, 2300.0 + 220 * k, c)
                string(0.20, FS5, 0.60, 1.0)
                string(0.38, A5, 0.72, 1.2)
                string(0.38, D4, 0.30, 1.1)
            } to 0.62f
            Sound.NOTHING -> tape(0.40) {
                wood(0.0, 0.75, c, 0.70f)
                wood(0.135, 0.62, c, 0.58f)
            } to 0.40f
            Sound.WIN -> tape(3.4) {
                val tune = listOf(D5, E5, FS5, A5, B5, D6)
                tune.forEachIndexed { i, note -> string(i * 0.115, note, 0.55 + 0.05 * i, 1.5) }
                // The last note is held the way a santoor holds one: struck again and again, softer.
                for (k in 1..9) string(0.575 + k * 0.074, if (k % 2 == 0) D6 else A5, 0.34 * 0.86.pow(k), 1.1)
                for (note in listOf(D3, A3, D4, FS5)) string(1.36, note, if (note < 250) 0.26 else 0.42, 2.6)
            } to 0.78f
            Sound.TURN -> tape(0.95) {
                string(0.0, A4, 0.55, 0.8)
                string(0.11, D5, 0.60, 1.0)
            } to 0.40f
            Sound.TALK -> tape(0.30) { drum(0.0, 1.0, A4) } to 0.42f
            Sound.FACE -> tape(0.42) {
                drum(0.0, 0.8, D5)
                drum(0.095, 1.0, A5)
            } to 0.44f
            Sound.UNROLL -> tape(1.05) {
                cloth(0.0, 0.84, 0.75, 500.0, 1500.0, c)
                for (k in 0 until 7) cloth(0.06 + k * 0.105, 0.05, 0.20, 900.0, 600.0, c)
                flop(0.80, 0.9, c)
            } to 0.42f
            Sound.ROLLUP -> tape(0.60) {
                cloth(0.0, 0.44, 0.7, 1500.0, 550.0, c)
                flop(0.42, 0.6, c)
            } to 0.38f
        }
        return finish(loud.first, loud.second)
    }

    // D, E, F sharp, A and B: five notes that cannot clash.
    private const val D3 = 146.83
    private const val A3 = 220.0
    private const val B3 = 246.94
    private const val E4 = 329.63
    private const val FS4 = 369.99
    private const val D4 = 293.66
    private const val A4 = 440.0
    private const val D5 = 587.33
    private const val E5 = 659.26
    private const val FS5 = 739.99
    private const val A5 = 880.0
    private const val B5 = 987.77
    private const val D6 = 1174.66

    /** How much faster to play something so that it sounds [steps] notes higher in that scale. */
    fun climb(steps: Int): Float {
        val scale = intArrayOf(0, 2, 4, 7, 9)
        return 2f.pow((12 * (steps / 5) + scale[steps % 5]) / 12f)
    }

    private class Tape(seconds: Double) {
        val s = FloatArray((seconds * RATE).toInt())

        /**
         * Something struck at [at]: it rings at each of [pitches], dying away in
         * [times] seconds, as loud as [parts]. [soft] is how long the blow
         * lasts, in seconds; the softer it is the fewer high pitches it wakes.
         */
        fun struck(at: Double, hard: Double, pitches: DoubleArray, times: DoubleArray, parts: DoubleArray, soft: Double) {
            val from = (at * RATE).toInt()
            for (m in pitches.indices) {
                if (pitches[m] > RATE * 0.45) continue
                val w = 2 * PI * pitches[m] / RATE
                val decay = exp(-1.0 / (times[m] * RATE))
                // How much of a blow this soft reaches a pitch this high.
                val woken = exp(-(pitches[m] * soft).pow(2) * 2.2)
                val a = 2 * decay * cos(w)
                val b = decay * decay
                var y1 = 0.0
                var y2 = 0.0
                val push = hard * parts[m] * woken * sin(w)
                val rise = max(1, (soft * RATE * 0.5).toInt())
                for (i in 0 until min(s.size - from, (times[m] * 8 * RATE).toInt())) {
                    // The blow itself is a smooth push and not a click.
                    val x = if (i < rise) push / rise * 2 * sin(PI * (i + 0.5) / rise).pow(2) else 0.0
                    val y = x + a * y1 - b * y2
                    y2 = y1
                    y1 = y
                    s[from + i] += y.toFloat()
                }
            }
        }

        /** Breath of [low] to [high] hertz, moving from one middle to another, shaped by [shape] over its length. */
        fun rush(at: Double, long: Double, hard: Double, f0: Double, f1: Double, narrow: Double, c: Chance, shape: (Double) -> Double) {
            val from = (at * RATE).toInt()
            val n = min(s.size - from, (long * RATE).toInt())
            var low = 0.0
            var band = 0.0
            for (i in 0 until n) {
                val t = i.toDouble() / n
                val f = 2 * sin(PI * min(0.24, f0 * (f1 / f0).pow(t) / RATE))
                low += f * band
                val high = c.either() - low - narrow * band
                band += f * high
                s[from + i] += (band * hard * shape(t)).toFloat()
            }
        }
    }

    private fun tape(seconds: Double, play: Tape.() -> Unit) = Tape(seconds).apply(play)

    /**
     * The die on thick cloth: a round, warm note with no edge to it, like a
     * wooden bar struck with a soft mallet. The blow is slow, so nothing bright
     * is ever woken, and what is left dies away in its own time.
     */
    private fun Tape.mellow(at: Double, hard: Double, pitch: Double) {
        struck(at, hard, doubleArrayOf(pitch, pitch * 2.0, pitch * 3.93), doubleArrayOf(0.085, 0.050, 0.022), doubleArrayOf(1.0, 0.34, 0.16), 0.0016)
        struck(at, hard, doubleArrayOf(pitch * 0.5), doubleArrayOf(0.050), doubleArrayOf(0.30), 0.0030)
    }

    /** Lacquered wood set down: rounder and lower than bone. */
    private fun Tape.wood(at: Double, hard: Double, c: Chance, size: Float) {
        val k = size.toDouble()
        struck(
            at, hard, doubleArrayOf(588 * k, 1395 * k, 2410 * k, 3720 * k),
            doubleArrayOf(0.034, 0.019, 0.010, 0.006), doubleArrayOf(1.0, 0.50 + 0.12 * c.either(), 0.26, 0.12), 0.00026,
        )
        struck(at, hard, doubleArrayOf(196.0, 330.0), doubleArrayOf(0.040, 0.028), doubleArrayOf(0.34, 0.30), 0.0013)
        rush(at, 0.022, hard * 0.05, 1500.0, 700.0, 1.2, c) { exp(-it * 6) }
    }

    /** The die turning over and over: soft notes running into each other, slowing and sinking as they go. */
    private fun Tape.tumble(c: Chance) {
        val notes = doubleArrayOf(A4, FS4, A4, E4, FS4, D4, E4, B3)
        var t = 0.0
        for ((i, note) in notes.withIndex()) {
            mellow(t, (0.62 - 0.045 * i) * (0.9 + 0.1 * c.either()), note * (1 + 0.004 * c.either()))
            t += 0.040 + 0.0065 * i
        }
    }

    /** A string struck with a light hammer. Three strings to a note, never quite in tune with each other. */
    private fun Tape.string(at: Double, pitch: Double, hard: Double, long: Double) {
        for (detune in doubleArrayOf(-0.0007, 0.0, 0.0009)) {
            val n = 11
            val f = DoubleArray(n) { val h = it + 1.0; pitch * (1 + detune) * h * sqrt(1 + 0.00022 * h * h) }
            val time = DoubleArray(n) { val h = it + 1.0; long * 0.42 * (440 / pitch).pow(0.35) / (1 + 0.32 * (h - 1) + 0.05 * h * h) }
            // Struck a seventh of the way along, where the seventh harmonic hardly sounds.
            val part = DoubleArray(n) { val h = it + 1.0; abs(sin(PI * h / 7.2)) / h.pow(0.85) }
            struck(at, hard * 0.40, f, time, part, 0.00022)
        }
        // The hammer itself.
        struck(at, hard * 0.12, doubleArrayOf(1250.0, 2900.0), doubleArrayOf(0.008, 0.005), doubleArrayOf(1.0, 0.6), 0.00015)
    }

    /** A small drum touched with a finger: the skin tightens as it is struck and falls back to its note. */
    private fun Tape.drum(at: Double, hard: Double, pitch: Double) {
        val from = (at * RATE).toInt()
        val n = min(s.size - from, (0.26 * RATE).toInt())
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            phase += 2 * PI * pitch * (1 + 0.22 * exp(-t * 60)) / RATE
            val rise = min(1.0, t / 0.0014)
            s[from + i] += (hard * rise * (exp(-t * 21) * sin(phase) + 0.42 * exp(-t * 34) * sin(2.0 * phase) + 0.20 * exp(-t * 55) * sin(3.01 * phase))).toFloat()
        }
        struck(at, hard * 0.25, doubleArrayOf(190.0), doubleArrayOf(0.03), doubleArrayOf(1.0), 0.0015)
    }

    /** Taut thread giving way: a hard crack, and what is left of it singing as it goes slack. */
    private fun Tape.snap(at: Double, c: Chance) {
        rush(at, 0.012, 1.6, 5200.0, 2600.0, 0.9, c) { exp(-it * 5) }
        val from = (at * RATE).toInt()
        var phase = 0.0
        for (i in 0 until (0.16 * RATE).toInt()) {
            val t = i.toDouble() / RATE
            phase += 2 * PI * (420 + 900 * exp(-t * 26)) / RATE
            s[from + i] += (0.75 * exp(-t * 30) * (sin(phase) + 0.5 * sin(2 * phase) + 0.3 * sin(3 * phase))).toFloat()
        }
        struck(at, 0.5, doubleArrayOf(150.0, 260.0), doubleArrayOf(0.05, 0.03), doubleArrayOf(1.0, 0.5), 0.0010)
    }

    /** Thread drawn through cloth. */
    private fun Tape.thread(at: Double, long: Double, hard: Double, pitch: Double, c: Chance) =
        rush(at, long, hard * 0.8, pitch, pitch * 1.7, 0.55, c) { sin(PI * it).pow(1.5) }

    /** Cloth moving over cloth. */
    private fun Tape.cloth(at: Double, long: Double, hard: Double, f0: Double, f1: Double, c: Chance) =
        rush(at, long, hard * 0.42, f0, f1, 1.3, c) { sin(PI * it.pow(0.8)).pow(1.2) * (0.86 + 0.14 * sin(it * long * 95)) }

    /** The heavy end of a cloth coming down. */
    private fun Tape.flop(at: Double, hard: Double, c: Chance) {
        struck(at, hard * 0.9, doubleArrayOf(88.0, 142.0, 231.0), doubleArrayOf(0.055, 0.040, 0.025), doubleArrayOf(1.0, 0.7, 0.4), 0.0030)
        rush(at, 0.11, hard * 0.35, 900.0, 260.0, 1.3, c) { exp(-it * 5) }
    }

    /** Put it in a small room, take out what cannot be heard but wastes the speaker, and set how loud it is. */
    private fun finish(t: Tape, loud: Float): FloatArray {
        val dry = t.s
        val tail = (0.12 * RATE).toInt()
        val wet = FloatArray(dry.size + tail)
        // Four echoes of slightly different lengths, blurred together.
        val lengths = intArrayOf(1019, 1361, 1597, 1951)
        for (length in lengths) {
            val line = FloatArray(length)
            var p = 0
            var dull = 0f
            for (i in wet.indices) {
                val back = line[p]
                dull += 0.42f * (back - dull)
                line[p] = (if (i < dry.size) dry[i] else 0f) + dull * 0.62f
                p = (p + 1) % length
                wet[i] += back * 0.25f
            }
        }
        for (length in intArrayOf(241, 83)) {
            val line = FloatArray(length)
            var p = 0
            for (i in wet.indices) {
                val back = line[p]
                val x = wet[i]
                wet[i] = back - 0.6f * x
                line[p] = x + 0.6f * wet[i]
                p = (p + 1) % length
            }
        }
        val out = FloatArray(wet.size) { (if (it < dry.size) dry[it] else 0f) + 0.16f * wet[it] }
        // Phone speakers give up below about 110 hertz.
        val k = exp(-2 * PI * 95 / RATE).toFloat()
        var x1 = 0f
        var y1 = 0f
        for (i in out.indices) {
            val y = k * (y1 + out[i] - x1)
            x1 = out[i]
            y1 = y
            out[i] = y
        }
        var peak = 1e-6f
        for (v in out) peak = max(peak, abs(v))
        val fade = (0.05 * RATE).toInt()
        for (i in out.indices) {
            val v = out[i] / peak * loud
            // Round off the very tops instead of letting them stand alone.
            out[i] = (v * (1 - 0.12f * v * v)) * min(1f, (out.size - 1 - i) / fade.toFloat()) * min(1f, i / 10f)
        }
        return out
    }
}

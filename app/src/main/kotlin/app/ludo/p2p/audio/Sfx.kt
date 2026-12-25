package app.ludo.p2p.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The game's sounds, synthesized at startup instead of shipped as files. Each
 * is written once to the cache as a short WAV so [SoundPool] can play several
 * at once with low latency.
 */
class Sfx(context: Context) {
    enum class Sound { RATTLE, LAND, HOP, CAPTURE, HOME, WIN, POP }

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val ids = IntArray(Sound.entries.size)
    private val loaded = HashSet<Int>()

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) synchronized(loaded) { loaded.add(id) }
        }
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        thread(name = "sfx-synth", isDaemon = true) {
            try {
                for (s in Sound.entries) {
                    val file = File(dir, "${s.name.lowercase()}-v$VERSION.wav")
                    if (!file.exists()) file.writeBytes(wav(make(s)))
                    val id = pool.load(file.path, 1)
                    synchronized(loaded) { ids[s.ordinal] = id }
                }
            } catch (_: Throwable) {
                // No sound is better than no game.
            }
        }
    }

    fun play(sound: Sound, volume: Float = 0.8f, rate: Float = 1f) {
        val id = synchronized(loaded) { ids[sound.ordinal].takeIf { it in loaded } } ?: return
        pool.play(id, volume, volume, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun release() = pool.release()

    private companion object {
        const val RATE = 44_100

        /** Bump when a sound changes so the cached file is rewritten. */
        const val VERSION = 1

        fun make(s: Sound): ShortArray = when (s) {
            // Bone on wood: a handful of uneven knocks, each a little softer.
            Sound.RATTLE -> render(420) { t, noise ->
                KNOCKS.sumOf { (at, hz) -> if (t < at) 0.0 else exp(-(t - at) * 130.0) * (0.45 * tone(hz, t - at) + 0.5 * noise) } * (1.0 - t)
            }
            Sound.LAND -> render(130) { t, noise ->
                exp(-t * 60.0) * (0.6 * tone(320.0, t) + 0.25 * tone(910.0, t) + 0.5 * noise)
            }
            Sound.HOP -> render(70) { t, noise ->
                exp(-t * 90.0) * (0.6 * tone(560.0, t) + 0.2 * tone(1390.0, t) + 0.25 * noise)
            }
            // Swept off the board: a drop in pitch and a brush of cloth.
            Sound.CAPTURE -> render(380) { t, noise ->
                0.6 * exp(-t * 9.0) * tone(520.0 - 520.0 * t, t) + 0.8 * exp(-t * 14.0) * noise
            }
            Sound.HOME -> render(520) { t, _ -> bell(587.0, t) * 0.55 + (if (t > 0.11) bell(880.0, t - 0.11) * 0.6 else 0.0) }
            // Someone spoke: a small bubble, rising.
            Sound.POP -> render(110) { t, _ -> 0.5 * exp(-t * 38.0) * tone(480.0 + 2600.0 * t, t) }
            Sound.WIN -> render(1300) { t, _ ->
                listOf(587.0, 740.0, 880.0, 1175.0).withIndex().sumOf { (i, hz) -> if (t < i * 0.15) 0.0 else 0.36 * bell(hz, t - i * 0.15) }
            }
        }

        val KNOCKS = listOf(0.0 to 720.0, 0.07 to 940.0, 0.12 to 660.0, 0.20 to 1010.0, 0.26 to 780.0, 0.35 to 700.0)

        fun tone(hz: Double, t: Double): Double = sin(2.0 * PI * hz * t)
        fun bell(hz: Double, t: Double): Double =
            exp(-t * 6.5) * tone(hz, t) + 0.3 * exp(-t * 12.0) * tone(hz * 2.76, t)

        fun render(millis: Int, wave: (t: Double, noise: Double) -> Double): ShortArray {
            val n = RATE * millis / 1000
            val random = Random(7)
            var smooth = 0.0
            return ShortArray(n) { i ->
                // Low-passed noise sounds like wood; white noise sounds like hiss.
                smooth += 0.35 * (random.nextDouble() * 2.0 - 1.0 - smooth)
                // A few samples of fade at each end avoid clicks.
                val edge = minOf(i / 40.0, (n - i) / 200.0, 1.0)
                (wave(i.toDouble() / RATE, smooth) * edge).coerceIn(-1.0, 1.0).times(Short.MAX_VALUE * 0.9).toInt().toShort()
            }
        }

        /** 16-bit mono PCM in a minimal WAV container. */
        fun wav(samples: ShortArray): ByteArray {
            val dataBytes = samples.size * 2
            val b = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
            b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            b.putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            b.put("data".toByteArray()).putInt(dataBytes)
            for (s in samples) b.putShort(s)
            return b.array()
        }
    }
}

package app.ludo.p2p.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import app.ludo.p2p.R
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Plays what [Synth] makes, and the die, which is a recording. Each made sound is written once to the cache as a short
 * WAV, so [SoundPool] can play several at once with low latency.
 */
class Sfx(context: Context, private val wanted: () -> Boolean = { true }) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val ids = Sound.entries.map { IntArray(it.kinds) }
    private val turn = IntArray(Sound.entries.size)
    private val loaded = HashSet<Int>()

    /** How loud the game may be, 0 to 1. It gives way to voices. */
    var level = 1f

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) synchronized(loaded) { loaded.add(id) }
        }
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        thread(name = "sfx-synth", isDaemon = true) {
            try {
                val now = HashSet<String>()
                RECORDED.forEachIndexed { kind, id -> pool.load(context, id, 1).let { synchronized(loaded) { ids[Sound.ROLL.ordinal][kind] = it } } }
                for (s in Sound.entries - Sound.ROLL) for (kind in 0 until s.kinds) {
                    val file = File(dir, "${s.name.lowercase()}-$kind-v$VERSION.wav")
                    now += file.name
                    if (!file.exists()) {
                        // Whole or not at all, in case the app is closed halfway.
                        val part = File(dir, "${file.name}.part")
                        part.writeBytes(wav(Synth.make(s, kind)))
                        part.renameTo(file)
                    }
                    val id = pool.load(file.path, 1)
                    synchronized(loaded) { ids[s.ordinal][kind] = id }
                }
                dir.listFiles()?.filter { it.name !in now }?.forEach { it.delete() }
            } catch (_: Throwable) {
                // No sound is better than no game.
            }
        }
    }

    fun play(sound: Sound, volume: Float = 1f, rate: Float = 1f) {
        if (!wanted()) return
        val kind = turn[sound.ordinal]
        turn[sound.ordinal] = (kind + 1) % sound.kinds
        val id = synchronized(loaded) { ids[sound.ordinal][kind].takeIf { it in loaded } } ?: return
        val v = (volume * level).coerceIn(0f, 1f)
        if (v == 0f) return
        pool.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun release() = pool.release()

    private companion object {
        /** Bump when a sound changes so the cached files are made again. */
        const val VERSION = 4

        /** A die thrown on a table, from Casino Audio by Kenney (kenney.nl), CC0. */
        val RECORDED = intArrayOf(R.raw.die_roll_1, R.raw.die_roll_2)
    }
}

/** 16-bit mono PCM in a minimal WAV container. */
internal fun wav(samples: FloatArray): ByteArray {
    val dataBytes = samples.size * 2
    val b = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
    b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
    b.putInt(Synth.RATE).putInt(Synth.RATE * 2).putShort(2).putShort(16)
    b.put("data".toByteArray()).putInt(dataBytes)
    for (s in samples) b.putShort((s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
    return b.array()
}

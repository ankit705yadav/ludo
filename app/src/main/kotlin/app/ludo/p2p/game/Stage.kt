package app.ludo.p2p.game

import app.ludo.p2p.audio.Sound
import app.ludo.p2p.audio.Synth
import ludo.core.rules.Effect
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.OFF
import ludo.core.rules.Phase
import ludo.core.rules.START
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/**
 * What the eye sees, which trails what has happened. The match moves on the
 * moment an event is applied; its effects queue up here and are played one
 * after another. When events arrive faster than they can be shown the stage
 * hurries, and if it falls hopelessly behind it jumps to the present.
 */
class Stage(private val sound: (Sound, Float) -> Unit) {
    private class Act(val nanos: Long, val begin: () -> Unit = {}, val end: () -> Unit = {})

    /** A token in flight: from one progress to another, or straight back to the yard. */
    class Flight(val piece: Int, val from: Int, val to: Int) {
        var t = 0f
    }

    /** Progress of every token as drawn. */
    val shown = IntArray(16) { OFF }
    var flight: Flight? = null
        private set

    var die = 0
        private set
    var dieSeat = NOBODY
        private set
    var tumbling = false
        private set

    /** Runs from 0 to 1 as the die comes to rest. */
    var landing = 1f
        private set

    /** Seconds on the stage clock, for anything that pulses or spins. */
    var clock = 0f
        private set

    /** The last thing worth a sentence. */
    var note: Effect? = null
        private set

    /** The phone has animations turned off: things go straight to where they belong, and only sentences take time. */
    var calm = false

    private val queue = ArrayDeque<Act>()
    private var current: Act? = null
    private var spent = 0L

    val isIdle: Boolean get() = current == null && queue.isEmpty()

    /** How many times it has skipped to the present, for whoever is following along. */
    var jumps = 0
        private set

    /** Show [s] as it is, with nothing left to play. */
    fun jumpTo(s: GameState) {
        jumps++
        queue.clear()
        current = null
        flight = null
        s.tokens.copyInto(shown)
        tumbling = s.phase == Phase.NONCE || s.phase == Phase.REVEAL
        landing = 1f
        die = s.die
        dieSeat = if (s.phase == Phase.ROLL || s.isOver) NOBODY else s.toMove
        note = null
    }

    /** The player tapped the die: it starts at once, and lands when the number is known. */
    fun startTumbling(seat: Int) {
        if (tumbling) return
        tumbling = true
        dieSeat = seat
        note = null
        sound(Sound.SHAKE, 1f)
    }

    fun stopTumbling() {
        tumbling = false
    }

    fun play(effects: List<Effect>, after: GameState) {
        for (e in effects) when (e) {
            is Effect.RollBegan -> add(TUMBLE_NANOS, { startTumbling(e.seat) })
            is Effect.Rolled -> add(LAND_NANOS, {
                tumbling = false
                die = e.die
                dieSeat = e.seat
                landing = 0f
                // Otherwise it is heard when it is seen to touch the cloth: see Scene.
                if (calm) sound(Sound.SETTLE, 1f)
            }, { landing = 1f })
            is Effect.RollVoid, is Effect.NoMove -> {
                add(READ_NANOS, {
                    note = e
                    sound(Sound.NOTHING, 1f)
                })
            }
            is Effect.Moved -> move(e)
            is Effect.Captured -> {
                val piece = e.seat * TOKENS + e.token
                add(SWEEP_NANOS, {
                    note = e
                    flight = Flight(piece, e.from, YARD)
                    sound(Sound.SNAP, 1f)
                }, { settle(piece, YARD) })
            }
            is Effect.GotHome -> add(BEAT_NANOS, {
                note = e
                sound(Sound.PETAL, 1f)
            })
            is Effect.Placed -> add(BEAT_NANOS, {
                note = e
                if (e.place == 1) sound(Sound.WIN, 1f)
            })
            is Effect.Retired -> add(BEAT_NANOS, {
                note = e
                // Their roll, if they left in the middle of one, will never land.
                if (tumbling && dieSeat == e.seat) {
                    tumbling = false
                    die = 0
                    dieSeat = NOBODY
                }
                for (t in 0 until TOKENS) shown[e.seat * TOKENS + t] = after.token(e.seat, t)
            })
            Effect.GameOver -> add(BEAT_NANOS, { dieSeat = NOBODY })
            Effect.NewGame -> add(BEAT_NANOS, { jumpKeepingQueue(after) })
        }
        if (queue.size > HOPELESS) jumpTo(after)
    }

    private fun jumpKeepingQueue(s: GameState) {
        // The first moves of the new game may already be queued behind this.
        for (i in shown.indices) shown[i] = if (s.tokens[i] == OFF) OFF else YARD
        die = 0
        dieSeat = NOBODY
        note = null
    }

    private fun move(e: Effect.Moved) {
        val piece = e.seat * TOKENS + e.token
        if (e.from == YARD) {
            hop(piece, YARD, START, 0)
        } else {
            for (at in e.from until e.to) hop(piece, at, at + 1, at - e.from)
        }
    }

    private fun hop(piece: Int, from: Int, to: Int, nth: Int) = add(HOP_NANOS, {
        note = null
        flight = Flight(piece, from, to)
    }, {
        settle(piece, to)
        // Each step is a note higher, so the ear can count the move.
        if (from == YARD) sound(Sound.OUT, 1f) else if (to != HOME) sound(Sound.HOP, Synth.climb(nth))
    })

    private fun settle(piece: Int, at: Int) {
        shown[piece] = at
        flight = null
    }

    private fun add(nanos: Long, begin: () -> Unit = {}, end: () -> Unit = {}) {
        queue.addLast(Act(if (calm && nanos != READ_NANOS) 1L else nanos, begin, end))
    }

    fun onFrame(elapsedNanos: Long) {
        clock += elapsedNanos / 1e9f
        var left = when {
            queue.size > 40 -> elapsedNanos * 12
            queue.size > 14 -> elapsedNanos * 4
            else -> elapsedNanos
        }
        while (true) {
            val act = current ?: (queue.removeFirstOrNull() ?: return).also {
                current = it
                spent = 0L
                it.begin()
            }
            val step = minOf(left, act.nanos - spent)
            spent += step
            left -= step
            val t = spent.toFloat() / act.nanos
            flight?.t = t
            if (landing < 1f) landing = t
            if (spent < act.nanos) return
            act.end()
            // The act may have jumped the stage and cleared itself.
            if (current === act) current = null
        }
    }

    private companion object {
        const val MS = 1_000_000L
        const val TUMBLE_NANOS = 420 * MS
        const val LAND_NANOS = 420 * MS
        const val READ_NANOS = 950 * MS
        const val HOP_NANOS = 130 * MS
        const val SWEEP_NANOS = 380 * MS
        const val BEAT_NANOS = 260 * MS

        /** More than a few turns' worth. */
        const val HOPELESS = 160
    }
}

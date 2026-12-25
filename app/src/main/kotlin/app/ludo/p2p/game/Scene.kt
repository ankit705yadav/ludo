package app.ludo.p2p.game

import app.ludo.p2p.audio.Sound
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD
import kotlin.math.max
import kotlin.math.min

/** One step of a move, sewn onto the cloth behind the piece. */
class Hop(val seat: Int, val from: Int, val to: Int)

/**
 * Everything on the cloth that moves for the eye alone: the light, the thread
 * behind a moving piece, the dice in the air. It watches [Stage] and is never
 * waited for, so nothing here can slow a game down, and when the stage jumps
 * it lets go of everything at once.
 */
class Scene(private val stage: Stage, private val sound: (Sound, Float) -> Unit = { _, _ -> }, private val landed: () -> Unit = {}) {
    /** Everybody has a die of their own, which lies by their corner and shows what they last rolled. */
    val dice = List(SEATS) { DieMotion() }

    /** How far each die is brought forward, 0 to 1: only the one whose turn it is matters. */
    val forward = FloatArray(SEATS)

    /** The thread behind the piece that moved last. It is pulled out when the next roll begins. */
    val trail = ArrayList<Hop>()

    /** How much of the trail has been pulled out again, 0 to 1. */
    var pulled = 0f
        private set
    private var pulling = false

    /** Where a piece was last sent back from, and how far the cloth has settled since, 0 to 1. */
    var tugged: Hop? = null
        private set
    var settled = 1f
        private set

    /** How much of each player's newest petal is sewn. */
    val petal = FloatArray(SEATS) { 1f }
    private val home = IntArray(SEATS)

    /** Who won, and how far round the hem their thread has got. */
    var winner = NOBODY
        private set
    var hem = 1f
        private set

    /** How far the last stitch of the trail has got, 0 to 1. */
    var needle = 1f
        private set

    /** The corner that was lit and the corner that is, and how far the light has moved between them. */
    var litFrom = NOBODY
        private set
    var lit = NOBODY
        private set
    var lightShift = 1f
        private set

    private var jumps = -1
    private var wasTumbling = false
    private var wasLanding = 1f
    private var flight: Stage.Flight? = null
    private var tosses = 0
    private var rolling = false

    val isMoving: Boolean get() = lightShift < 1f || dice.any { it.isMoving } || forward.indices.any { forward[it] != goal(it) } || pulling || settled < 1f || hem < 1f || petal.any { it < 1f }

    /**
     * [holder] is the seat the die is with, or NOBODY to light the whole cloth.
     * [near] is whether that seat sits at the bottom of the screen. True when
     * something changed at a stroke and has to be drawn again.
     */
    fun follow(elapsedNanos: Long, holder: Int, near: Boolean, first: Int = NOBODY): Boolean {
        // With animations off everything here is over as soon as it begins.
        val seconds = if (stage.calm) 60f else elapsedNanos / 1e9f
        val jumped = jumps != stage.jumps
        if (jumped) {
            jumps = stage.jumps
            trail.clear()
            pulling = false
            settled = 1f
            petal.fill(1f)
            for (seat in 0 until SEATS) home[seat] = homeCount(seat)
            winner = first
            hem = 1f
            flight = null
            wasTumbling = stage.tumbling
            wasLanding = 1f
            lit = holder
            litFrom = holder
            lightShift = 1f
            for (seat in 0 until SEATS) forward[seat] = goal(seat)
            for (d in dice) d.lie(d.shows)
            val roller = stage.dieSeat
            if (roller != NOBODY) {
                if (stage.die in 1..6) dice[roller].lie(stage.die)
                if (stage.tumbling && !stage.calm) dice[roller].toss(++tosses, if (near) 1f else -1f)
            }
        }

        if (holder != lit) {
            litFrom = lit
            lit = holder
            lightShift = 0f
        }
        if (lightShift < 1f) lightShift = (lightShift + seconds / LIGHT_SECONDS).coerceAtMost(1f)

        for (seat in 0 until SEATS) {
            val goal = goal(seat)
            forward[seat] = if (forward[seat] < goal) min(goal, forward[seat] + seconds / LIGHT_SECONDS) else max(goal, forward[seat] - seconds / LIGHT_SECONDS)
        }

        val roller = stage.dieSeat
        val die = if (roller == NOBODY) null else dice[roller]
        if (stage.tumbling && !wasTumbling) {
            if (!stage.calm) die?.toss(++tosses, if (near) 1f else -1f)
            rolling = false
            pulling = trail.isNotEmpty()
            pulled = 0f
        }
        if (die != null) {
            if (stage.landing < 1f && (wasLanding >= 1f || stage.landing < wasLanding) && stage.die in 1..6) die.land(stage.die)
            // A roll that will never land, because its player left.
            if (wasTumbling && !stage.tumbling && stage.landing >= 1f && die.isMoving) die.lie(if (stage.die in 1..6) stage.die else 1)
            // The whole roll went by between two frames.
            if (!stage.tumbling && !die.isMoving && stage.die in 1..6 && die.shows != stage.die) die.lie(stage.die)
        }
        // Nobody else's can still be in the air.
        for (seat in 0 until SEATS) if (seat != roller && dice[seat].isMoving) dice[seat].lie(dice[seat].shows)
        wasTumbling = stage.tumbling
        wasLanding = stage.landing
        die?.step(seconds, stage.landing)
        // One recording holds the whole roll, from the first touch on.
        if (die != null && die.knock > 0f && !rolling) {
            rolling = true
            sound(Sound.ROLL, 1f)
        }
        if (die != null && die.settled) landed()

        val f = stage.flight
        if (f !== flight) {
            flight = f
            if (f != null) {
                val hop = Hop(f.piece / TOKENS, f.from, f.to)
                if (f.to == YARD) {
                    tugged = hop
                    settled = 0f
                } else {
                    // The old thread is gone before a new one is begun.
                    if (pulling || trail.isNotEmpty() && trail.last().seat != hop.seat) trail.clear()
                    pulling = false
                    trail += hop
                }
            }
        }
        if (pulling) {
            pulled += seconds / PULL_SECONDS
            if (pulled >= 1f) {
                pulling = false
                trail.clear()
            }
        }
        if (!pulling) pulled = 0f
        settled = (settled + seconds / SETTLE_SECONDS).coerceAtMost(1f)
        for (seat in 0 until SEATS) {
            val now = homeCount(seat)
            if (now > home[seat]) petal[seat] = 0f else if (now < home[seat]) petal[seat] = 1f
            home[seat] = now
            petal[seat] = (petal[seat] + seconds / PETAL_SECONDS).coerceAtMost(1f)
        }
        // The hem is sewn once the piece that won has been seen to get home.
        if (first == NOBODY) winner = NOBODY else if (first != winner && home[first] == TOKENS) {
            winner = first
            hem = 0f
        }
        hem = (hem + seconds / HEM_SECONDS).coerceAtMost(1f)
        needle = if (f != null && f.to != YARD) f.t else 1f
        return jumped
    }

    private fun homeCount(seat: Int) = (0 until TOKENS).count { stage.shown[seat * TOKENS + it] == HOME }

    private fun goal(seat: Int) = if (seat == lit) 1f else 0f

    private companion object {
        const val LIGHT_SECONDS = 0.45f
        const val PULL_SECONDS = 0.30f
        const val SETTLE_SECONDS = 0.70f
        const val PETAL_SECONDS = 0.75f
        const val HEM_SECONDS = 1.9f
    }
}

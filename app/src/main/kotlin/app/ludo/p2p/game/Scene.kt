package app.ludo.p2p.game

import app.ludo.p2p.look.ease
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** One step of a move, sewn onto the cloth behind the piece. */
class Hop(val seat: Int, val from: Int, val to: Int)

/**
 * Everything on the cloth that moves for the eye alone: the light, the thread
 * behind a moving piece, the die in the air. It watches [Stage] and is never
 * waited for, so nothing here can slow a game down, and when the stage jumps
 * it lets go of everything at once.
 */
class Scene(private val stage: Stage) {
    val die = DieMotion()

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

    /** Which end of the cloth the die lies at: 0 at the top, 1 at the bottom. */
    var dieAt = 1f
        private set
    private var dieGoal = 1f
    private var dieStart = 1f
    private var dieGone = 1f

    private var jumps = -1
    private var wasTumbling = false
    private var wasLanding = 1f
    private var flight: Stage.Flight? = null
    private var tosses = 0

    val isMoving: Boolean get() = lightShift < 1f || dieGone < 1f || die.isMoving || pulling || settled < 1f || hem < 1f || petal.any { it < 1f }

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
            settleDie(near)
            die.lie(if (stage.die in 1..6) stage.die else 1)
            if (stage.tumbling && !stage.calm) die.toss(++tosses, if (near) 1f else -1f)
        }

        if (holder != lit) {
            litFrom = lit
            lit = holder
            lightShift = 0f
        }
        if (lightShift < 1f) lightShift = (lightShift + seconds / LIGHT_SECONDS).coerceAtMost(1f)

        val goal = if (near) 1f else 0f
        if (goal != dieGoal) {
            dieGoal = goal
            dieStart = dieAt
            dieGone = 0f
        }
        if (stage.tumbling && !wasTumbling) {
            // Whoever rolls picks it up first, so it is on their side whatever it was doing.
            settleDie(near)
            if (!stage.calm) die.toss(++tosses, if (near) 1f else -1f)
            pulling = trail.isNotEmpty()
            pulled = 0f
        }
        if (dieGone < 1f) {
            dieGone = (dieGone + seconds / PASS_SECONDS).coerceAtMost(1f)
            dieAt = dieStart + (dieGoal - dieStart) * ease(dieGone)
        }
        if (stage.landing < 1f && (wasLanding >= 1f || stage.landing < wasLanding) && stage.die in 1..6) die.land(stage.die)
        // A roll that will never land: its player left.
        if (wasTumbling && !stage.tumbling && stage.landing >= 1f && die.isMoving) die.lie(if (stage.die in 1..6) stage.die else 1)
        // The whole roll went by between two frames.
        if (!stage.tumbling && !die.isMoving && stage.die in 1..6 && die.shows != stage.die) die.lie(stage.die)
        wasTumbling = stage.tumbling
        wasLanding = stage.landing
        die.step(seconds, stage.landing)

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

    private fun settleDie(near: Boolean) {
        dieGoal = if (near) 1f else 0f
        dieAt = dieGoal
        dieGone = 1f
    }

    private companion object {
        const val LIGHT_SECONDS = 0.45f
        const val PASS_SECONDS = 0.36f
        const val PULL_SECONDS = 0.30f
        const val SETTLE_SECONDS = 0.70f
        const val PETAL_SECONDS = 0.75f
        const val HEM_SECONDS = 1.9f
    }
}

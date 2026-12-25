package app.ludo.p2p.game

import app.ludo.p2p.look.Chance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** A turn in space, as a quaternion. */
class Turn(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(o: Turn) = Turn(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )

    fun back() = Turn(w, -x, -y, -z)

    /** Where the direction ([a], [b], [c]) ends up. x is right, y is down, z is towards the eye. */
    fun of(a: Float, b: Float, c: Float): FloatArray {
        val q = this * Turn(0f, a, b, c) * back()
        return floatArrayOf(q.x, q.y, q.z)
    }

    companion object {
        val NONE = Turn(1f, 0f, 0f, 0f)
        fun about(x: Float, y: Float, z: Float, angle: Float): Turn {
            val n = sqrt(x * x + y * y + z * z)
            val s = sin(angle / 2) / n
            return Turn(cos(angle / 2), x * s, y * s, z * s)
        }
    }
}

/** The six faces: which number, and which way it points on a die lying with its one up. Opposite faces add up to seven. */
class Side(val n: Int, val x: Float, val y: Float, val z: Float)

val SIDES = listOf(
    Side(1, 0f, 0f, 1f), Side(6, 0f, 0f, -1f), Side(2, 0f, 1f, 0f), Side(5, 0f, -1f, 0f), Side(3, 1f, 0f, 0f), Side(4, -1f, 0f, 0f),
)

/**
 * How the die moves through the air. A throw starts before anybody knows the
 * number, so it tumbles for as long as it has to; once the number is known it
 * goes on turning the way it was going and comes to rest with that face up.
 *
 * Distances are in die widths. It only follows [Stage] and never holds it up.
 */
class DieMotion {
    var turn = facing(1, 0.1f)
        private set

    /** Away from where it will lie. */
    var x = 0f
        private set
    var y = 0f
        private set

    /** Above the cloth. */
    var z = 0f
        private set

    private var chance = Chance(1)
    private var thrown = 0f
    private var tumbling = false
    private var from = Turn.NONE
    private var spin = Turn.NONE
    private var axisX = 1f
    private var axisY = 0.4f
    private var landFrom = 0f
    private var landing = 1f

    /** The number it lies on, or is about to. */
    var shows = 1
        private set

    /** Lie still with [n] up, as after coming back to a game. */
    fun lie(n: Int) {
        tumbling = false
        landing = 1f
        shows = n
        turn = facing(n, REST[n % REST.size])
        x = 0f
        y = 0f
        z = 0f
    }

    /** Thrown from below when [up] is 1, or from the far side when it is -1. */
    fun toss(seed: Int, up: Float) {
        chance = Chance(seed.toLong())
        tumbling = true
        thrown = 0f
        from = turn
        axisX = up * (0.9f + 0.2f * chance.next())
        axisY = chance.either() * 0.55f
        startX = chance.either() * 0.9f
        startY = up * 1.5f
    }

    private var startX = 0f
    private var startY = 0f

    /** The number is known: [n]. */
    fun land(n: Int) {
        shows = n
        tumbling = false
        landing = 0f
        from = turn
        landFrom = z
        // Of the ways to lie with that face up, the one that needs least turning.
        val ends = (0 until 4).map { facing(n, it * (PI / 2).toFloat() + REST[n % REST.size]) }
        val best = ends.maxBy { abs((it * from.back()).w) }
        var d = best * from.back()
        if (d.w < 0) d = Turn(-d.w, -d.x, -d.y, -d.z)
        spin = d
    }

    /** How hard it struck the cloth in the last step, 0 when it did not. */
    var knock = 0f
        private set

    /** It touched down for the last time in the last step. */
    var settled = false
        private set

    val isMoving: Boolean get() = tumbling || landing < 1f

    fun step(seconds: Float, landed: Float) {
        knock = 0f
        settled = false
        if (tumbling) {
            val bounces = bounces()
            thrown += seconds
            if (bounces() > bounces) knock = max(0.22f, exp(-thrown * 1.7f))
            // Fast at first, then an even roll for as long as the number takes.
            val angle = 15f * thrown + 1.6f * (1 - exp(-thrown * 5f))
            turn = Turn.about(axisX, axisY, 0.25f * sin(thrown * 2f), angle) * from
            val come = 1 - (1 - (thrown / 0.40f).coerceAtMost(1f)).let { it * it * it }
            x = startX * (1 - come) + 0.10f * sin(thrown * 6.1f) * come
            y = startY * (1 - come) + 0.08f * sin(thrown * 7.3f) * come
            z = max(0.22f, exp(-thrown * 1.7f)) * abs(sin(thrown * BOUNCE + LEAVE)) * 1.15f
        } else if (landing < 1f) {
            val before = landing
            landing = max(landing, landed)
            settled = before < 0.5f && landing >= 0.5f
            val t = 1 - (1 - landing) * (1 - landing) * (1 - landing)
            // The last full turn dies away into the way it will lie.
            val angle = 2 * acos(spin.w.coerceIn(-1f, 1f))
            val round = Turn.about(axisX, axisY, 0f, (2 * PI).toFloat() * t)
            val part = if (angle < 0.001f) Turn.NONE else Turn.about(spin.x, spin.y, spin.z, angle * t)
            turn = part * round * from
            x *= 1 - t
            y *= 1 - t
            z = landFrom * (1 - landing).let { it * it } + 0.30f * abs(sin(landing * PI.toFloat() * 2)) * (1 - landing)
            if (landing >= 1f) lie(shows)
        }
    }

    private fun bounces() = ((thrown * BOUNCE + LEAVE) / PI.toFloat()).toInt()

    private companion object {
        /** Quick bounces, about as far apart as those that are heard, beginning in the air. */
        const val BOUNCE = 15f
        const val LEAVE = 1.4f

        /** People never leave a die quite square. */
        val REST = floatArrayOf(-0.10f, 0.13f, -0.16f, 0.09f, -0.07f, 0.15f, -0.12f)

        /** Lying with [n] up and turned by [yaw]. */
        fun facing(n: Int, yaw: Float): Turn {
            val half = (PI / 2).toFloat()
            val up = when (n) {
                1 -> Turn.NONE
                6 -> Turn.about(1f, 0f, 0f, 2 * half)
                2 -> Turn.about(1f, 0f, 0f, half)
                5 -> Turn.about(1f, 0f, 0f, -half)
                3 -> Turn.about(0f, 1f, 0f, -half)
                else -> Turn.about(0f, 1f, 0f, half)
            }
            return Turn.about(0f, 0f, 1f, yaw) * up
        }
    }
}

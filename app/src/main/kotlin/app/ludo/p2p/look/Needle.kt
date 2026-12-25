package app.ludo.p2p.look

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sews figures onto [f] in its own small coordinates: the origin is at
 * ([x], [y]), one unit is [size] pixels, turned by [turn] and mirrored when
 * [flip] is -1. Everything embroidered is made of these few stitches.
 */
class Needle(
    private val f: Fabric,
    private val x: Float,
    private val y: Float,
    private val size: Float,
    turn: Float = 0f,
    private val flip: Float = 1f,
    /** Thickness of the thread in pixels. */
    private val thread: Float,
    private val chance: Chance = Chance(1),
    /** How far the thread stands up from the cloth: 1 as it falls, less when it is pulled tight. */
    private val rise: Float = 1f,
) {
    private val c = cos(turn)
    private val s = sin(turn)

    private fun px(u: Float, v: Float) = x + (u * flip * c - v * s) * size
    private fun py(u: Float, v: Float) = y + (u * flip * s + v * c) * size

    fun line(u0: Float, v0: Float, u1: Float, v1: Float, colour: Tint, w: Float = 1f) =
        f.stitch(px(u0, v0), py(u0, v0), px(u1, v1), py(u1, v1), thread * w, colour, rise = rise)

    fun knot(u: Float, v: Float, colour: Tint, w: Float = 1f) = f.knot(px(u, v), py(u, v), thread * w, colour)

    /** A leaf, petal or body from one point to another, filled with stitches lying slantwise across it. */
    fun leaf(u0: Float, v0: Float, u1: Float, v1: Float, half: Float, colour: Tint, fat: Float = 0.5f, slant: Float = 0.35f, w: Float = 1f) {
        val du = u1 - u0
        val dv = v1 - v0
        val length = sqrt(du * du + dv * dv)
        val nu = -dv / length
        val nv = du / length
        val steps = max(3, (length * size / (thread * w * 0.74f)).toInt())
        for (i in 0..steps) {
            val t = (i + 0.5f) / (steps + 1)
            // Fattest at [fat] of the way along.
            val k = if (t < fat) t / fat else (1 - t) / (1 - fat)
            val r = half * sqrt(max(0f, k * (2 - k)))
            val lean = slant * r
            val a = u0 + du * t
            val b = v0 + dv * t
            line(
                a - nu * r - du / length * lean, b - nv * r - dv / length * lean,
                a + nu * r + du / length * lean, b + nv * r + dv / length * lean,
                colour, w,
            )
        }
    }

    /** A rope of short overlapping stitches along a curve. */
    fun stem(points: Int, colour: Tint, w: Float = 1f, curve: (Float) -> Pair<Float, Float>) = along(points, 0.62f, 1.7f, colour, w, 0.16f, curve)

    /** Separate stitches along a curve, with cloth showing between. */
    fun running(points: Int, colour: Tint, w: Float = 1f, stitch: Float = 2.6f, gap: Float = 1.5f, curve: (Float) -> Pair<Float, Float>) =
        along(points, stitch + gap, stitch, colour, w, 0f, curve)

    private fun along(points: Int, pitch: Float, stitch: Float, colour: Tint, w: Float, lean: Float, curve: (Float) -> Pair<Float, Float>) {
        val us = FloatArray(points + 1)
        val vs = FloatArray(points + 1)
        val run = FloatArray(points + 1)
        for (i in 0..points) {
            val (u, v) = curve(i.toFloat() / points)
            us[i] = u
            vs[i] = v
            if (i > 0) run[i] = run[i - 1] + sqrt((u - us[i - 1]) * (u - us[i - 1]) + (v - vs[i - 1]) * (v - vs[i - 1]))
        }
        val t = thread * w / size
        val total = run[points]
        val n = max(1, Math.round(total / (pitch * t)))
        val step = total / n
        val long = min(stitch * t, if (lean == 0f) step * stitch / pitch else stitch * t)
        var k = 0
        fun at(d: Float): Pair<Float, Float> {
            while (k < points - 1 && run[k + 1] < d) k++
            while (k > 0 && run[k] > d) k--
            val q = ((d - run[k]) / max(1e-6f, run[k + 1] - run[k])).coerceIn(-0.5f, 1.5f)
            return us[k] + (us[k + 1] - us[k]) * q to vs[k] + (vs[k + 1] - vs[k]) * q
        }
        for (i in 0 until n) {
            val mid = (i + 0.5f) * step
            val (a, b) = at(mid - long / 2)
            val (p, q) = at(mid + long / 2)
            val du = p - a
            val dv = q - b
            val off = lean + if (lean == 0f) chance.either() * 0.05f else 0f
            f.stitch(
                px(a - dv * off, b + du * off), py(a - dv * off, b + du * off),
                px(p + dv * off, q - du * off), py(p + dv * off, q - du * off),
                thread * w, colour, tone = 1f + 0.05f * chance.either(), rise = rise,
            )
        }
    }
}

fun circle(r: Float): (Float) -> Pair<Float, Float> = { t -> (cos(t * 2 * PI).toFloat() * r) to (sin(t * 2 * PI).toFloat() * r) }

fun straight(u0: Float, v0: Float, u1: Float, v1: Float): (Float) -> Pair<Float, Float> = { t -> (u0 + (u1 - u0) * t) to (v0 + (v1 - v0) * t) }

// ------------------------------------------------------------------- shapes

/** Distance from the edge of a rounded box, negative inside. */
fun box(x: Float, y: Float, halfW: Float, halfH: Float, corner: Float): Float {
    val qx = abs(x) - halfW + corner
    val qy = abs(y) - halfH + corner
    val ox = max(qx, 0f)
    val oy = max(qy, 0f)
    return min(max(qx, qy), 0f) + sqrt(ox * ox + oy * oy) - corner
}

/**
 * Each player's own mark, so that colour is never the only way to tell them
 * apart: a diamond, a peak, a ring and a cross. Distance from its edge, for a
 * mark about [r] from middle to tip.
 */
fun mark(seat: Int, x: Float, y: Float, r: Float): Float = when (seat) {
    0 -> (abs(x) / 0.80f + abs(y) - r) * 0.62f
    1 -> {
        val v = y - r * 0.12f
        max(v - r * 0.62f, (abs(x) * 1.62f - (v + r * 0.98f)) * 0.52f)
    }
    2 -> abs(sqrt(x * x + y * y) - r * 0.62f) - r * 0.23f
    else -> {
        val a = (x + y) * 0.7071f
        val b = (x - y) * 0.7071f
        min(box(a, b, r * 0.98f, r * 0.27f, r * 0.06f), box(a, b, r * 0.27f, r * 0.98f, r * 0.06f))
    }
}

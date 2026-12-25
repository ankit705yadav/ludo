package app.ludo.p2p.look

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A colour as three numbers from 0 to 1, for arithmetic. */
class Tint(val r: Float, val g: Float, val b: Float) {
    constructor(rgb: Int) : this(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)

    fun mix(o: Tint, t: Float) = Tint(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t)
    fun times(k: Float) = Tint(r * k, g * k, b * k)
}

/** Repeatable noise. The same seed must give the same cloth on every phone, so nothing here may depend on the device. */
class Chance(seed: Long) {
    private var s = seed * -7046029254386353131L + 0x632BE59BD9B4E019L

    fun next(): Float {
        s += -7046029254386353131L
        var z = s
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return ((z xor (z ushr 31)) ushr 40).toInt() / 16777216f
    }

    /** From -1 to 1. */
    fun either(): Float = next() * 2 - 1
    fun below(n: Int): Int = min(n - 1, (next() * n).toInt())
    fun <T> of(list: List<T>): T = list[below(list.size)]
}

/** Smooth noise over the plane, from -1 to 1, with features about one unit across. */
fun drift(x: Float, y: Float, seed: Int): Float {
    val xi = floor(x).toInt()
    val yi = floor(y).toInt()
    val fx = x - xi
    val fy = y - yi
    val u = fx * fx * (3 - 2 * fx)
    val v = fy * fy * (3 - 2 * fy)
    val a = grain(xi, yi, seed)
    val b = grain(xi + 1, yi, seed)
    val c = grain(xi, yi + 1, seed)
    val d = grain(xi + 1, yi + 1, seed)
    return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v
}

private fun grain(x: Int, y: Int, seed: Int): Float {
    var h = x * 374761393 + y * 668265263 + seed * 1274126177
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xffff) / 32767.5f - 1f
}

/** Noise that changes so slowly that every few pixels can share a value, worked out once. */
private class Slow(w: Int, h: Int, private val how: (Float, Float) -> Float) {
    private val across = w / STEP + 1
    private val values = FloatArray(across * (h / STEP + 1))

    init {
        rows(0, h / STEP + 1) { y -> for (x in 0 until across) values[y * across + x] = how(x * STEP.toFloat(), y * STEP.toFloat()) }
    }

    fun at(x: Int, y: Int): Float = values[(y / STEP) * across + x / STEP]

    private companion object {
        const val STEP = 3
    }
}

fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Do something for every row, on as many cores as there are. Rows must not depend on each other. */
internal fun rows(from: Int, to: Int, work: (Int) -> Unit) {
    if (to - from < 24) for (y in from until to) work(y) else IntStream.range(from, to).parallel().forEach(work)
}

/**
 * Something being sewn. Every pixel has a colour and a height; at the end
 * [lit] shines the one lamp on it, up and to the left, and it is the slopes
 * and shadows that make it look like cloth. Nothing is painted to look raised.
 *
 * Plain Kotlin with no Android in it, so it runs in tests and looks the same on
 * every version of Android. [cell] is a board square in pixels, the measure
 * that everything else is given in.
 */
class Fabric(val w: Int, val h: Int, val cell: Float, private val seed: Int) {
    private val r = FloatArray(w * h)
    private val g = FloatArray(w * h)
    private val b = FloatArray(w * h)

    /** Height in pixels. */
    private val z = FloatArray(w * h)

    /** How much is there at all: 0 is bare table. */
    private val a = FloatArray(w * h)

    /** How much of the weave shows: 1 is bare cloth, 0 is thread lying on it. */
    private val bare = FloatArray(w * h)

    /** How much it shines. Cotton does not; silk thread does a little. */
    private val sheen = FloatArray(w * h)

    /** Thread laid over other thread sinks into it instead of piling up. No cloth on the table is higher than this. */
    var sunk = cell * 0.27f

    // ------------------------------------------------------------- the cloth

    /**
     * Lay a piece of cloth. [edge] is the distance from its edge in pixels,
     * negative inside. [lift] is how far it stands above what it lies on.
     */
    fun lay(x0: Float, y0: Float, x1: Float, y1: Float, colour: Tint, lift: Float, uneven: Float = 0.05f, edge: (Float, Float) -> Float) {
        val left = max(0, floor(x0).toInt())
        val right = min(w, ceil(x1).toInt())
        val soft = max(1.5f, cell * 0.045f)
        val patch = (x0 * 31 + y0 * 17).toInt()
        val px = max(0, floor(x0).toInt())
        val py = max(0, floor(y0).toInt())
        val pool = Slow(right - px, min(h, ceil(y1).toInt()) - py) { x, y ->
            drift((x + px) / cell * 0.55f, (y + py) / cell * 0.55f, seed + patch) * 0.6f + drift((x + px) / cell * 1.9f, (y + py) / cell * 1.9f, seed + patch + 1) * 0.4f
        }
        rows(max(0, floor(y0).toInt()), min(h, ceil(y1).toInt())) { y ->
            for (x in left until right) {
                val d = edge(x + 0.5f, y + 0.5f)
                val cover = (0.5f - d).coerceIn(0f, 1f)
                if (cover <= 0f) continue
                val i = y * w + x
                // Dye takes unevenly, and gathers along a turned edge.
                val seam = ease(1f + d / (cell * 0.35f))
                val tone = 1f + uneven * pool.at(x - px, y - py) - uneven * 1.6f * seam
                r[i] += (colour.r * tone - r[i]) * cover
                g[i] += (colour.g * tone - g[i]) * cover
                b[i] += (colour.b * tone - b[i]) * cover
                a[i] = max(a[i], cover)
                bare[i] += (1f - bare[i]) * cover
                sheen[i] *= 1 - cover
                // The turned edge is a little fatter than the rest.
                val inside = (-d / soft).coerceIn(0f, 1f)
                z[i] += lift * (sqrt(inside * (2 - inside)) + 0.35f * seam * inside)
            }
        }
    }

    // ------------------------------------------------------------ the thread

    /** One stitch. It rises out of the cloth, lies on it, and goes back in, and its strands are twisted. [rise] below 1 pulls it down tight. */
    fun stitch(ax: Float, ay: Float, bx: Float, by: Float, width: Float, colour: Tint, shine: Float = 0.35f, tone: Float = 1f, rise: Float = 1f) {
        val dx = bx - ax
        val dy = by - ay
        val length = sqrt(dx * dx + dy * dy)
        if (length < 0.01f) return
        val ux = dx / length
        val uy = dy / length
        val half = width / 2
        val pad = half + 1.5f
        val y0 = max(0, floor(min(ay, by) - pad).toInt())
        val y1 = min(h - 1, ceil(max(ay, by) + pad).toInt())
        val x0 = max(0, floor(min(ax, bx) - pad).toInt())
        val x1 = min(w - 1, ceil(max(ax, bx) + pad).toInt())
        if (x0 > x1 || y0 > y1) return
        val mx = ((ax + bx) / 2).toInt().coerceIn(0, w - 1)
        val my = ((ay + by) / 2).toInt().coerceIn(0, h - 1)
        val base = z[my * w + mx].let { if (it > cell) it else it.coerceAtMost(sunk) }
        val strands = 6.2832f / max(2.2f, width * 0.62f)
        for (y in y0..y1) for (x in x0..x1) {
            val px = x + 0.5f - ax
            val py = y + 0.5f - ay
            val along = px * ux + py * uy
            val off = px * -uy + py * ux
            // Round ends.
            val over = if (along < half) half - along else if (along > length - half) along - length + half else 0f
            val d = sqrt(off * off + over * over)
            val cover = (half - d + 0.5f).coerceIn(0f, 1f)
            if (cover <= 0f) continue
            val i = y * w + x
            val e = (d / half).coerceAtMost(1f)
            val round = sqrt(1f - e * e)
            val dive = min(1f, (min(along, length - along) + half * 0.4f) / (half * 2.2f)).coerceAtLeast(0f)
            val height = base + rise * half * (0.35f + 1.05f * round) * (0.45f + 0.55f * dive)
            if (height < z[i] - half * 0.6f) continue
            val twist = sin((along + off * 1.15f) * strands)
            val t = tone * (1f + 0.09f * twist) * (0.80f + 0.20f * round)
            r[i] += (colour.r * t - r[i]) * cover
            g[i] += (colour.g * t - g[i]) * cover
            b[i] += (colour.b * t - b[i]) * cover
            a[i] = max(a[i], cover)
            bare[i] *= 1 - cover
            sheen[i] += (shine - sheen[i]) * cover
            z[i] += (height + 0.10f * half * twist * rise - z[i]) * cover
        }
    }

    /** A knot: thread wound round the needle and pulled down tight. */
    fun knot(cx: Float, cy: Float, radius: Float, colour: Tint) {
        val x0 = max(0, floor(cx - radius - 1).toInt())
        val x1 = min(w - 1, ceil(cx + radius + 1).toInt())
        for (y in max(0, floor(cy - radius - 1).toInt())..min(h - 1, ceil(cy + radius + 1).toInt())) for (x in x0..x1) {
            val px = x + 0.5f - cx
            val py = y + 0.5f - cy
            val d = sqrt(px * px + py * py)
            val cover = (radius - d + 0.5f).coerceIn(0f, 1f)
            if (cover <= 0f) continue
            val i = y * w + x
            val e = (d / radius).coerceAtMost(1f)
            val wound = sin(d / radius * 7f + kotlin.math.atan2(py, px))
            val t = 1f + 0.10f * wound
            r[i] += (colour.r * t - r[i]) * cover
            g[i] += (colour.g * t - g[i]) * cover
            b[i] += (colour.b * t - b[i]) * cover
            a[i] = max(a[i], cover)
            bare[i] *= 1 - cover
            sheen[i] += (0.3f - sheen[i]) * cover
            z[i] += (min(z[i], sunk) + radius * (0.3f + 0.9f * sqrt(1 - e * e)) + 0.06f * radius * wound - z[i]) * cover
        }
    }

    /**
     * Fill a shape with satin stitch: threads laid side by side at [angle].
     * [mask] says how much of each pixel is inside, row by row, placed at ([left], [top]).
     */
    fun satin(mask: FloatArray, mw: Int, mh: Int, left: Int, top: Int, colour: Tint, thread: Float, angle: Float, raise: Float) {
        val dome = blur(mask, mw, mh, raise)
        val nx = -sin(angle)
        val ny = cos(angle)
        val ux = cos(angle)
        val uy = sin(angle)
        rows(0, mh) { my ->
            for (mx in 0 until mw) {
                val x = mx + left
                val y = my + top
                if (x < 0 || y < 0 || x >= w || y >= h) continue
                val across = (mx * nx + my * ny) / thread
                val n = floor(across).toInt()
                // Neighbouring threads never end quite level.
                val slip = grain(n, 7, seed) * thread * 0.30f
                val cover = sample(mask, mw, mh, mx + ux * slip, my + uy * slip)
                if (cover <= 0.02f) continue
                val i = y * w + x
                val f = (across - n) * 2 - 1
                val round = sqrt(1 - f * f * 0.92f)
                val t = (0.70f + 0.30f * round) * (1f + 0.07f * grain(n, 3, seed))
                r[i] += (colour.r * t - r[i]) * cover
                g[i] += (colour.g * t - g[i]) * cover
                b[i] += (colour.b * t - b[i]) * cover
                a[i] = max(a[i], cover)
                bare[i] *= 1 - cover
                sheen[i] += (0.45f - sheen[i]) * cover
                val d = ((dome[my * mw + mx] - 0.35f) / 0.65f).coerceIn(0f, 1f)
                z[i] += (min(z[i], sunk) + raise * (0.40f + 0.75f * sqrt(d)) + thread * 0.42f * round - z[i]) * cover
            }
        }
    }

    private fun sample(m: FloatArray, mw: Int, mh: Int, x: Float, y: Float): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        fun at(cx: Int, cy: Int) = if (cx < 0 || cy < 0 || cx >= mw || cy >= mh) 0f else m[cy * mw + cx]
        val fx = x - xi
        val fy = y - yi
        val p = at(xi, yi) * (1 - fx) + at(xi + 1, yi) * fx
        val q = at(xi, yi + 1) * (1 - fx) + at(xi + 1, yi + 1) * fx
        return p + (q - p) * fy
    }

    /** Print on the cloth. Ink sinks in, takes unevenly, and leaves the weave to show through. */
    fun ink(mask: FloatArray, mw: Int, mh: Int, left: Int, top: Int, colour: Tint) = rows(0, mh) { my ->
        for (mx in 0 until mw) {
            val x = mx + left
            val y = my + top
            if (x < 0 || y < 0 || x >= w || y >= h || mask[my * mw + mx] <= 0f) continue
            val i = y * w + x
            val worn = 0.86f + 0.16f * drift(x / cell * 1.3f, y / cell * 1.3f, seed + 7) - 0.20f * max(0f, drift(x / cell * 6f, y / cell * 6f, seed + 8) - 0.35f)
            val k = mask[my * mw + mx] * worn.coerceIn(0f, 0.96f)
            r[i] += (colour.r - r[i]) * k
            g[i] += (colour.g - g[i]) * k
            b[i] += (colour.b - b[i]) * k
        }
    }

    /** Raise whatever is there by [by], for things that are round of themselves. */
    fun swell(by: (Float, Float) -> Float) = rows(0, h) { y -> for (x in 0 until w) if (a[y * w + x] > 0f) z[y * w + x] += by(x + 0.5f, y + 0.5f) }

    /** Darken what is already there, as a pencil or a fold would. */
    fun shade(x: Int, y: Int, amount: Float) {
        if (x < 0 || y < 0 || x >= w || y >= h) return
        val i = y * w + x
        r[i] *= 1 - amount
        g[i] *= 1 - amount
        b[i] *= 1 - amount
    }

    // -------------------------------------------------------------- the lamp

    /**
     * The finished picture as Android colours, one int a pixel, not
     * premultiplied. Anything standing above bare table throws its shadow there.
     * [relief] scales the slopes; [folds] adds the creases of cloth that was put away folded.
     */
    fun lit(relief: Float = 1f, folds: Boolean = false, weave: Weave? = null, underneath: ((Float, Float) -> Float)? = null): IntArray {
        val out = IntArray(w * h)
        val high = if (weave == null) z else FloatArray(w * h).also { sum ->
            rows(0, h) { y -> for (x in 0 until w) { val i = y * w + x; sum[i] = z[i] + if (bare[i] > 0f) weave.height(x, y) * bare[i] else 0f } }
        }
        val step = max(1f, cell * 0.022f)
        // Cloth never lies quite flat, and remembers being folded in four.
        val rollX = if (folds) Slow(w, h) { x, y -> drift(x / cell * 0.16f, y / cell * 0.16f, seed + 90) * 0.085f + crease(x - w * 0.5f) } else null
        val rollY = if (folds) Slow(w, h) { x, y -> drift(x / cell * 0.16f, y / cell * 0.16f, seed + 91) * 0.085f + crease(y - h * 0.5f) } else null
        rows(0, h) { y ->
            for (x in 0 until w) {
                val i = y * w + x
                val zx = high[i + if (x + 1 < w) 1 else 0] - high[i - if (x > 0) 1 else 0]
                val zy = high[if (y + 1 < h) i + w else i] - high[if (y > 0) i - w else i]
                var sx = zx * 0.5f * relief
                var sy = zy * 0.5f * relief
                if (rollX != null && rollY != null) {
                    sx += rollX.at(x, y)
                    sy += rollY.at(x, y)
                }
                val inv = 1f / sqrt(sx * sx + sy * sy + 1f)
                val facing = (sx * LX + sy * LY + LZ) * inv
                // Whatever stands taller towards the lamp is in the way of it.
                var shadow = 0f
                val here = z[i]
                var k = 1
                while (k <= 7) {
                    val qx = (x - k * step * 0.70f).toInt()
                    val qy = (y - k * step * 0.72f).toInt()
                    if (qx < 0 || qy < 0) break
                    val rise = z[qy * w + qx] - here - k * step * 0.62f
                    if (rise > 0) shadow = max(shadow, min(1f, rise / (step * 1.6f)) * (1f - k * 0.075f))
                    k++
                }
                val light = (0.34f + 0.66f * (facing / LZ).coerceIn(0f, 1.9f)) * (1f - 0.46f * shadow)
                var gloss = 0f
                if (sheen[i] > 0f) {
                    val half = (sx * HX + sy * HY + HZ) * inv
                    val p = half * half
                    val q = p * p * p * p
                    gloss = q * q * sheen[i] * 0.30f * (1 - shadow)
                }
                val cover = a[i]
                val tone = light * if (weave != null) 1f + weave.tone(x, y) * bare[i] else 1f
                val ground = (1 - cover) * min(0.62f, shadow * 0.55f + (underneath?.invoke(x + 0.5f, y + 0.5f) ?: 0f))
                val alpha = cover + ground
                if (alpha <= 0.004f) continue
                val part = cover / alpha
                fun level(c: Float) = (((c * tone + gloss) * part).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                out[i] = ((alpha * 255f + 0.5f).toInt().coerceAtMost(255) shl 24) or (level(r[i]) shl 16) or (level(g[i]) shl 8) or level(b[i])
            }
        }
        return out
    }

    private fun crease(d: Float): Float {
        val t = d / (cell * 0.22f)
        return if (abs(t) > 3f) 0f else t * kotlin.math.exp(-t * t) * 0.16f
    }

    private companion object {
        // Towards the lamp, and halfway between it and the eye.
        const val LX = -0.50f * -1f
        const val LY = -0.56f * -1f
        const val LZ = 0.66f
        const val HX = 0.275f
        const val HY = 0.308f
        const val HZ = 0.911f
    }
}

/** Box-blur three times, which is as good as a proper one. */
internal fun blur(src: FloatArray, w: Int, h: Int, radius: Float): FloatArray {
    val n = max(1, (radius * 0.6f + 0.5f).toInt())
    var from = src
    repeat(3) {
        val mid = FloatArray(w * h)
        rows(0, h) { y ->
            var sum = 0f
            for (x in -n..n) sum += if (x in 0 until w) from[y * w + x] else 0f
            for (x in 0 until w) {
                mid[y * w + x] = sum / (2 * n + 1)
                sum += (if (x + n + 1 < w) from[y * w + x + n + 1] else 0f) - (if (x - n >= 0) from[y * w + x - n] else 0f)
            }
        }
        val out = FloatArray(w * h)
        rows(0, w) { x ->
            var sum = 0f
            for (y in -n..n) sum += if (y in 0 until h) mid[y * w + x] else 0f
            for (y in 0 until h) {
                out[y * w + x] = sum / (2 * n + 1)
                sum += (if (y + n + 1 < h) mid[(y + n + 1) * w + x] else 0f) - (if (y - n >= 0) mid[(y - n) * w + x] else 0f)
            }
        }
        from = out
    }
    return from
}

/**
 * The weave of handmade cotton: threads over and under each other, no two of
 * quite the same thickness, none perfectly straight. [across] and [down] are
 * the thread counts; when [tiles] the pattern meets itself at the edges.
 */
class Weave(w: Int, h: Int, pitch: Float, seed: Int, private val depth: Float, private val slub: Float, tiles: Boolean = false) {
    private val downCount = max(2, (w / pitch / 2).toInt() * 2)
    private val acrossCount = max(2, (h / pitch / 2).toInt() * 2)
    private val warp = Threads(w, downCount, seed, tiles)
    private val weft = Threads(h, acrossCount, seed + 50, tiles)
    private val sway = FloatArray(h) { if (tiles) 0f else drift(it / (pitch * 34), 0.5f, seed + 3) * pitch * 0.9f }
    private val dip = FloatArray(w) { if (tiles) 0f else drift(it / (pitch * 34), 0.5f, seed + 4) * pitch * 0.9f }
    private val w = w
    private val h = h

    // Threads swell and thin along their length.
    private val swell = FloatArray(4096) { drift(it * 0.31f, 0.5f, 11) }

    private class Threads(size: Int, count: Int, seed: Int, tiles: Boolean) {
        val index = IntArray(size)
        val across = FloatArray(size)
        val tone = FloatArray(count + 1)

        init {
            val chance = Chance(seed.toLong())
            for (i in tone.indices) tone[i] = chance.either().let { it * it * it }
            if (tiles) tone[count] = tone[0]
            val each = size.toFloat() / count
            for (p in 0 until size) {
                val t = (p + 0.5f) / each
                index[p] = min(count - 1, t.toInt())
                across[p] = (t - index[p]) * 2 - 1
            }
        }
    }

    fun height(x: Int, y: Int): Float {
        val i = (x + sway[y]).toInt().coerceIn(0, w - 1)
        val j = (y + dip[x]).toInt().coerceIn(0, h - 1)
        val fx = warp.across[i]
        val fy = weft.across[j]
        val over = (warp.index[i] + weft.index[j]) and 1 == 0
        val up = 1 - fx * fx
        val side = 1 - fy * fy
        return depth * if (over) up * (0.62f + 0.38f * side) else side * (0.62f + 0.38f * up)
    }

    fun tone(x: Int, y: Int): Float {
        val i = (x + sway[y]).toInt().coerceIn(0, w - 1)
        val j = (y + dip[x]).toInt().coerceIn(0, h - 1)
        val over = (warp.index[i] + weft.index[j]) and 1 == 0
        val t = if (over) warp.tone[warp.index[i]] else weft.tone[weft.index[j]]
        val along = if (over) (y shr 4) + warp.index[i] * 37 else (x shr 4) + weft.index[j] * 53
        return slub * (t + 0.35f * swell[along and 4095])
    }
}

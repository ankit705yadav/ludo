package app.ludo.p2p.look

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A playing piece: wood turned on a lathe and lacquered while it spins, seen
 * from straight above because people look from both sides of the phone. A dark
 * rim, a broad band of the player's dye, an ivory bead, and their mark inlaid
 * in the hollow at the top. The ivory is always set against the dark of the
 * dye, so all four marks read equally well.
 */
fun piece(seat: Int, size: Int): Picture {
    val dye = Tint(Dye.base[seat])
    val deep = Tint(Dye.deep[seat])
    val ivory = Tint(Dye.IVORY)
    val radius = size / 2f - 1
    // Height by distance from the middle, as the chisel left it.
    fun rise(q: Float): Float = when {
        q < 0.50f -> 0.30f - 0.10f * (1 - q / 0.50f)
        q < 0.60f -> 0.30f + 0.13f * bump((q - 0.50f) / 0.10f)
        q < 0.86f -> 0.33f + 0.10f * bump((q - 0.60f) / 0.52f)
        q < 0.89f -> 0.24f
        else -> 0.25f * sqrt(max(0f, 1 - ((q - 0.89f) / 0.11f).let { it * it })) + 0.03f
    }
    return shot(size, 3) { px, py ->
        val x = px - size / 2f
        val y = py - size / 2f
        val d = sqrt(x * x + y * y)
        val q = d / radius
        if (q > 1f) return@shot null
        val e = 0.012f
        val slope = -(rise(min(1f, q + e)) - rise(max(0f, q - e))) / (2 * e)
        val nx = if (d > 0.01f) x / d * slope else 0f
        val ny = if (d > 0.01f) y / d * slope else 0f
        val lathe = 0.025f * sin(q * 95f) + 0.02f * drift(q * 40f, 0f, seat)
        val inlay = (0.5f - mark(seat, x, y, radius * 0.40f) / 1.0f).coerceIn(0f, 1f)
        val ground = when {
            q < 0.50f -> deep.times(0.92f)
            q < 0.60f -> ivory.times(0.94f)
            q < 0.86f -> dye
            q < 0.89f -> deep.times(0.42f)
            else -> deep.times(0.78f)
        }
        val body = ground.mix(ivory, if (q < 0.50f) inlay else 0f)
        gloss(body, nx, ny, 1f + lathe, shine = if (q < 0.5f && inlay > 0.5f) 0.25f else 0.75f)
    }
}

private fun bump(t: Float): Float = if (t <= 0f || t >= 1f) 0f else sin(t * PI.toFloat())

/** The lamp on lacquer: soft over the whole of it, with one small bright window. */
private fun gloss(c: Tint, nx: Float, ny: Float, tone: Float, shine: Float): FloatArray {
    val inv = 1f / sqrt(nx * nx + ny * ny + 1f)
    val facing = (-nx * 0.50f - ny * 0.56f + 0.66f) * inv
    val light = (0.40f + 0.60f * (facing / 0.66f)).coerceIn(0.25f, 1.45f) * tone
    val half = max(0f, (-nx * 0.275f - ny * 0.308f + 0.911f) * inv)
    var s = half * half
    s *= s
    s *= s
    val soft = s
    s *= s
    s *= s
    val g = shine * (0.10f * soft * soft * soft + 0.62f * s * s * s)
    return floatArrayOf(c.r * light + g, c.g * light + g, c.b * light + g, 1f)
}

/** A soft round shadow, darkest in the middle. */
fun shadow(size: Int): Picture = Picture(size, size, IntArray(size * size) { i ->
    val x = i % size + 0.5f - size / 2f
    val y = i / size + 0.5f - size / 2f
    val d = sqrt(x * x + y * y) / (size / 2f)
    (((1 - ease((d - 0.55f) / 0.45f)) * 150).toInt() shl 24) or Dye.TABLE_DEEP
})

/**
 * Laid under a piece that stands on a safe square: a wreath of small petals, as
 * if the flower sewn there had opened round it. The rope round a piece that can
 * be moved is a plain ring, so the two are told apart by their outline.
 */
fun wreath(cell: Float): Picture {
    val size = (1.8f * cell).toInt()
    val f = Fabric(size, size, cell, 17)
    val n = Needle(f, size / 2f, size / 2f, cell, 0f, 1f, max(2f, cell * 0.085f), Chance(2))
    val dark = Tint(Dye.IRON)
    for (pass in 0..1) for (k in 0 until PETALS) {
        val a = ((k + 0.5f) * 2 * PI / PETALS).toFloat()
        val c = cos(a)
        val s = sin(a)
        if (pass == 0) n.leaf(c * 0.40f, s * 0.40f, c * 0.83f, s * 0.83f, 0.185f, dark, fat = 0.70f, slant = 0f)
        else n.leaf(c * 0.40f, s * 0.40f, c * 0.785f, s * 0.785f, 0.145f, Tint(Dye.SAFE), fat = 0.70f, slant = 0f)
    }
    return Picture(size, size, f.lit())
}

private const val PETALS = 12

/**
 * One face of the die: bone, a little yellow, with a fine grain, and pips
 * drilled and filled with dark lac. The corners are clear so that the body of
 * the die shows round them.
 */
fun face(n: Int, size: Int): Picture {
    val bone = Tint(Dye.BONE)
    val lac = Tint(Dye.PIP)
    val half = size / 2f
    val gap = size * 0.255f
    val pip = size * 0.098f
    val at = pips(n)
    return shot(size, 2) { px, py ->
        val x = px - half
        val y = py - half
        val d = box(x, y, half - 0.5f, half - 0.5f, size * 0.17f)
        val cover = (0.5f - d).coerceIn(0f, 1f)
        if (cover <= 0f) return@shot null
        val grain = 1f + 0.030f * drift(x / size * 5f + n * 9, y / size * 34f, 5) + 0.025f * drift(x / size * 3f, y / size * 3f, n)
        var r = bone.r * grain
        var g = bone.g * grain
        var b = bone.b * grain
        // Handled for years: darker towards the edges.
        val worn = 1f - 0.10f * exp(d / (size * 0.10f))
        r *= worn
        g *= worn * 0.995f
        b *= worn * 0.98f
        for ((cx, cy) in at) {
            val qx = x - cx * gap
            val qy = y - cy * gap
            val q = sqrt(qx * qx + qy * qy)
            val rim = exp(-((q - pip * 1.08f) / (pip * 0.16f)).let { it * it })
            val away = (qx + qy) / (q + 0.01f) * 0.7f
            val edge = 1f + rim * 0.16f * away
            r *= edge
            g *= edge
            b *= edge
            val fill = (pip - q + 0.5f).coerceIn(0f, 1f)
            val dish = 0.85f + 0.55f * (away * q / pip).coerceIn(-0.6f, 1f)
            r += (lac.r * dish - r) * fill
            g += (lac.g * dish - g) * fill
            b += (lac.b * dish - b) * fill
        }
        floatArrayOf(r, g, b, cover)
    }
}

/** Where the pips of a face are, in thirds from the middle. */
fun pips(n: Int): List<Pair<Int, Int>> = buildList {
    if (n % 2 == 1) add(0 to 0)
    if (n >= 2) { add(-1 to 1); add(1 to -1) }
    if (n >= 4) { add(-1 to -1); add(1 to 1) }
    if (n == 6) { add(-1 to 0); add(1 to 0) }
}

/** The cloth rolled up, lying across the table: [w] by [h] pixels, shadow included. The lamp makes it round. */
fun roll(w: Int, h: Int, cell: Float): Picture {
    val f = Fabric(w, h, cell, 17)
    val r = h * 0.40f
    val y0 = h * 0.44f
    f.lay(0f, y0 - r, w.toFloat(), y0 + r, Tint(Dye.KORA).times(0.96f), 0f, uneven = 0.05f) { x, y -> box(x - w / 2f, y - y0, w / 2f - cell * 0.6f, r, cell * 0.12f) }
    f.swell { _, y -> ((y - y0) / r).let { t -> if (t > -1 && t < 1) sqrt(1 - t * t) * r * 0.8f else 0f } }
    val n = Needle(f, 0f, y0, 1f, 0f, 1f, max(2.2f, cell * 0.1f), Chance(3))
    n.running(2, Tint(Dye.IVORY), curve = straight(cell, r * 0.34f, w - cell, r * 0.34f))
    return Picture(w, h, f.lit(weave = Weave(w, h, max(2.4f, cell * 0.056f), 5, cell * 0.0165f, 0.06f)))
}

/** The table: handloom dyed until it is nearly black. A tile that meets itself on every side. */
fun table(size: Int, pitch: Float): Picture = swatch(size, pitch, Dye.TABLE, 0.17f, 0.13f)

/** A plain woven tile in any colour. [depth] is how plainly the threads show, [slub] how uneven they are. */
fun swatch(size: Int, pitch: Float, colour: Int, depth: Float, slub: Float): Picture {
    val weave = Weave(size, size, pitch, 71, 1f, slub, tiles = true)
    val a = Tint(colour)
    val out = IntArray(size * size)
    rows(0, size) { y ->
        for (x in 0 until size) {
            fun z(px: Int, py: Int) = weave.height((px + size) % size, (py + size) % size)
            val sx = (z(x + 1, y) - z(x - 1, y)) * 0.5f
            val sy = (z(x, y + 1) - z(x, y - 1)) * 0.5f
            val light = (1f + depth * (sx + sy) + weave.tone(x, y)).coerceIn(0.6f, 1.6f)
            out[y * size + x] = pack(a.r * light, a.g * light, a.b * light, 1f)
        }
    }
    return Picture(size, size, out)
}

/**
 * Words in satin stitch. [mask] is the lettering as drawn by the phone, [w] by
 * [h]; what comes back is [pad] larger on every side, on nothing, with the
 * shadow it throws on the cloth.
 */
fun lettering(mask: FloatArray, w: Int, h: Int, pad: Int, colour: Int, thread: Float): Picture {
    val f = Fabric(w + 2 * pad, h + 2 * pad, thread * 9f, 29)
    f.satin(mask, w, h, pad, pad, Tint(colour), thread, -1.12f, thread * 0.75f)
    return Picture(f.w, f.h, f.lit())
}

internal fun pack(r: Float, g: Float, b: Float, a: Float): Int {
    fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    return (c(a) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
}

/** Photograph something pixel by pixel, looking [fine] x [fine] times at each. Null is nothing there. */
private fun shot(size: Int, fine: Int, look: (Float, Float) -> FloatArray?): Picture {
    val out = IntArray(size * size)
    rows(0, size) { y ->
        for (x in 0 until size) {
            var r = 0f
            var g = 0f
            var b = 0f
            var a = 0f
            for (j in 0 until fine) for (i in 0 until fine) {
                val c = look(x + (i + 0.5f) / fine, y + (j + 0.5f) / fine) ?: continue
                r += c[0].coerceIn(0f, 1f) * c[3]
                g += c[1].coerceIn(0f, 1f) * c[3]
                b += c[2].coerceIn(0f, 1f) * c[3]
                a += c[3]
            }
            if (a > 0f) out[y * size + x] = pack(r / a, g / a, b / a, a / (fine * fine))
        }
    }
    return Picture(size, size, out)
}

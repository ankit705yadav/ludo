package app.ludo.p2p.look

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The cloth folded and put away, with its maker's stamp showing: the first
 * thing anyone sees. [title] is the lettering as the phone draws it, [tw] by
 * [th], and it is inked onto the cloth and not laid over it.
 */
fun folded(w: Int, h: Int, cell: Float, title: FloatArray, tw: Int, th: Int): Picture {
    val f = Fabric(w, h, cell, 17)
    val thread = max(2.2f, cell * 0.115f)
    val pad = cell * 0.7f
    val step = cell * 0.34f
    f.sunk = cell * 0.75f
    val wide = w - 2 * pad
    val high = h - 2 * pad - 2 * step
    // Three plies, the lowest showing furthest down.
    for (k in 2 downTo 0) {
        val x0 = pad + k * cell * 0.10f
        val y0 = pad + k * step
        val ww = wide - k * cell * 0.20f
        f.lay(x0, y0, x0 + ww, y0 + high, Tint(Dye.KORA).times(1f - 0.05f * k), cell * 0.17f, uneven = 0.05f) { x, y ->
            box(x - x0 - ww / 2, y - y0 - high / 2, ww / 2, high / 2, cell * 0.30f) + 1.2f * drift(x / (cell * 2.1f), y / (cell * 2.1f), 41 + k) + 0.6f
        }
    }
    val ivory = Tint(Dye.IVORY)
    val n = Needle(f, pad, pad, 1f, 0f, 1f, thread * 0.85f, Chance(3))
    val m = cell * 0.32f
    for (line in listOf(straight(m, m, wide - m, m), straight(wide - m, m, wide - m, high - m), straight(m, high - m, m, m))) n.running(2, ivory, curve = line)
    val strip = min(cell * 1.7f, high * 0.2f)
    Border(7L).sew(f, w / 2f, pad + high - strip * 0.62f - m * 0.5f, wide - cell * 1.1f, strip, 0f, thread * 0.8f)

    // The stamp: the name in a double frame, and the four marks under it.
    val room = high - strip - cell * 0.9f
    val cx = w / 2f
    val cy = pad + cell * 0.35f + room / 2
    val ink = Tint(Dye.IRON).times(0.9f)
    f.ink(title, tw, th, (cx - tw / 2f).toInt(), (cy - room * 0.10f - th / 2f).toInt(), ink)
    val fw = min(wide / 2 - cell * 0.8f, tw / 2f + cell * 1.5f)
    val fh = room / 2 - cell * 0.12f
    val r = cell * 0.40f
    val size = (cell * 0.95f).toInt()
    stamp(f, (cx - fw).toInt() - 4, (cy - fh).toInt() - 4, (fw * 2).toInt() + 8, (fh * 2).toInt() + 8, ink) { x, y ->
        val d = box(x - cx, y - cy, fw, fh, r)
        min(abs(d + cell * 0.05f) - cell * 0.055f, abs(d + cell * 0.24f) - cell * 0.022f)
    }
    for (seat in 0 until 4) {
        val mx = cx + (seat - 1.5f) * cell * 1.35f
        val my = cy + room * 0.5f - cell * 0.92f
        stamp(f, (mx - size).toInt(), (my - size).toInt(), size * 2, size * 2, ink) { x, y -> mark(seat, x - mx, y - my, cell * 0.40f) }
    }
    return Picture(w, h, f.lit(folds = true, weave = Weave(w, h, max(2.4f, cell * 0.056f), 5, cell * 0.0165f, 0.06f)) { x, y ->
        val d = box(x - w / 2f - cell * 0.16f, y - h / 2f - cell * 0.22f, wide / 2, (high + 2 * step) / 2, cell * 0.4f)
        0.55f * (1 - ease((d + cell * 0.15f) / (cell * 0.55f)))
    })
}

private fun stamp(f: Fabric, left: Int, top: Int, w: Int, h: Int, ink: Tint, edge: (Float, Float) -> Float) =
    f.ink(FloatArray(w * h) { i -> (0.5f - edge(left + i % w + 0.5f, top + i / w + 0.5f)).coerceIn(0f, 1f) }, w, h, left, top, ink)

/**
 * The near end of a cloth still partly rolled up, for the lobby: plain, with
 * room for four names, its border, and its fringe hanging down. The top is cut
 * off square because the roll lies there.
 */
fun runner(w: Int, h: Int, cell: Float, seed: Long): Picture {
    val f = Fabric(w, h, cell, 17)
    val thread = max(2.2f, cell * 0.115f)
    val pad = cell * 0.5f
    val bottom = h - cell * 1.15f
    val chance = Chance(23)
    fringe(f, pad, w - pad, bottom - cell * 0.1f, 1f, chance)
    f.lay(pad, -9f, w - pad, bottom, Tint(Dye.KORA), cell * 0.09f, uneven = 0.045f) { x, y ->
        box(x - w / 2f, y - bottom / 2 + 60, w / 2f - pad, bottom / 2 + 60, cell * 0.16f) + 1.1f * drift(x / (cell * 2.3f), y / (cell * 2.3f), 41) + 0.6f
    }
    val m = pad + ClothPlan.HEM * 0.55f * cell
    val n = Needle(f, 0f, 0f, 1f, 0f, 1f, thread * 0.85f, Chance(3))
    for (line in listOf(straight(m, 0f, m, bottom - m + pad), straight(m, bottom - m + pad, w - m, bottom - m + pad), straight(w - m, 0f, w - m, bottom - m + pad))) n.running(2, Tint(Dye.IVORY), curve = line)
    Border(seed).sew(f, w / 2f, bottom - cell * 1.35f, w - 2 * pad - cell * 1.1f, cell * 1.45f, 0f, thread * 0.78f)
    return Picture(w, h, f.lit(folds = true, weave = Weave(w, h, max(2.4f, cell * 0.056f), 5, cell * 0.0165f, 0.06f)) { x, y ->
        val d = box(x - w / 2f - cell * 0.16f, y - bottom / 2 - cell * 0.2f, w / 2f - pad, bottom / 2, cell * 0.4f)
        0.5f * (1 - ease((d + cell * 0.12f) / (cell * 0.4f)))
    })
}

/** Bunches of warp thread from [x0] to [x1], hanging down when [dir] is 1 and up when it is -1. */
internal fun fringe(f: Fabric, x0: Float, x1: Float, y0: Float, dir: Float, chance: Chance) {
    val u = f.cell
    val bunches = ((x1 - x0) / (u * 0.36f)).toInt()
    val each = (x1 - x0) / bunches
    val pale = Tint(Dye.KORA).mix(Tint(Dye.IVORY), 0.25f)
    for (i in 0 until bunches) {
        val x = x0 + (i + 0.5f) * each + chance.either() * u * 0.03f
        val sway = chance.either() * u * 0.10f
        for (k in 0 until 6) {
            val spread = (k - 2.5f) / 2.5f
            val long = ClothPlan.FRINGE * u * (0.80f + 0.20f * chance.next())
            val tone = 0.86f + 0.14f * chance.next()
            var px = x + spread * u * 0.05f
            var py = y0
            for (s in 1..4) {
                val t = s / 4f
                val nx = x + spread * u * (0.05f + 0.07f * t * t) + sway * t * t
                val ny = y0 + dir * long * t
                f.stitch(px, py, nx, ny, max(1.6f, u * 0.045f), pale, shine = 0.05f, tone = tone)
                px = nx
                py = ny
            }
        }
        f.knot(x + sway * 0.05f, y0 + dir * u * 0.28f, u * 0.095f, Tint(Dye.KORA).mix(Tint(Dye.IVORY), 0.15f))
    }
}

package app.ludo.p2p.look

import ludo.core.rules.Board
import ludo.core.rules.Cell
import ludo.core.rules.HOME
import ludo.core.rules.LAST_LOOP
import ludo.core.rules.LOOP
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A finished picture: Android colours, not premultiplied, row by row. */
class Picture(val w: Int, val h: Int, val pixels: IntArray)

/**
 * Sews the cloth: everything on it that stays put for a whole game. [seats]
 * are the corners somebody plays from; the rest are left undyed. [seed] is the
 * match, and decides the border.
 */
class ClothPainter(private val plan: ClothPlan, private val seats: Set<Int>, private val seed: Long) {
    private val u = plan.cell
    private val pad = ClothPlan.PAD * u
    private val f = Fabric((plan.width + 2 * pad).toInt() + 1, (plan.height + 2 * pad).toInt() + 1, u, 17)

    /** Thread thickness. Never so thin that a phone cannot show it. */
    private val thread = max(2.2f, u * 0.115f)
    private val ivory = Tint(Dye.IVORY)
    private val iron = Tint(Dye.IRON)
    private val twine = Tint(Dye.TWINE)
    private val bleached = Tint(Dye.BLEACHED)

    fun paint(): Picture {
        fringe()
        ground()
        hem()
        cross()
        for (seat in 0 until SEATS) if (seat in seats) yard(seat) else unsewn(seat)
        middle()
        for (bottom in listOf(true, false)) end(bottom)
        val left = pad
        val top = pad
        val w = plan.width
        val h = plan.height
        val pixels = f.lit(folds = true, weave = Weave(f.w, f.h, max(2.4f, u * 0.056f), 5, u * 0.0165f, 0.060f)) { x, y ->
            // The soft shadow of the whole cloth on the table, falling away from the lamp.
            val d = box(x - left - w / 2 - u * 0.16f, y - top - h / 2 - u * 0.24f, w / 2, h / 2, u * 0.4f)
            0.55f * (1 - ease((d + u * 0.15f) / (u * 0.62f)))
        }
        return Picture(f.w, f.h, pixels)
    }

    private fun Place.sew(size: Float, turn: Float = 0f, w: Float = 1f, chance: Long = 1) = Needle(f, x + pad, y + pad, size, turn, 1f, thread * w, Chance(chance))

    /** The warp threads left over at each end, knotted in bunches. */
    private fun fringe() {
        val chance = Chance(23)
        val bunches = (plan.width / (u * 0.36f)).toInt()
        val each = plan.width / bunches
        for (end in 0..1) {
            val y0 = if (end == 0) pad + u * 0.1f else pad + plan.height - u * 0.1f
            val dir = if (end == 0) -1f else 1f
            for (i in 0 until bunches) {
                val x = pad + (i + 0.5f) * each + chance.either() * u * 0.03f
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
                        f.stitch(px, py, nx, ny, max(1.6f, u * 0.045f), Tint(Dye.KORA).mix(ivory, 0.25f), shine = 0.05f, tone = tone)
                        px = nx
                        py = ny
                    }
                }
                f.knot(x + sway * 0.05f, y0 + dir * u * 0.28f, u * 0.095f, Tint(Dye.KORA).mix(ivory, 0.15f))
            }
        }
    }

    private fun ground() {
        val w = plan.width
        val h = plan.height
        // Cut by hand and washed many times: the edge is only nearly straight.
        f.lay(pad - 3, pad - 3, pad + w + 3, pad + h + 3, Tint(Dye.KORA), u * 0.09f, uneven = 0.045f) { x, y ->
            val px = x - pad
            val py = y - pad
            box(px - w / 2, py - h / 2, w / 2, h / 2, u * 0.16f) + 1.1f * drift(px / (u * 2.3f), py / (u * 2.3f), 41) + 0.6f
        }
    }

    private fun hem() {
        val m = ClothPlan.HEM * 0.55f * u
        val n = Needle(f, pad, pad, 1f, 0f, 1f, thread * 0.85f, Chance(3))
        val w = plan.width
        val h = plan.height
        for (line in listOf(straight(m, m, w - m, m), straight(w - m, m, w - m, h - m), straight(w - m, h - m, m, h - m), straight(m, h - m, m, m))) {
            n.running(2, ivory, curve = line)
        }
    }

    // ------------------------------------------------------------- the board

    private fun cross() {
        val a = plan.at(0f, 0f)
        val b = plan.at(Board.GRID.toFloat(), Board.GRID.toFloat())
        val cx = pad + (a.x + b.x) / 2
        val cy = pad + (a.y + b.y) / 2
        val long = Board.GRID * u / 2 + u * 0.03f
        val wide = u * 1.5f + u * 0.09f
        f.lay(cx - long, cy - long, cx + long, cy + long, bleached, u * 0.055f, uneven = 0.02f) { x, y ->
            min(box(x - cx, y - cy, wide, long, u * 0.1f), box(x - cx, y - cy, long, wide, u * 0.1f))
        }
        for (seat in 0 until SEATS) {
            for (p in LAST_LOOP + 1 until HOME) dyed(Board.cell(seat, p), seat)
            dyed(Board.cell(seat, 0), seat)
        }
        lattice()
        for (i in 0 until LOOP) if (Board.isSafe(i)) rosette(Board.loopCell(i), Board.isStart(i))
    }

    private fun dyed(cell: Cell, seat: Int) {
        val c = plan.centre(cell)
        val half = u * 0.455f
        val colour = Tint(Dye.base[seat]).let { if (seat in seats) it else Tint(Dye.KORA).mix(it, 0.07f) }
        f.lay(c.x + pad - half, c.y + pad - half, c.x + pad + half, c.y + pad + half, colour, u * 0.04f, uneven = 0.06f) { x, y ->
            box(x - c.x - pad, y - c.y - pad, half, half, u * 0.09f)
        }
    }

    /** The lines between squares, in a thread dark enough to count by. */
    private fun lattice() {
        val o = plan.at(0f, 0f).let { a -> plan.at(15f, 15f).let { b -> Place(min(a.x, b.x), min(a.y, b.y)) } }
        val n = Needle(f, o.x + pad, o.y + pad, u, 0f, 1f, thread * 0.62f, Chance(8))
        val colour = twine.mix(iron, 0.42f)
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) = n.running(2, colour, stitch = 3.6f, gap = 1.25f, curve = straight(x0, y0, x1, y1))
        for (k in 0..3) for ((from, to) in listOf(0f to 6f, 9f to 15f)) {
            line(6f + k, from, 6f + k, to)
            line(from, 6f + k, to, 6f + k)
        }
        for (k in (0..6) + (9..15)) {
            line(6f, k.toFloat(), 9f, k.toFloat())
            line(k.toFloat(), 6f, k.toFloat(), 9f)
        }
    }

    /** Nobody can be captured here: a raised, close-woven flower, lashed down all round. */
    private fun rosette(cell: Cell, start: Boolean) {
        val n = plan.centre(cell).sew(u, w = 0.72f)
        val petal = if (start) ivory else iron.mix(twine, 0.35f)
        val eye = if (start) ivory else iron
        for (k in 0 until 8) {
            val a = (k * PI / 4).toFloat()
            n.leaf(cos(a) * 0.09f, sin(a) * 0.09f, cos(a) * 0.35f, sin(a) * 0.35f, 0.082f, petal, fat = 0.62f, slant = 0f)
        }
        n.knot(0f, 0f, eye, 1.25f)
    }

    /** A dyed corner with four places to wait, quilted down. */
    private fun yard(seat: Int) {
        val c = plan.yard(seat)
        val half = ClothPlan.YARD_HALF * u
        val dye = Tint(Dye.base[seat])
        f.lay(c.x + pad - half, c.y + pad - half, c.x + pad + half, c.y + pad + half, dye, u * 0.10f, uneven = 0.12f) { x, y ->
            box(x - c.x - pad, y - c.y - pad, half, half, u * 0.34f)
        }
        val n = c.sew(u, chance = seat + 3L)
        n.running(120, ivory, 0.95f, curve = rounded(ClothPlan.YARD_HALF - 0.26f, 0.22f))
        for (t in 0 until TOKENS) nest(plan.nest(seat, t), seat)
        // The mark, large, with a bud on each side of it.
        shape(c, u * 1.18f, ivory, 0.5f) { x, y -> mark(seat, x, y, u * 0.60f) }
        // Four buds between the nests, stout enough to be seen on a phone.
        val pale = dye.mix(ivory, 0.70f)
        for (k in 0 until 4) {
            val s = c.sew(u, (k * PI / 2).toFloat(), 0.95f)
            s.leaf(0f, -1.10f, 0f, -1.86f, 0.15f, pale, fat = 0.42f, slant = 0.25f)
            s.leaf(-0.10f, -1.08f, -0.42f, -1.42f, 0.095f, pale, fat = 0.55f)
            s.leaf(0.10f, -1.08f, 0.42f, -1.42f, 0.095f, pale, fat = 0.55f)
        }
    }

    private fun nest(p: Place, seat: Int) {
        val r = ClothPlan.NEST_RADIUS * u
        f.lay(p.x + pad - r, p.y + pad - r, p.x + pad + r, p.y + pad + r, Tint(Dye.deep[seat]).mix(Tint(Dye.base[seat]), 0.18f), -u * 0.05f, uneven = 0.05f) { x, y ->
            val dx = x - p.x - pad
            val dy = y - p.y - pad
            sqrt(dx * dx + dy * dy) - r
        }
        p.sew(u, w = 0.9f).stem(48, ivory, 1f, circle(ClothPlan.NEST_RADIUS))
    }

    /** An empty seat: the pattern drawn on in pencil, and nobody has got round to sewing it. */
    private fun unsewn(seat: Int) {
        val c = plan.yard(seat)
        val outline = rounded(ClothPlan.YARD_HALF, 0.34f)
        pencil(c, 260, outline)
        for (t in 0 until TOKENS) pencil(plan.nest(seat, t), 60, circle(ClothPlan.NEST_RADIUS))
        val cx = c.x + pad
        val cy = c.y + pad
        val r = u * 0.7f
        for (y in (cy - r).toInt()..(cy + r).toInt()) for (x in (cx - r).toInt()..(cx + r).toInt()) {
            val d = kotlin.math.abs(mark(seat, x + 0.5f - cx, y + 0.5f - cy, u * 0.56f))
            f.shade(x, y, 0.42f * (1.5f - d).coerceIn(0f, 1f))
        }
    }

    private fun pencil(at: Place, points: Int, curve: (Float) -> Pair<Float, Float>) {
        for (i in 0 until points * 12) {
            val (a, b) = curve(i / (points * 12f))
            val x = at.x + pad + a * u
            val y = at.y + pad + b * u
            if (drift(x * 0.09f, y * 0.09f, 61) < -0.55f) continue
            f.shade(x.toInt(), y.toInt(), 0.10f)
            f.shade(x.toInt() + 1, y.toInt(), 0.07f)
        }
    }

    private fun rounded(half: Float, corner: Float): (Float) -> Pair<Float, Float> {
        val flat = half - corner
        val arc = (PI / 2).toFloat() * corner
        val whole = 4 * (2 * flat + arc)
        return { t ->
            var d = t * whole
            val side = min(3, (d / (2 * flat + arc)).toInt())
            d -= side * (2 * flat + arc)
            var x: Float
            var y: Float
            if (d < 2 * flat) {
                x = -flat + d
                y = -half
            } else {
                val a = (d - 2 * flat) / corner
                x = flat + sin(a) * corner
                y = -flat - cos(a) * corner
            }
            repeat(side) {
                val o = x
                x = -y
                y = o
            }
            x to y
        }
    }

    private fun shape(at: Place, half: Float, colour: Tint, angle: Float, edge: (Float, Float) -> Float) {
        val size = (half * 2).toInt() + 2
        val left = (at.x + pad - size / 2f).toInt()
        val top = (at.y + pad - size / 2f).toInt()
        val mask = FloatArray(size * size) { i ->
            (0.5f - edge(left + i % size + 0.5f - at.x - pad, top + i / size + 0.5f - at.y - pad)).coerceIn(0f, 1f)
        }
        f.satin(mask, size, size, left, top, colour, thread * 0.55f, angle, u * 0.070f)
    }

    // ------------------------------------------------------------ the middle

    /** Sixteen petals wait to be sewn, four for each player: one for every token that gets home. */
    private fun middle() {
        val c = plan.middle
        val pencilled = iron.mix(twine, 0.5f)
        for (seat in 0 until SEATS) {
            val wedge = plan.quarter(seat)
            val turn = (wedge * PI / 2).toFloat()
            val dye = Tint(Dye.base[seat])
            if (seat in seats) {
                // A thin wash of their dye says whose quarter it is before anything is sewn.
                val x0 = c.x + pad
                val y0 = c.y + pad
                f.lay(x0 - 1.5f * u, y0 - 1.5f * u, x0 + 1.5f * u, y0 + 1.5f * u, bleached.mix(dye, 0.34f), 0f, uneven = 0.05f) { x, y ->
                    val dx = x - x0
                    val dy = y - y0
                    val a = dx * cos(turn) + dy * sin(turn)
                    val b = -dx * sin(turn) + dy * cos(turn)
                    max(b + kotlin.math.abs(a), -b - 1.44f * u) * 0.8f
                }
            }
            for (k in 0 until TOKENS) {
                val n = c.sew(u, petalTurn(wedge, k), 0.5f)
                for (side in listOf(-1f, 1f)) {
                    n.running(20, pencilled, stitch = 2.6f, gap = 1.7f) { t -> (side * petalHalf(t)) to -(PETAL_FROM + (ClothPlan.PETAL - PETAL_FROM) * t) }
                }
            }
        }
        val seam = c.sew(u, w = 0.7f)
        for (k in 0 until 4) {
            val a = (k * PI / 2 + PI / 4).toFloat()
            seam.stem(12, iron.mix(twine, 0.3f), 1f, straight(cos(a) * 0.2f, sin(a) * 0.2f, cos(a) * 2.08f, sin(a) * 2.08f))
        }
        for (k in 0 until 4) seam.stem(16, iron.mix(twine, 0.3f), 1f, listOf(straight(-1.5f, -1.5f, 1.5f, -1.5f), straight(1.5f, -1.5f, 1.5f, 1.5f), straight(1.5f, 1.5f, -1.5f, 1.5f), straight(-1.5f, 1.5f, -1.5f, -1.5f))[k])
        c.sew(u, w = 1f).knot(0f, 0f, iron, 1.5f)
    }

    /** A petal cut out on its own, and how far its corner is from the middle of the cloth in pixels. */
    class Petal(val picture: Picture, val dx: Int, val dy: Int)

    /** Every petal as it will look once sewn, by seat and then by order. An empty seat has none. */
    fun petals(): List<List<Petal>> {
        val all = flower()
        val mid = all.w / 2
        return List(SEATS) { seat ->
            if (seat !in seats) return@List emptyList()
            List(TOKENS) { k ->
                val a = petalTurn(plan.quarter(seat), k)
                // The slice of the flower that is nearer this petal than any other.
                fun mine(x: Int, y: Int): Boolean {
                    val dx = x + 0.5f - mid
                    val dy = y + 0.5f - mid
                    val along = dx * sin(a) - dy * cos(a)
                    return along > 0 && kotlin.math.abs(dx * cos(a) + dy * sin(a)) < along * 0.192f
                }
                var x0 = all.w
                var y0 = all.h
                var x1 = 0
                var y1 = 0
                for (y in 0 until all.h) for (x in 0 until all.w) if (mine(x, y) && all.pixels[y * all.w + x] != 0) {
                    x0 = min(x0, x)
                    y0 = min(y0, y)
                    x1 = max(x1, x)
                    y1 = max(y1, y)
                }
                val w = x1 - x0 + 1
                val h = y1 - y0 + 1
                Petal(Picture(w, h, IntArray(w * h) { i -> (x0 + i % w).let { x -> (y0 + i / w).let { y -> if (mine(x, y)) all.pixels[y * all.w + x] else 0 } } }), x0 - mid, y0 - mid)
            }
        }
    }

    private fun flower(): Picture {
        val size = (3f * u).toInt() + 2
        val over = Fabric(size, size, u, 17)
        for (seat in seats) for (k in 0 until TOKENS) {
            val n = Needle(over, size / 2f, size / 2f, u, petalTurn(plan.quarter(seat), k), 1f, thread * 0.8f, Chance(k + 1L))
            val dye = Tint(Dye.base[seat])
            n.leaf(0f, -PETAL_FROM, 0f, -ClothPlan.PETAL, 0.155f, dye, fat = 0.6f, slant = 0.25f)
            for (side in listOf(-1f, 1f)) n.stem(14, Tint(Dye.deep[seat]), 0.62f) { t -> (side * petalHalf(t)) to -(PETAL_FROM + (ClothPlan.PETAL - PETAL_FROM) * t) }
        }
        return Picture(size, size, over.lit())
    }

    private fun petalHalf(t: Float): Float {
        val k = if (t < 0.6f) t / 0.6f else (1 - t) / 0.4f
        return 0.165f * sqrt(max(0f, k * (2 - k)))
    }

    // --------------------------------------------------------------- the ends

    /** One end of the cloth: the border, and a stitched ring for the die to land in. */
    private fun end(bottom: Boolean) {
        val y = if (bottom) plan.boardBottom + (ClothPlan.ROW + plan.strip / 2) * u else plan.boardTop - (ClothPlan.ROW + plan.strip / 2) * u
        val turn = if (bottom) 0f else PI.toFloat()
        Border(seed).sew(f, pad + plan.width / 2, pad + y, plan.width - 1.1f * u, plan.strip * u * 0.94f, turn, thread * 0.78f)
        val n = plan.dieSpot(bottom).sew(u, w = 0.8f)
        n.running(60, iron.mix(twine, 0.4f), stitch = 3.2f, gap = 1.8f, curve = circle(RING))
    }

    companion object {
        /** The ring the die lands in. */
        const val RING = 1.24f
        const val PETAL_FROM = 0.30f

        /** Which way petal [k] of a quarter points, clockwise from up. */
        fun petalTurn(quarter: Int, k: Int): Float = ((quarter * 90 + (k - 1.5f) * 21.5f) * PI / 180).toFloat()
    }
}

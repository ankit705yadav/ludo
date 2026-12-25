package app.ludo.p2p.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.ludo.p2p.ui.Dye
import app.ludo.p2p.ui.Dyes
import app.ludo.p2p.ui.Ink
import ludo.core.rules.Board
import ludo.core.rules.Cell
import ludo.core.rules.HOME
import ludo.core.rules.LAST_LOOP
import ludo.core.rules.LOOP
import ludo.core.rules.OFF
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where things are on screen: the grid of [Board], turned so that [view]'s
 * yard is at the bottom left.
 */
class BoardLayout(size: Float, private val view: Int) {
    private val margin = size * 0.022f
    val cell = (size - 2 * margin) / Board.GRID

    /** A point in grid units, before turning, to pixels. */
    fun at(x: Float, y: Float): Offset {
        var px = x
        var py = y
        repeat(view) {
            val t = px
            px = py
            py = Board.GRID - t
        }
        return Offset(margin + px * cell, margin + py * cell)
    }

    fun centre(c: Cell): Offset = at(c.col + 0.5f, c.row + 0.5f)

    /** The middle of a seat's yard. */
    fun yard(seat: Int): Offset {
        val (x, y) = YARDS[seat]
        return at(x, y)
    }

    fun nest(seat: Int, token: Int): Offset {
        // One in each corner, clockwise from the top left.
        val d = 1.36f * cell
        return yard(seat) + when (token) {
            0 -> Offset(-d, -d)
            1 -> Offset(d, -d)
            2 -> Offset(d, d)
            else -> Offset(-d, d)
        }
    }

    /** From the centre of the board towards the column a seat comes home by. */
    private fun inward(seat: Int): Offset {
        val last = centre(Board.cell(seat, HOME - 1)) - centre(Board.cell(seat, HOME))
        return last / last.getDistance()
    }

    fun homeSpot(seat: Int, token: Int): Offset {
        val along = inward(seat)
        val across = Offset(-along.y, along.x)
        return at(7.5f, 7.5f) + along * (1.12f * cell) + across * ((token - 1.5f) * 0.5f * cell)
    }

    fun homeTriangle(seat: Int): Path {
        val c = at(7.5f, 7.5f)
        val along = inward(seat) * (1.5f * cell)
        val across = Offset(-along.y, along.x)
        return Path().apply {
            moveTo(c.x, c.y)
            (c + along + across).let { lineTo(it.x, it.y) }
            (c + along - across).let { lineTo(it.x, it.y) }
            close()
        }
    }

    private companion object {
        val YARDS = listOf(3f to 12f, 3f to 3f, 12f to 3f, 12f to 12f)
    }
}

/** Four have to fit side by side in a quarter of the centre. */
private const val HOME_SCALE = 0.56f

/** A token as it should be drawn now. */
private class Spot(val seat: Int, val token: Int, val centre: Offset, val scale: Float, val lift: Float = 0f)

/** Where every token is right now, with those that share a square spread out so each can be seen. */
private fun spots(l: BoardLayout, stage: Stage): List<Spot> {
    val flight = stage.flight
    val out = ArrayList<Spot>()
    val sharing = LinkedHashMap<Cell, ArrayList<Int>>()
    for (piece in 0 until SEATS * TOKENS) {
        if (piece == flight?.piece) continue
        val seat = piece / TOKENS
        val token = piece % TOKENS
        when (val p = stage.shown[piece]) {
            OFF -> {}
            YARD -> out += Spot(seat, token, l.nest(seat, token), 1f)
            HOME -> out += Spot(seat, token, l.homeSpot(seat, token), HOME_SCALE)
            else -> sharing.getOrPut(Board.cell(seat, p)) { ArrayList() } += piece
        }
    }
    for ((cell, pieces) in sharing) {
        val c = l.centre(cell)
        val n = pieces.size
        val columns = ceil(sqrt(n.toDouble())).toInt()
        val rows = (n + columns - 1) / columns
        val step = l.cell * 0.94f / columns
        val scale = if (n == 1) 1f else 1.12f / columns
        pieces.forEachIndexed { i, piece ->
            val dx = (i % columns - (columns - 1) / 2f) * step
            val dy = (i / columns - (rows - 1) / 2f) * step
            out += Spot(piece / TOKENS, piece % TOKENS, c + Offset(dx, dy), scale)
        }
    }
    if (flight != null) {
        val seat = flight.piece / TOKENS
        val token = flight.piece % TOKENS
        fun place(p: Int): Offset = when (p) {
            YARD -> l.nest(seat, token)
            HOME -> l.homeSpot(seat, token)
            else -> l.centre(Board.cell(seat, p))
        }
        val a = place(flight.from)
        val b = place(flight.to)
        val hop = sin(flight.t * PI).toFloat()
        // Swept back low and even; a hop leaves the board.
        val swept = flight.to == YARD
        val t = if (swept) flight.t * flight.t * (3 - 2 * flight.t) else flight.t
        out += Spot(seat, token, a + (b - a) * t, if (flight.to == HOME) 1f - (1f - HOME_SCALE) * t else 1f, if (swept) 0f else hop)
    }
    return out
}

@Composable
fun BoardView(controller: GameController, modifier: Modifier = Modifier) {
    controller.revision
    val view = controller.viewSeat
    val seats = controller.session.players.map { it.seat }.toSet()
    val movable = controller.movable()
    Box(
        modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = describe(controller)
                customActions = movable.map { t ->
                    val at = controller.session.state!!.let { it.token(it.toMove, t) }
                    val from = if (at == YARD) "in the yard" else "on step ${at + 1} of ${HOME + 1}"
                    CustomAccessibilityAction("Move token ${t + 1}, $from") {
                        controller.move(t)
                        true
                    }
                }
            }
            .pointerInput(controller) {
                detectTapGestures { tap ->
                    val l = BoardLayout(size.width.toFloat(), controller.viewSeat)
                    val state = controller.session.state ?: return@detectTapGestures
                    val can = controller.movable()
                    // Only tokens that can move are worth hitting, so a tap
                    // anywhere on or beside a stack finds the right one.
                    spots(l, controller.stage)
                        .filter { it.seat == state.toMove && it.token in can }
                        .minByOrNull { (it.centre - tap).getDistanceSquared() }
                        ?.takeIf { (it.centre - tap).getDistance() < l.cell * 1.3f }
                        ?.let { controller.move(it.token) }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawBoard(BoardLayout(size.width, view), seats) }
        Canvas(Modifier.fillMaxSize()) {
            controller.tick
            val l = BoardLayout(size.width, view)
            val can = controller.movable()
            val mover = controller.session.state?.toMove
            val pulse = 0.5f + 0.5f * sin(controller.stage.clock * 5.5f)
            for (s in spots(l, controller.stage)) {
                drawToken(l, s, if (s.seat == mover && s.token in can) pulse else null)
            }
        }
    }
}

/** The bare board with tokens in their yards, for the home screen. */
@Composable
fun StillBoard(modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val l = BoardLayout(size.width, 0)
        drawBoard(l, (0 until SEATS).toSet())
        val out = mapOf(0 to 17, 1 to 30, 2 to 4, 3 to 53)
        for (seat in 0 until SEATS) {
            for (t in 0 until TOKENS) {
                val c = if (t == 0) l.centre(Board.cell(seat, out.getValue(seat))) else l.nest(seat, t)
                drawToken(l, Spot(seat, t, c, 1f), null)
            }
        }
    }
}

private fun describe(controller: GameController): String {
    val s = controller.session.state ?: return "Ludo board"
    return "Ludo board. " + controller.session.players.filter { it.seat >= 0 && s.isPlaying(it.seat) }.joinToString(" ") { p ->
        val at = (0 until TOKENS).map { s.token(p.seat, it) }
        "${p.name}, ${COLOUR_NAMES[p.seat]}: ${at.count { it == HOME }} home, ${at.count { it == YARD }} in the yard."
    }
}

// ------------------------------------------------------------------ the cloth

private fun DrawScope.drawBoard(l: BoardLayout, seats: Set<Int>) {
    val u = l.cell
    val corner = CornerRadius(u * 0.7f)
    drawRoundRect(Ink.TableDeep, Offset(0f, u * 0.14f), size, corner)
    drawRoundRect(Ink.Cotton, Offset.Zero, size, corner)

    for (seat in 0 until SEATS) drawYard(l, seat, seat in seats)

    for (i in 0 until LOOP) {
        val c = l.centre(Board.loopCell(i))
        if (Board.isStart(i)) {
            val seat = i * SEATS / LOOP
            patch(c, u, Dyes[seat].base)
            drawMark(seat, c, u * 0.26f, Ink.Cotton)
        } else {
            patch(c, u, Ink.CottonShade)
            if (Board.isStar(i)) drawFlower(c, u * 0.36f)
        }
    }
    for (seat in 0 until SEATS) {
        for (p in LAST_LOOP + 1 until HOME) patch(l.centre(Board.cell(seat, p)), u, Dyes[seat].base)
        val home = l.homeTriangle(seat)
        drawPath(home, Dyes[seat].base)
        drawPath(home, Ink.Cotton, style = Stroke(u * 0.09f))
    }
}

/** One square of the path, a scrap of cloth with a little of the backing showing round it. */
private fun DrawScope.patch(c: Offset, u: Float, colour: Color) {
    val s = u * 0.91f
    drawRoundRect(colour, c - Offset(s / 2, s / 2), Size(s, s), CornerRadius(u * 0.16f))
}

/** A quilted corner with four nests. Faded when nobody sits there. */
private fun DrawScope.drawYard(l: BoardLayout, seat: Int, taken: Boolean) {
    val u = l.cell
    val dye = Dyes[seat]
    val fill = if (taken) dye.base else lerp(dye.base, Ink.Cotton, 0.62f)
    val c = l.yard(seat)
    val half = u * 2.78f
    drawRoundRect(fill, c - Offset(half, half), Size(half * 2, half * 2), CornerRadius(u * 0.6f))
    val stitched = half - u * 0.24f
    val thread = Stroke(u * 0.07f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(u * 0.24f, u * 0.2f)))
    drawRoundRect(
        Ink.Cotton.copy(alpha = 0.75f), c - Offset(stitched, stitched), Size(stitched * 2, stitched * 2), CornerRadius(u * 0.42f), style = thread,
    )
    drawMark(seat, c, u * 0.4f, Ink.Cotton.copy(alpha = if (taken) 0.95f else 0.6f))
    if (!taken) return
    for (t in 0 until TOKENS) {
        val n = l.nest(seat, t)
        drawCircle(dye.deep, u * 0.62f, n)
        drawCircle(Ink.Cotton.copy(alpha = 0.55f), u * 0.62f, n, style = Stroke(u * 0.05f))
    }
}

/** An eight-petalled flower in brown thread: nobody can be captured here. */
private fun DrawScope.drawFlower(c: Offset, r: Float) {
    for (k in 0 until 8) {
        val a = k * PI / 4
        val tip = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(Ink.Thread, c + tip * (r * 0.34f), c + tip * r, r * 0.3f, StrokeCap.Round)
    }
    drawCircle(Ink.Thread, r * 0.2f, c)
}

/** Each player's own mark, so that colour is never the only way to tell them apart. */
fun DrawScope.drawMark(seat: Int, c: Offset, r: Float, colour: Color) {
    when (seat) {
        // A diamond.
        0 -> drawPath(Path().apply {
            moveTo(c.x, c.y - r)
            lineTo(c.x + r * 0.8f, c.y)
            lineTo(c.x, c.y + r)
            lineTo(c.x - r * 0.8f, c.y)
            close()
        }, colour)
        // A peak.
        1 -> drawPath(Path().apply {
            moveTo(c.x, c.y - r * 0.9f)
            lineTo(c.x + r * 0.98f, c.y + r * 0.72f)
            lineTo(c.x - r * 0.98f, c.y + r * 0.72f)
            close()
        }, colour)
        // A ring.
        2 -> drawCircle(colour, r * 0.66f, c, style = Stroke(r * 0.42f))
        // A cross.
        else -> {
            val w = r * 0.5f
            drawLine(colour, c - Offset(r * 0.68f, r * 0.68f), c + Offset(r * 0.68f, r * 0.68f), w)
            drawLine(colour, c + Offset(-r * 0.68f, r * 0.68f), c + Offset(r * 0.68f, -r * 0.68f), w)
        }
    }
}

/** A turned wooden piece from above. [pulse] runs 0 to 1 while it can be moved. */
private fun DrawScope.drawToken(l: BoardLayout, s: Spot, pulse: Float?) {
    val dye: Dye = Dyes[s.seat]
    val r = l.cell * 0.44f * s.scale * (1f + 0.22f * s.lift)
    val c = s.centre - Offset(0f, l.cell * 0.34f * s.lift)
    drawCircle(Color.Black.copy(alpha = 0.28f), r, s.centre + Offset(0f, r * 0.16f + l.cell * 0.12f * s.lift))
    if (pulse != null) {
        drawCircle(Ink.TableDeep, r * (1.22f + 0.2f * pulse), c)
        drawCircle(Ink.Ivory, r * (1.14f + 0.2f * pulse), c)
    }
    drawCircle(dye.deep, r, c)
    drawCircle(Ink.Cotton, r * 0.9f, c)
    drawCircle(dye.base, r * 0.74f, c)
    drawMark(s.seat, c, r * 0.42f, Ink.Cotton)
}


package app.ludo.p2p.look

import ludo.core.rules.Board
import ludo.core.rules.Cell

/** A place on the cloth, in pixels. */
class Place(val x: Float, val y: Float)

/**
 * Where everything is on the cloth. From the outside in, at each end: a
 * fringe, the hem, a strip of embroidery, a row for two names with their dice
 * between them, and then the board. The painter and the screen both work from
 * this, so what is sewn and what is laid on top always meet.
 *
 * [cell] is one board square in pixels. [strip] is the height of the
 * embroidery in squares, which is what gives way on a short screen. [view] is
 * the seat at the bottom left. In play the cloth is [endless]: it covers the
 * whole screen and has no edge to be seen.
 */
data class ClothPlan(val cell: Float, val strip: Float, val view: Int, val endless: Boolean = false) {
    /** From the edge of the plan to the board, at the sides, in squares. */
    private val side = if (endless) 0.28f else 0.55f

    /** Squares from one side to the other. */
    val across = Board.GRID + 2 * side

    /** How far the picture of the cloth goes on past the plan: for its fringe and shadow, or, when it is [endless], to fade into plain cloth. */
    val pad = (if (endless) 2.4f else 0.95f) * cell
    val width = across * cell
    val height = (Board.GRID + 2 * (END + strip)) * cell

    private val boardLeft = side * cell
    val boardTop = (END + strip) * cell
    val boardBottom = boardTop + Board.GRID * cell

    /** The middle of the name row nearer the bottom, or the top. */
    fun rowCentre(bottom: Boolean): Float = if (bottom) boardBottom + ROW / 2 * cell else boardTop - ROW / 2 * cell

    /** Whether [seat] sits at the near edge of the cloth. */
    fun isNear(seat: Int): Boolean = (seat - view + 4) % 4 in listOf(0, 3)

    /** Whether somebody else among [seats] sits at the same edge as [seat]. */
    fun sharesEdge(seat: Int, seats: Set<Int>): Boolean = seats.any { it != seat && isNear(it) == isNear(seat) }

    /**
     * Where a player's own die lies. With an edge to themselves it is in the
     * middle of it. Two at an edge have theirs side by side, each on their own
     * side; where there are no names to make room for ([wide]), each lies by
     * its owner's corner.
     */
    fun dieSpot(seat: Int, seats: Set<Int>, wide: Boolean): Place {
        val left = (seat - view + 4) % 4 < 2
        val x = when {
            !sharesEdge(seat, seats) -> width / 2
            wide -> yard(seat).x
            else -> width / 2 + (if (left) -1 else 1) * BESIDE * cell
        }
        return Place(x, rowCentre(isNear(seat)))
    }

    /** A point of the board in squares, before turning, to pixels. */
    fun at(x: Float, y: Float): Place {
        var px = x
        var py = y
        repeat(view) {
            val t = px
            px = py
            py = Board.GRID - t
        }
        return Place(boardLeft + px * cell, boardTop + py * cell)
    }

    fun centre(c: Cell): Place = at(c.col + 0.5f, c.row + 0.5f)

    /** The middle of a seat's yard. */
    fun yard(seat: Int): Place = YARDS[seat].let { (x, y) -> at(x, y) }

    /** Where a token waits: one in each corner, clockwise from the top left as seen. */
    fun nest(seat: Int, token: Int): Place {
        val c = yard(seat)
        val d = NEST * cell
        return when (token) {
            0 -> Place(c.x - d, c.y - d)
            1 -> Place(c.x + d, c.y - d)
            2 -> Place(c.x + d, c.y + d)
            else -> Place(c.x - d, c.y + d)
        }
    }

    val middle: Place get() = at(7.5f, 7.5f)

    /** Which way a seat's quarter of the middle opens, in quarter turns clockwise from up. */
    fun quarter(seat: Int): Int = (seat - view + 6) % 4

    companion object {
        const val HEM = 0.45f

        /** Names and the die. */
        const val ROW = 2.75f
        const val END = HEM + ROW

        /** How far the fringe hangs over each end. */
        const val FRINGE = 0.70f

        /** From the middle to a die that shares its edge. */
        const val BESIDE = 1.44f

        const val NEST = 1.38f
        const val YARD_HALF = 2.74f
        const val NEST_RADIUS = 0.68f
        const val PETAL = 1.36f

        private val YARDS = listOf(3f to 12f, 3f to 3f, 12f to 3f, 12f to 12f)
    }
}

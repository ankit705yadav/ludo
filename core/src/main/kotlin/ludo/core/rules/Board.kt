package ludo.core.rules

const val SEATS = 4
const val TOKENS = 4

/** Squares on the loop every colour shares. */
const val LOOP = 52

/** A token that belongs to nobody in this game: an empty seat, or a player who left. */
const val OFF = -2
const val YARD = -1
const val START = 0

/** The last loop square a token stands on before it turns into its home column. */
const val LAST_LOOP = 50
const val HOME = 56

/** A square of the 15 by 15 grid. Column 0 is the left edge, row 0 the top. */
data class Cell(val col: Int, val row: Int)

/**
 * The one description of the board. The rules ask it which squares are the
 * same and which are safe; the drawing asks it where they are.
 *
 * Seat 0 has the yard at the bottom left and the others follow clockwise, so
 * seat 1 is top left, seat 2 top right and seat 3 bottom right.
 */
object Board {
    const val GRID = 15
    private const val BETWEEN_STARTS = LOOP / SEATS
    private const val STAR_AFTER_START = 8

    /** Seat 1's whole route, start square to centre. The others are quarter turns of it. */
    private val topLeftRoute: List<Cell> = buildList {
        for (c in 1..5) add(Cell(c, 6))
        for (r in 5 downTo 0) add(Cell(6, r))
        add(Cell(7, 0))
        for (r in 0..5) add(Cell(8, r))
        for (c in 9..14) add(Cell(c, 6))
        add(Cell(14, 7))
        for (c in 14 downTo 9) add(Cell(c, 8))
        for (r in 9..14) add(Cell(8, r))
        add(Cell(7, 14))
        for (r in 14 downTo 9) add(Cell(6, r))
        for (c in 5 downTo 0) add(Cell(c, 8))
        add(Cell(0, 7))
        for (c in 1..5) add(Cell(c, 7))
        add(Cell(7, 7))
    }

    private val routes: List<List<Cell>> = List(SEATS) { seat ->
        topLeftRoute.map { cell ->
            var c = cell
            repeat((seat + SEATS - 1) % SEATS) { c = Cell(GRID - 1 - c.row, c.col) }
            c
        }
    }

    /** Where a token of [seat] stands at [progress], from [START] to [HOME]. */
    fun cell(seat: Int, progress: Int): Cell = routes[seat][progress]

    /** The shared number of a loop square, or -1 when [progress] is not on the loop. */
    fun loopIndex(seat: Int, progress: Int): Int =
        if (progress in START..LAST_LOOP) (seat * BETWEEN_STARTS + progress) % LOOP else -1

    fun isSafe(loopIndex: Int): Boolean = isStart(loopIndex) || isStar(loopIndex)

    fun isStart(loopIndex: Int): Boolean = loopIndex % BETWEEN_STARTS == 0

    fun isStar(loopIndex: Int): Boolean = loopIndex % BETWEEN_STARTS == STAR_AFTER_START

    /** The cell of a loop square by its shared number. Seat 0's route covers all but one. */
    fun loopCell(loopIndex: Int): Cell {
        val seat = loopIndex / BETWEEN_STARTS
        return cell(seat, loopIndex % BETWEEN_STARTS)
    }
}

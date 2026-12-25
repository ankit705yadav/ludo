package app.ludo.p2p.game

import ludo.core.rules.Board
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.LAST_LOOP
import ludo.core.rules.SEATS
import ludo.core.rules.START
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** Where a move would end, and whether it would send anyone back. */
class Landing(val at: Int, val captures: Boolean)

/**
 * What tapping [token] would do now, so the board can show it beforehand. The
 * rules decide what is allowed; this only looks one step ahead for the eye.
 */
fun landing(s: GameState, token: Int): Landing {
    val seat = s.toMove
    val from = s.token(seat, token)
    val to = if (from == YARD) START else from + s.die
    if (to > LAST_LOOP) return Landing(minOf(to, HOME), false)
    val square = Board.loopIndex(seat, to)
    val captures = !Board.isSafe(square) && (0 until SEATS).any { other ->
        other != seat && (0 until TOKENS).any { Board.loopIndex(other, s.token(other, it)) == square }
    }
    return Landing(to, captures)
}

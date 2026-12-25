package ludo.core.match

import ludo.core.dice.FairDice
import ludo.core.rules.Board
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.LAST_LOOP
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** SplitMix64. Whole-number arithmetic only, so a seed gives the same sequence on every device. */
class Rng(seed: Long) {
    private var s = seed

    fun nextLong(): Long {
        s += GAMMA
        var z = s
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int = ((nextLong() ushr 33) % bound).toInt()

    private companion object {
        val GAMMA = 0x9E3779B97F4A7C15uL.toLong()
        val MIX_1 = 0xBF58476D1CE4E5B9uL.toLong()
        val MIX_2 = 0x94D049BB133111EBuL.toLong()
    }
}

/**
 * Picks a token by program. For the tests, the terminal player and the debug
 * self-play; never offered to players.
 */
object Bot {
    fun pick(state: GameState, rng: Rng): Int {
        val can = Rules.movable(state)
        return can.maxBy { score(state, it) * 16 + rng.nextInt(16) }
    }

    private fun score(s: GameState, token: Int): Int {
        val seat = s.toMove
        val from = s.token(seat, token)
        val to = Rules.destination(s, seat, token, s.die) ?: return -1
        if (to == HOME) return 9
        val square = Board.loopIndex(seat, to)
        val captures = square >= 0 && !Board.isSafe(square) && (0 until SEATS * TOKENS).any {
            it / TOKENS != seat && Board.loopIndex(it / TOKENS, s.tokens[it]) == square
        }
        return when {
            captures -> 10
            from == YARD -> 8
            from <= LAST_LOOP && to > LAST_LOOP -> 6
            square >= 0 && Board.isSafe(square) -> 5
            else -> to / 14
        }
    }
}

/**
 * A fixed run of games, dice and all, whose folded hash must come out the same
 * on every device. It runs as a unit test on the build machine and as an
 * instrumented test on phones; each compares against [GOLDEN].
 */
object DeterminismCheck {
    const val GAMES = 40
    const val SEED = 20261224L

    /** If the rules change on purpose, raise RULES_VERSION and copy the new value from the failing test. */
    const val GOLDEN = 976633382862348500L

    fun run(games: Int = GAMES, seed: Long = SEED): Long {
        val rng = Rng(seed)
        var folded = 0L
        for (n in 0 until games) {
            var s = Rules.newMatch(rng.nextLong(), Rules.seatsFor(2 + n % 3))
            while (!s.isOver) {
                s = checkNotNull(Rules.apply(s, next(s, rng))) { "game $n stuck in ${s.phase}" }.state
                folded = folded * 1099511628211L + s.hash()
            }
        }
        return folded
    }

    private var secret = ""

    /** The next event of an honest game with halves drawn from [rng]. */
    private fun next(s: GameState, rng: Rng): Event = when (s.phase) {
        Phase.ROLL -> {
            secret = half(rng)
            val witness = if (s.toMove == SEAT_HOST) (1 until SEATS).first { Rules.mayWitness(s, SEAT_HOST, it) } else SEAT_HOST
            Event.Commit(s.toMove, s.roll + 1, FairDice.commitTo(secret), witness)
        }
        Phase.NONCE -> Event.Nonce(s.roll, half(rng))
        Phase.REVEAL -> Event.Reveal(s.roll, secret)
        Phase.MOVE -> Event.Move(s.toMove, Bot.pick(s, rng))
        Phase.OVER -> Event.NewGame
    }

    private fun half(rng: Rng): String {
        val out = ByteArray(FairDice.HALF_BYTES)
        for (i in out.indices) out[i] = rng.nextInt(256).toByte()
        return FairDice.hex(out)
    }
}

package ludo.core.rules

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ludo.core.dice.FairDice

/** Something that happened at the table. The host numbers these and every phone applies them. */
@Serializable
sealed class Event {
    /** [seat] begins roll number [roll], and [witness] is asked for the other half. */
    @Serializable
    @SerialName("commit")
    data class Commit(val seat: Int, val roll: Int, val commit: String, val witness: Int) : Event()

    /** The witness went away before giving its half, so another phone is asked. */
    @Serializable
    @SerialName("witness")
    data class Witness(val roll: Int, val witness: Int) : Event()

    @Serializable
    @SerialName("nonce")
    data class Nonce(val roll: Int, val nonce: String) : Event()

    @Serializable
    @SerialName("reveal")
    data class Reveal(val roll: Int, val secret: String) : Event()

    @Serializable
    @SerialName("move")
    data class Move(val seat: Int, val token: Int) : Event()

    /** [seat] left on purpose or was removed. */
    @Serializable
    @SerialName("retire")
    data class Retire(val seat: Int) : Event()

    @Serializable
    @SerialName("again")
    data object NewGame : Event()
}

/** What an event did, in order, for whoever draws and describes it. */
sealed interface Effect {
    data class RollBegan(val seat: Int) : Effect
    data class Rolled(val seat: Int, val die: Int) : Effect

    /** A third six in a row counts for nothing. */
    data class RollVoid(val seat: Int) : Effect
    data class NoMove(val seat: Int) : Effect
    data class Moved(val seat: Int, val token: Int, val from: Int, val to: Int) : Effect
    data class Captured(val by: Int, val seat: Int, val token: Int, val from: Int) : Effect
    data class GotHome(val seat: Int, val token: Int) : Effect
    data class Placed(val seat: Int, val place: Int) : Effect
    data class Retired(val seat: Int) : Effect
    data object GameOver : Effect
    data object NewGame : Effect
}

class Outcome(val state: GameState, val effects: List<Effect>)

/**
 * The rules of the game as pure functions. An event that is not allowed gives
 * null and changes nothing. House rules, if they ever come, belong here.
 */
object Rules {
    private const val VOID_SIXES = 3

    fun newMatch(matchId: Long, seats: List<Int>): GameState {
        require(seats.size in 2..SEATS && seats.toSet().size == seats.size)
        val s = GameState(matchId)
        for (seat in seats) s.inGame[seat] = true
        s.firstSeat = seats.min()
        setOut(s)
        return s
    }

    /** Which seats [count] players take. Two sit opposite each other. */
    fun seatsFor(count: Int): List<Int> = if (count == 2) listOf(0, 2) else (0 until count).toList()

    fun apply(state: GameState, event: Event): Outcome? {
        val s = state.copy()
        val fx = ArrayList<Effect>()
        val allowed = when (event) {
            is Event.Commit -> commit(s, event, fx)
            is Event.Witness -> witness(s, event)
            is Event.Nonce -> nonce(s, event)
            is Event.Reveal -> reveal(s, event, fx)
            is Event.Move -> move(s, event, fx)
            is Event.Retire -> retire(s, event, fx)
            Event.NewGame -> newGame(s, fx)
        }
        if (!allowed) return null
        s.seq++
        return Outcome(s, fx)
    }

    /** A roll on a phone that everybody is looking at, which needs no witness. */
    fun rollHere(state: GameState, die: Int): Outcome? {
        if (state.phase != Phase.ROLL || die !in 1..6) return null
        val s = state.copy()
        val fx = ArrayList<Effect>()
        s.roll++
        fx += Effect.RollBegan(s.toMove)
        landed(s, die, fx)
        s.seq++
        return Outcome(s, fx)
    }

    /** Where [token] would end up, or null if it cannot move by [die]. */
    fun destination(state: GameState, seat: Int, token: Int, die: Int): Int? {
        val at = state.token(seat, token)
        return when {
            at == YARD -> if (die == 6) START else null
            at in START until HOME && at + die <= HOME -> at + die
            else -> null
        }
    }

    /** The tokens the player to move may move now. */
    fun movable(state: GameState): List<Int> =
        if (state.phase != Phase.MOVE) emptyList() else movable(state, state.toMove, state.die)

    private fun movable(state: GameState, seat: Int, die: Int): List<Int> =
        (0 until TOKENS).filter { destination(state, seat, it, die) != null }

    /**
     * The token to move when there is nothing to choose, or null. Two tokens
     * on the same square make the same move, so that is no choice either.
     */
    fun onlyMove(state: GameState): Int? {
        val can = movable(state)
        return can.firstOrNull()?.takeIf { can.distinctBy { t -> state.token(state.toMove, t) }.size == 1 }
    }

    /** The host is the witness, except of its own rolls, which need a guest who is still at the table. */
    fun mayWitness(state: GameState, roller: Int, witness: Int): Boolean =
        if (roller != SEAT_HOST) {
            witness == SEAT_HOST
        } else {
            witness in 1 until SEATS && state.inGame[witness] && !state.left[witness]
        }

    // ------------------------------------------------------------- the dice

    private fun commit(s: GameState, e: Event.Commit, fx: MutableList<Effect>): Boolean {
        if (s.phase != Phase.ROLL || e.seat != s.toMove || e.roll != s.roll + 1) return false
        if (!FairDice.isHalf(e.commit) || !mayWitness(s, e.seat, e.witness)) return false
        s.roll = e.roll
        s.commit = e.commit
        s.witness = e.witness
        s.nonce = ""
        s.secret = ""
        s.die = 0
        s.phase = Phase.NONCE
        fx += Effect.RollBegan(e.seat)
        return true
    }

    private fun witness(s: GameState, e: Event.Witness): Boolean {
        // Never once a half has been given: that would be a second try at the roll.
        if (s.phase != Phase.NONCE || e.roll != s.roll || e.witness == s.witness) return false
        if (!mayWitness(s, s.toMove, e.witness)) return false
        s.witness = e.witness
        return true
    }

    private fun nonce(s: GameState, e: Event.Nonce): Boolean {
        if (s.phase != Phase.NONCE || e.roll != s.roll || !FairDice.isHalf(e.nonce)) return false
        s.nonce = e.nonce
        s.phase = Phase.REVEAL
        return true
    }

    private fun reveal(s: GameState, e: Event.Reveal, fx: MutableList<Effect>): Boolean {
        if (s.phase != Phase.REVEAL || e.roll != s.roll || !FairDice.opens(s.commit, e.secret)) return false
        s.secret = e.secret
        landed(s, FairDice.die(e.secret, s.nonce, s.matchId, s.roll), fx)
        return true
    }

    private fun landed(s: GameState, die: Int, fx: MutableList<Effect>) {
        val seat = s.toMove
        s.die = die
        s.sixes = if (die == 6) s.sixes + 1 else 0
        fx += Effect.Rolled(seat, die)
        when {
            s.sixes == VOID_SIXES -> {
                fx += Effect.RollVoid(seat)
                passTurn(s)
            }
            movable(s, seat, die).isEmpty() -> {
                fx += Effect.NoMove(seat)
                passTurn(s)
            }
            else -> s.phase = Phase.MOVE
        }
    }

    // --------------------------------------------------------- the tokens

    private fun move(s: GameState, e: Event.Move, fx: MutableList<Effect>): Boolean {
        if (s.phase != Phase.MOVE || e.seat != s.toMove || e.token !in 0 until TOKENS) return false
        val to = destination(s, e.seat, e.token, s.die) ?: return false
        val from = s.token(e.seat, e.token)
        s.tokens[e.seat * TOKENS + e.token] = to
        fx += Effect.Moved(e.seat, e.token, from, to)

        var again = s.die == 6
        val square = Board.loopIndex(e.seat, to)
        if (square >= 0 && !Board.isSafe(square)) {
            for (other in 0 until SEATS) {
                if (other == e.seat) continue
                for (t in 0 until TOKENS) {
                    val at = s.token(other, t)
                    if (at < START || Board.loopIndex(other, at) != square) continue
                    s.tokens[other * TOKENS + t] = YARD
                    fx += Effect.Captured(e.seat, other, t, at)
                    again = true
                }
            }
        }
        if (to == HOME) {
            fx += Effect.GotHome(e.seat, e.token)
            again = true
        }

        if (s.homeCount(e.seat) == TOKENS) {
            settlePlace(s, e.seat, firstFreePlace(s), fx)
            if (!endIfDecided(s, fx)) passTurn(s)
        } else if (again) {
            s.phase = Phase.ROLL
        } else {
            passTurn(s)
        }
        return true
    }

    private fun retire(s: GameState, e: Event.Retire, fx: MutableList<Effect>): Boolean {
        if (e.seat !in 0 until SEATS || !s.inGame[e.seat] || s.left[e.seat]) return false
        s.left[e.seat] = true
        fx += Effect.Retired(e.seat)
        if (s.isOver || !s.isPlaying(e.seat)) return true
        for (t in 0 until TOKENS) s.tokens[e.seat * TOKENS + t] = OFF
        settlePlace(s, e.seat, lastFreePlace(s), fx)
        // A roll of theirs that was under way goes with them.
        if (!endIfDecided(s, fx) && s.toMove == e.seat) passTurn(s)
        return true
    }

    private fun newGame(s: GameState, fx: MutableList<Effect>): Boolean {
        if (!s.isOver) return false
        for (seat in 0 until SEATS) if (s.left[seat]) s.inGame[seat] = false
        if (s.inGame.count { it } < 2) return false
        s.game++
        s.firstSeat = nextSeat(s.firstSeat) { s.inGame[it] }
        setOut(s)
        fx += Effect.NewGame
        return true
    }

    private fun setOut(s: GameState) {
        for (seat in 0 until SEATS) {
            s.place[seat] = 0
            for (t in 0 until TOKENS) s.tokens[seat * TOKENS + t] = if (s.inGame[seat]) YARD else OFF
        }
        s.phase = Phase.ROLL
        s.toMove = s.firstSeat
        s.sixes = 0
        s.die = 0
    }

    private fun passTurn(s: GameState) {
        s.toMove = nextSeat(s.toMove) { s.isPlaying(it) }
        s.phase = Phase.ROLL
        s.sixes = 0
    }

    private inline fun nextSeat(after: Int, wanted: (Int) -> Boolean): Int {
        for (step in 1..SEATS) {
            val seat = (after + step) % SEATS
            if (wanted(seat)) return seat
        }
        error("nobody is left at the table")
    }

    private fun settlePlace(s: GameState, seat: Int, place: Int, fx: MutableList<Effect>) {
        s.place[seat] = place
        fx += Effect.Placed(seat, place)
    }

    private fun firstFreePlace(s: GameState): Int = (1..SEATS).first { it !in s.place }

    /** Leavers fill the places from the bottom, so the first to go comes last. */
    private fun lastFreePlace(s: GameState): Int = (s.inGame.count { it } downTo 1).first { it !in s.place }

    private fun endIfDecided(s: GameState, fx: MutableList<Effect>): Boolean {
        val still = (0 until SEATS).filter { s.isPlaying(it) }
        if (still.size > 1) return false
        still.firstOrNull()?.let { settlePlace(s, it, firstFreePlace(s), fx) }
        s.phase = Phase.OVER
        s.sixes = 0
        fx += Effect.GameOver
        return true
    }
}

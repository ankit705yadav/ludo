package ludo.core.rules

/**
 * Raise this whenever the same events could leave a different state, or the
 * phones learn to say something an older app would not understand.
 */
const val RULES_VERSION = 2

const val NOBODY = -1

/** The host always holds the first seat. */
const val SEAT_HOST = 0

enum class Phase {
    /** [GameState.toMove] is to roll. */
    ROLL,

    /** The roller has committed; the witness owes its half. */
    NONCE,

    /** Both halves are fixed; the roller must open its own. */
    REVEAL,

    /** The die is known and [GameState.toMove] must move. */
    MOVE,
    OVER,
}

/**
 * Everything about a match between events. This is what the phones must agree
 * on, what gets saved, and what [hash] covers. Treat it as a value: [Rules]
 * copies it and never changes one it was given.
 */
class GameState(val matchId: Long) {
    /** Events applied since the match began, across all its games. */
    var seq = 0

    /** Games in this match, starting at 1. */
    var game = 1
    var firstSeat = SEAT_HOST

    /** Seats taking part in this game. */
    val inGame = BooleanArray(SEATS)

    /** Players who left on purpose or were removed. They keep their place but nothing else. */
    val left = BooleanArray(SEATS)

    /** Finishing place from 1, or 0 while still playing. */
    val place = IntArray(SEATS)

    /** Progress of every token, four per seat. */
    val tokens = IntArray(SEATS * TOKENS) { OFF }

    var phase = Phase.ROLL
    var toMove = SEAT_HOST

    /** Sixes rolled in a row this turn. */
    var sixes = 0

    /** Rolls begun in this match. Each has its own number for good. */
    var roll = 0

    /** What roll number [roll] came to, or 0 while it is open. */
    var die = 0

    // The halves of the latest roll, kept until the next one begins so a phone
    // that dropped at the wrong moment can still check its own part in it.
    var commit = ""
    var witness = NOBODY
    var nonce = ""
    var secret = ""

    val isOver: Boolean get() = phase == Phase.OVER

    fun token(seat: Int, index: Int): Int = tokens[seat * TOKENS + index]

    fun isPlaying(seat: Int): Boolean = inGame[seat] && place[seat] == 0

    fun homeCount(seat: Int): Int = (0 until TOKENS).count { token(seat, it) == HOME }

    fun copy(): GameState {
        val c = GameState(matchId)
        c.seq = seq
        c.game = game
        c.firstSeat = firstSeat
        inGame.copyInto(c.inGame)
        left.copyInto(c.left)
        place.copyInto(c.place)
        tokens.copyInto(c.tokens)
        c.phase = phase
        c.toMove = toMove
        c.sixes = sixes
        c.roll = roll
        c.die = die
        c.commit = commit
        c.witness = witness
        c.nonce = nonce
        c.secret = secret
        return c
    }

    /** FNV-1a over every field. Any difference between two phones shows up here. */
    fun hash(): Long {
        var h = FNV_OFFSET
        fun byte(b: Int) {
            h = (h xor (b and 0xff).toLong()) * FNV_PRIME
        }
        fun mix(v: Long) {
            for (b in 0 until 8) byte((v ushr (8 * b)).toInt())
        }
        fun mix(v: Int) = mix(v.toLong())
        fun mix(s: String) {
            mix(s.length)
            for (ch in s) byte(ch.code)
        }
        mix(matchId)
        mix(seq)
        mix(game)
        mix(firstSeat)
        for (s in 0 until SEATS) {
            mix(if (inGame[s]) 1 else 0)
            mix(if (left[s]) 1 else 0)
            mix(place[s])
        }
        for (t in tokens) mix(t)
        mix(phase.ordinal)
        mix(toMove)
        mix(sixes)
        mix(roll)
        mix(die)
        mix(commit)
        mix(witness)
        mix(nonce)
        mix(secret)
        return h
    }

    private companion object {
        const val FNV_OFFSET = -3750763034362895579L // 0xcbf29ce484222325
        const val FNV_PRIME = 1099511628211L
    }
}

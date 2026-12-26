package ludo.core.match

import kotlinx.serialization.Serializable
import ludo.core.dice.FairDice
import ludo.core.net.ChatLine
import ludo.core.net.Protocol
import ludo.core.net.StateDto
import ludo.core.net.toDto
import ludo.core.net.toState
import ludo.core.rules.Effect
import ludo.core.rules.GameState
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import java.security.SecureRandom

/** Someone at the table. [seat] is -1 in the lobby. [link] says how their phone is reached, when known. */
data class Player(val seat: Int, val name: String, val here: Boolean, val link: String? = null)

/**
 * One phone's view of the table, whichever way it is being played: hosting,
 * joined to a host, or everyone round one phone. The screen talks to this and
 * need not know which.
 *
 * Not thread-safe. Call everything, transport callbacks included, from one
 * thread.
 */
abstract class TableSession {
    interface Listener {
        /** An event was applied and [state] is what it left. For animation and sound. */
        fun onEffects(effects: List<Effect>, state: GameState) {}

        /** Someone at the table spoke, this player included. */
        fun onSaid(line: ChatLine) {}

        fun onReacted(seat: Int, emoji: String) {}

        /** Anything at all may have changed: redraw. */
        fun onChanged() {}
    }

    var listener: Listener? = null

    /** Null until the game has started. */
    var state: GameState? = null
        protected set

    /** The seat this phone plays, or null when everyone shares it. -1 before seats are given out. */
    abstract val mySeat: Int?

    abstract val players: List<Player>

    /** Seats that have asked for another game. */
    abstract val again: Set<Int>

    /** Times two phones' states differed and one took the other's. Zero unless something is wrong. */
    var repairs = 0
        protected set

    /** Messages turned down as illegal, out of turn or unreadable. */
    var refused = 0
        protected set

    var diceFailures = 0
        protected set

    /** Why the dice can no longer be trusted, in a sentence, or null while they can. */
    var diceAlarm: String? = null
        protected set

    abstract fun canRoll(): Boolean

    /** Begin a roll. False if it is not allowed right now. */
    abstract fun roll(): Boolean

    abstract fun canMove(): Boolean

    abstract fun move(token: Int): Boolean

    /** Ask for another game once this one is over. */
    abstract fun askAgain()

    /**
     * What has been said, oldest first. It lives in memory only and is gone
     * when the host's app closes. Players round one phone have no need of it.
     */
    open val chat: List<ChatLine> get() = emptyList()

    /** True for a line of this player's that has not reached the table yet. */
    open fun isSending(line: ChatLine): Boolean = false

    /** Whether there is anyone to talk to and a way to reach them. */
    open fun canTalk(): Boolean = false

    /** False if it was not sent: nothing in it, nobody to hear it, or too much at once. */
    open fun say(text: String): Boolean = false

    /** Show one [emoji], as [ludo.core.net.Emoji] knows it, over this player's corner on every phone. False if it was not sent. */
    open fun react(emoji: String): Boolean = false

    /** Whether voice notes can be sent. False while [canTalk] is, and at a table whose host has an app too old for them. */
    open fun canSpeak(): Boolean = false

    /** Send a voice note, as [ludo.core.net.VoiceNote] describes it. False if it was not sent. */
    open fun speak(sound: ByteArray): Boolean = false

    /** The sound of a voice note, or null while it is not on this phone. */
    open fun soundOf(line: ChatLine): ByteArray? = null

    /** Ask for the sound of a note that was sent while this phone was away. [Listener.onChanged] tells when it is here. */
    open fun fetch(line: ChatLine) {}

    fun isMyTurn(): Boolean {
        val s = state ?: return false
        return !s.isOver && (mySeat == null || mySeat == s.toMove)
    }

    fun nameOf(seat: Int): String = players.firstOrNull { it.seat == seat }?.name ?: "Player"

    fun isHere(seat: Int): Boolean = players.firstOrNull { it.seat == seat }?.here ?: false

    /**
     * The seat everybody is waiting for because its phone is away, or null. A
     * roll by the host needs a guest to witness it, so with every guest away
     * the answer is the first of them even on the host's own turn.
     */
    fun waitingFor(): Int? {
        val s = state ?: return null
        if (s.isOver) return null
        if (mySeat != null && !isHere(SEAT_HOST)) return SEAT_HOST
        val owing = if (s.phase == Phase.NONCE) s.witness else s.toMove
        if (!isHere(owing)) return owing
        if (mySeat != null && s.phase == Phase.ROLL && s.toMove == SEAT_HOST) {
            val guests = (1 until SEATS).filter { Rules.mayWitness(s, SEAT_HOST, it) }
            if (guests.none { isHere(it) }) return guests.firstOrNull()
        }
        return null
    }
}

enum class HalfKind { SECRET, NONCE }

/**
 * This phone's half of a roll. [commit] is the roller's published hash that
 * the half belongs with, so a witness can tell if it is asked twice.
 */
@Serializable
data class Half(val matchId: Long, val roll: Int, val commit: String, val half: String)

/**
 * Where a session keeps what must survive the app being killed. Both kinds of
 * write must be on disk before they return: a message that depends on them is
 * sent straight afterwards.
 */
interface Keeper {
    fun save(table: SavedTable)
    fun half(kind: HalfKind): Half?
    fun keep(kind: HalfKind, half: Half)
}

/** A keeper that forgets with the process, for tests and the terminal player. */
class MemoryKeeper : Keeper {
    var saved: SavedTable? = null
    private val halves = HashMap<HalfKind, Half>()
    override fun save(table: SavedTable) {
        saved = table
    }

    override fun half(kind: HalfKind): Half? = halves[kind]
    override fun keep(kind: HalfKind, half: Half) {
        halves[kind] = half
    }
}

@Serializable
data class SavedPlayer(val seat: Int, val id: String, val name: String)

/** A table as it goes to disk. */
@Serializable
class SavedTable(
    val matchId: Long,
    val mySeat: Int,
    val players: List<SavedPlayer>,
    val state: StateDto?,
    val diceFailures: Int = 0,
    val diceAlarm: String? = null,
) {
    fun encode(): String = Protocol.json.encodeToString(serializer(), this)

    companion object {
        fun of(state: GameState) = SavedTable(state.matchId, NOBODY, emptyList(), state.toDto())

        /** Null if it does not parse or holds a position that cannot be. */
        fun decode(text: String): SavedTable? = try {
            Protocol.json.decodeFromString(serializer(), text).takeIf { it.state == null || it.state.toState() != null }
        } catch (_: Exception) {
            null
        }
    }
}

/** Makes up the last word of the roller, instead of the one it committed to. Only to test that this is caught. */
typealias Forgery = (nonce: String, matchId: Long, roll: Int) -> String

object Halves {
    private val random = SecureRandom()

    fun fresh(): String = FairDice.hex(ByteArray(FairDice.HALF_BYTES).also { random.nextBytes(it) })

    /** A secret that would make the roll a six. Any phone that checks will see it was not the one committed. */
    val SIXES: Forgery = { nonce, matchId, roll ->
        generateSequence { fresh() }.first { FairDice.die(it, nonce, matchId, roll) == 6 }
    }
}

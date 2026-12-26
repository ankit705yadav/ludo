package ludo.core.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ludo.core.dice.FairDice
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.OFF
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** A [GameState] on the wire or on disk. */
@Serializable
class StateDto(
    val matchId: Long,
    val seq: Int,
    val game: Int,
    val firstSeat: Int,
    val inGame: List<Boolean>,
    val left: List<Boolean>,
    val place: List<Int>,
    val tokens: List<Int>,
    val phase: Int,
    val toMove: Int,
    val sixes: Int,
    val roll: Int,
    val die: Int,
    val commit: String,
    val witness: Int,
    val nonce: String,
    val secret: String,
)

fun GameState.toDto() = StateDto(
    matchId, seq, game, firstSeat, inGame.toList(), left.toList(), place.toList(), tokens.toList(),
    phase.ordinal, toMove, sixes, roll, die, commit, witness, nonce, secret,
)

/** Null if this is not a position the rules could be in. It came from another phone, so check it. */
fun StateDto.toState(): GameState? {
    if (inGame.size != SEATS || left.size != SEATS || place.size != SEATS || tokens.size != SEATS * TOKENS) return null
    if (seq < 0 || game < 1 || roll < 0 || die !in 0..6 || sixes !in 0..2) return null
    if (firstSeat !in 0 until SEATS || toMove !in 0 until SEATS || witness !in NOBODY until SEATS) return null
    if (phase !in Phase.entries.indices || inGame.count { it } < 2) return null
    for (half in listOf(commit, nonce, secret)) if (half.isNotEmpty() && !FairDice.isHalf(half)) return null
    val s = GameState(matchId)
    s.seq = seq
    s.game = game
    s.firstSeat = firstSeat
    s.phase = Phase.entries[phase]
    s.toMove = toMove
    s.sixes = sixes
    s.roll = roll
    s.die = die
    s.commit = commit
    s.witness = witness
    s.nonce = nonce
    s.secret = secret
    for (seat in 0 until SEATS) {
        s.inGame[seat] = inGame[seat]
        s.left[seat] = left[seat]
        s.place[seat] = place[seat]
        if (place[seat] !in 0..SEATS || (!inGame[seat] && place[seat] != 0)) return null
        val own = tokens.subList(seat * TOKENS, (seat + 1) * TOKENS)
        val range = if (s.isPlaying(seat)) YARD..HOME else OFF..HOME
        if (own.any { it !in range }) return null
        if (!inGame[seat] && own.any { it != OFF }) return null
        for (t in 0 until TOKENS) s.tokens[seat * TOKENS + t] = own[t]
    }
    if (secret.isNotEmpty()) {
        if (nonce.isEmpty() || !FairDice.opens(commit, secret)) return null
        if (die != FairDice.die(secret, nonce, matchId, roll)) return null
    }
    val sound = when (s.phase) {
        Phase.OVER -> (0 until SEATS).none { s.isPlaying(it) }
        Phase.ROLL -> true
        Phase.NONCE -> commit.isNotEmpty() && nonce.isEmpty() && secret.isEmpty() && Rules.mayWitness(s, toMove, witness)
        Phase.REVEAL -> commit.isNotEmpty() && nonce.isNotEmpty() && secret.isEmpty()
        Phase.MOVE -> die != 0 && (commit.isEmpty() || secret.isNotEmpty()) && Rules.movable(s).isNotEmpty()
    }
    return s.takeIf { sound && (s.isOver || s.isPlaying(toMove)) }
}

/** Who is at the table, as the host tells it. [seat] is -1 until the game has started. */
@Serializable
data class PlayerDto(val seat: Int, val name: String, val here: Boolean)

@Serializable
class TableDto(
    val players: List<PlayerDto>,
    /** Seats that have asked for another game. */
    val again: List<Int> = emptyList(),
    /** The seat whose phone failed a dice check, or -1. */
    val suspect: Int = NOBODY,
)

enum class Refusal { VERSION, FULL, STARTED, REMOVED, HOST_LEFT }

/**
 * Everything the phones say to each other. An app that meets a message or a
 * field it does not know passes over it, so talk can be added to without
 * [ludo.core.rules.RULES_VERSION] changing, as long as nothing in the game
 * waits for an answer.
 */
@Serializable
sealed class Msg {
    // ------------------------------------------------------ guest to host

    /** First on every connection, and again whenever a guest finds it has lost its place. */
    @Serializable
    @SerialName("hello")
    class Hello(
        val v: Int,
        val name: String,
        val matchId: Long = 0,
        val seq: Int = 0,
        val hash: Long = 0,
        /** This app can play voice notes. Those before 0.5.0 cannot. */
        val voice: Boolean = false,
        /** This app can show any emoji as a reaction. Those before 0.8.0 know only [Emoji.OLD]. */
        val emoji: Boolean = false,
    ) : Msg()

    @Serializable
    @SerialName("commit?")
    class AskCommit(val roll: Int, val commit: String) : Msg()

    @Serializable
    @SerialName("nonce?")
    class AskNonce(val roll: Int, val nonce: String) : Msg()

    @Serializable
    @SerialName("reveal?")
    class AskReveal(val roll: Int, val secret: String) : Msg()

    /** [seq] is the position the player was looking at. */
    @Serializable
    @SerialName("move?")
    class AskMove(val seq: Int, val token: Int) : Msg()

    @Serializable
    @SerialName("again?")
    class AskAgain(val game: Int) : Msg()

    @Serializable
    @SerialName("say?")
    class AskSay(val ref: Int, val text: String) : Msg()

    /** [face] is the position of [emoji] in [Emoji.OLD], for an app that knows no other, or -1. See [Emoji.read]. */
    @Serializable
    @SerialName("react?")
    class AskReact(val face: Int, val emoji: String = "") : Msg()

    /** A voice note, a piece at a time. */
    @Serializable
    @SerialName("note?")
    class AskNote(val ref: Int, val piece: Piece) : Msg()

    /** The sound of a note that was sent while this phone was away. */
    @Serializable
    @SerialName("fetch?")
    class AskFetch(val seat: Int, val ref: Int) : Msg()

    @Serializable
    @SerialName("leave")
    data object Leave : Msg()

    // ------------------------------------------------------ host to guest

    /** The whole truth: sent on every connect. [state] is null in the lobby. */
    @Serializable
    @SerialName("full")
    class Full(
        val v: Int,
        val matchId: Long,
        val you: Int,
        val table: TableDto,
        val state: StateDto? = null,
        val hash: Long = 0,
        /** The last things said, so that someone who was away can catch up. */
        val chat: List<ChatLine> = emptyList(),
        /** This app can pass voice notes on. */
        val voice: Boolean = false,
        /** This app can pass any emoji on as a reaction. */
        val emoji: Boolean = false,
    ) : Msg()

    /** Event number [seq] and the hash of the state it leaves. */
    @Serializable
    @SerialName("event")
    class Happened(val seq: Int, val event: Event, val hash: Long) : Msg()

    @Serializable
    @SerialName("table")
    class Table(val table: TableDto) : Msg()

    @Serializable
    @SerialName("said")
    class Said(val line: ChatLine) : Msg()

    /** The sound of a voice note. Its [Said] follows the last piece, so a note is whole when it is announced. */
    @Serializable
    @SerialName("note")
    class Note(val seat: Int, val ref: Int, val piece: Piece) : Msg()

    @Serializable
    @SerialName("reacted")
    class Reacted(val seat: Int, val face: Int, val emoji: String = "") : Msg()

    /** How the host reaches each seat, for the connection details. */
    @Serializable
    @SerialName("links")
    class Links(val links: Map<Int, String>) : Msg()

    @Serializable
    @SerialName("refused")
    class Refused(val why: Refusal) : Msg()
}

object Names {
    const val MAX = 12

    /** A name fit to show, whatever was sent. */
    fun clean(text: String): String {
        val plain = text.filterNot { it.isISOControl() || it.category in UNSEEN }.trim()
        var cut = plain.take(MAX)
        // Do not cut an emoji in half.
        if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut = cut.dropLast(1)
        return cut.trim().ifEmpty { "Player" }
    }

    // Direction overrides, zero-width characters and line separators.
    private val UNSEEN = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)
}

object Protocol {
    val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "t"
    }

    fun encode(msg: Msg): ByteArray = json.encodeToString(Msg.serializer(), msg).encodeToByteArray()

    /** Null for anything that does not parse. */
    fun decode(frame: ByteArray): Msg? = try {
        json.decodeFromString(Msg.serializer(), frame.decodeToString())
    } catch (_: Exception) {
        null
    }
}

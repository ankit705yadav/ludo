package ludo.core.match

import ludo.core.dice.FairDice
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.Emoji
import ludo.core.net.Msg
import ludo.core.net.Names
import ludo.core.net.Pace
import ludo.core.net.Pieces
import ludo.core.net.PlayerDto
import ludo.core.net.Protocol
import ludo.core.net.Refusal
import ludo.core.net.TableDto
import ludo.core.net.Transport
import ludo.core.net.VoiceNote
import ludo.core.net.toDto
import ludo.core.net.toState
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.RULES_VERSION
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import kotlin.random.Random

/**
 * A guest's phone. It asks the host for what it wants to do and applies only
 * what the host announces, but it does not take the host's word for it: every
 * event goes through the same rules here, and every roll is checked.
 */
class GuestSession(
    private val transport: Transport,
    myName: String,
    saved: SavedTable?,
    private val keeper: Keeper,
    /** Only ever different in a test. */
    private val rulesVersion: Int = RULES_VERSION,
    private val forgery: Forgery? = null,
    /** Only ever false in a test: an app from before voice notes. */
    private val voice: Boolean = true,
    /** Only ever false in a test: an app from before 0.8.0. */
    private val emoji: Boolean = true,
    clock: () -> Long = System::nanoTime,
) : TableSession(), Transport.Listener {

    private val myName = Names.clean(myName)
    private var matchId = saved?.matchId ?: 0L
    private var seat = saved?.mySeat ?: NOBODY
    private var table = TableDto(emptyList())
    private var links: Map<Int, String> = emptyMap()

    var connected = false
        private set

    /** True once the host has told this phone where things stand since connecting. */
    var synced = false
        private set

    /** The host turned this phone away, or ended the game. There is no way back. */
    var refusal: Refusal? = null
        private set

    // Asked for and not yet answered, so a second tap does not ask twice.
    private var askedAt = -1
    private var wantsAgainGame = 0

    // What the host has passed on, and what this phone has yet to hear back.
    private var lines: List<ChatLine> = emptyList()
    private val unheard = ArrayList<ChatLine>()
    private var caughtUp = false
    private val pace = Pace(Chat.MOST, Chat.WINDOW_NANOS, clock)

    // Voice notes: the sounds of those in the chat, by who sent them and their number.
    private val sounds = HashMap<Pair<Int, Int>, ByteArray>()
    private val pieces = Pieces()
    private val notePace = Pace(VoiceNote.MOST, VoiceNote.WINDOW_NANOS, clock)
    private var hostVoice = false
    private var hostEmoji = false

    // What this phone has already sent for the roll in flight on this connection.
    private var sentCommit = 0
    private var sentNonce = 0
    private var sentReveal = 0

    /** The host has let this phone in at least once. */
    var admitted = saved != null
        private set

    init {
        state = saved?.state?.toState()
        diceFailures = saved?.diceFailures ?: 0
        diceAlarm = saved?.diceAlarm
        saved?.players?.let { old ->
            table = TableDto(old.map { PlayerDto(it.seat, it.name, false) })
        }
        transport.listener = this
    }

    override val mySeat: Int get() = seat

    override val players: List<Player>
        get() = table.players.map {
            // With the line to the host down, nothing is known about anyone else.
            val here = if (it.seat == seat && seat != NOBODY) true else it.here && connected && synced
            Player(it.seat, it.name, here, links[it.seat].takeIf { _ -> here })
        }

    override val again: Set<Int> get() = table.again.toSet()

    /** The seat whose dice the host has caught out, or -1. */
    val suspect: Int get() = table.suspect

    private val ready: Boolean get() = connected && synced && diceAlarm == null && refusal == null && table.suspect == NOBODY

    override fun canRoll(): Boolean {
        val s = state ?: return false
        return ready && s.phase == Phase.ROLL && s.toMove == seat && askedAt != s.seq
    }

    override fun roll(): Boolean {
        if (!canRoll()) return false
        askedAt = state!!.seq
        sendCommit(state!!.roll + 1)
        listener?.onChanged()
        return true
    }

    override fun canMove(): Boolean {
        val s = state ?: return false
        return ready && s.phase == Phase.MOVE && s.toMove == seat && askedAt != s.seq
    }

    override fun move(token: Int): Boolean {
        val s = state ?: return false
        if (!canMove() || token !in Rules.movable(s)) return false
        askedAt = s.seq
        send(Msg.AskMove(s.seq, token))
        listener?.onChanged()
        return true
    }

    override fun askAgain() {
        val s = state ?: return
        if (!s.isOver) return
        wantsAgainGame = s.game
        send(Msg.AskAgain(s.game))
        listener?.onChanged()
    }

    val wantsAgain: Boolean get() = state?.let { it.isOver && it.game == wantsAgainGame } ?: false

    override val chat: List<ChatLine> get() = lines + unheard

    override fun isSending(line: ChatLine): Boolean = line in unheard

    override fun canTalk(): Boolean = connected && synced && state != null && refusal == null && diceAlarm == null

    override fun say(text: String): Boolean {
        val clean = Chat.clean(text)
        if (clean == null || !canTalk() || unheard.size >= Chat.MOST || !pace.take()) return false
        val line = ChatLine(seat, Random.nextInt(), clean)
        unheard += line
        send(Msg.AskSay(line.ref, line.text))
        listener?.onChanged()
        return true
    }

    override fun react(emoji: String): Boolean {
        val old = Emoji.OLD.indexOf(emoji)
        if (!Emoji.isOne(emoji)) return false
        // A host that does not know it can still pass it on as something said.
        if (old < 0 && !hostEmoji) return say(emoji)
        if (!canTalk() || !pace.take()) return false
        send(Msg.AskReact(old, emoji))
        return true
    }

    /** The host's app is from before voice notes. */
    val hostIsOlder: Boolean get() = synced && !hostVoice

    override fun canSpeak(): Boolean = canTalk() && hostVoice && voice

    override fun speak(sound: ByteArray): Boolean {
        val ms = VoiceNote.lengthMs(sound)
        if (ms == null || !canSpeak() || unheard.size >= Chat.MOST || !notePace.take()) return false
        val line = ChatLine(seat, Random.nextInt(), VoiceNote.label(ms), ms)
        sounds[line.seat to line.ref] = sound
        unheard += line
        ask(line)
        listener?.onChanged()
        return true
    }

    override fun soundOf(line: ChatLine): ByteArray? = sounds[line.seat to line.ref]

    override fun fetch(line: ChatLine) {
        if (line.note > 0 && canSpeak() && soundOf(line) == null) send(Msg.AskFetch(line.seat, line.ref))
    }

    /** Send one of this player's own lines, words or sound. */
    private fun ask(line: ChatLine) {
        val sound = soundOf(line)
        if (sound == null) send(Msg.AskSay(line.ref, line.text)) else for (piece in Pieces.of(sound)) send(Msg.AskNote(line.ref, piece))
    }

    /** Tell the host this player is going for good. */
    fun leave() = send(Msg.Leave)

    // ------------------------------------------------------- the host

    override fun onConnected() {
        connected = true
        synced = false
        askedAt = -1
        hello()
        listener?.onChanged()
    }

    override fun onDisconnected() {
        connected = false
        synced = false
        links = emptyMap()
        listener?.onChanged()
    }

    override fun onMessage(frame: ByteArray) {
        if (refusal != null || diceAlarm != null) return
        when (val msg = Protocol.decode(frame)) {
            is Msg.Full -> onFull(msg)
            is Msg.Happened -> onHappened(msg)
            is Msg.Table -> if (synced && sensible(msg.table)) table = msg.table
            is Msg.Links -> links = msg.links.filterKeys { it in 0 until SEATS }.mapValues { it.value.take(40) }
            is Msg.Said -> if (synced) hear(msg.line)
            is Msg.Note -> if (synced) onNote(msg)
            is Msg.Reacted -> {
                val shown = Emoji.read(msg.face, if (emoji) msg.emoji else "")
                if (shown == null || !seated(msg.seat)) refused++ else listener?.onReacted(msg.seat, shown)
            }
            is Msg.Refused -> {
                refusal = msg.why
                transport.close()
            }
            else -> refused++
        }
        listener?.onChanged()
    }

    private fun hello() {
        val s = state
        send(Msg.Hello(rulesVersion, myName, matchId, s?.seq ?: 0, s?.hash() ?: 0L, voice, emoji))
    }

    private fun onFull(msg: Msg.Full) {
        if (msg.v != rulesVersion) {
            refusal = Refusal.VERSION
            transport.close()
            return
        }
        val theirs = msg.state?.toState()
        val sound = sensible(msg.table) &&
            (msg.state == null || (theirs != null && theirs.hash() == msg.hash && theirs.matchId == msg.matchId && hasSeat(theirs, msg.you)))
        if (!sound) {
            refused++
            return
        }
        val mine = state
        if (msg.matchId == matchId && theirs != null) {
            seat = msg.you
            ownHalfMisused(theirs)?.let { return alarm(it) }
            // Behind is normal after a drop. Different, or ahead of the host, is not.
            if (mine != null && (theirs.seq < mine.seq || (theirs.seq == mine.seq && theirs.hash() != mine.hash()))) repairs++
        }
        matchId = msg.matchId
        seat = msg.you
        table = msg.table
        state = theirs
        synced = true
        admitted = true
        hostVoice = msg.voice
        hostEmoji = msg.emoji
        askedAt = -1
        sentCommit = 0
        sentNonce = 0
        sentReveal = 0
        save()
        // A request for another game may have been lost with the old connection.
        if (wantsAgain && seat !in table.again) send(Msg.AskAgain(wantsAgainGame))
        catchUp(msg.chat)
        advance()
    }

    // ------------------------------------------------------------ talking

    private fun seated(seat: Int): Boolean = seat in 0 until SEATS && state?.inGame?.get(seat) == true

    private fun fine(line: ChatLine): Boolean = seated(line.seat) && Chat.clean(line.text) == line.text && line.note in 0..VoiceNote.LONGEST_MS

    private fun onNote(msg: Msg.Note) {
        if (!voice || !seated(msg.seat) || !pieces.take(msg.piece)) {
            refused++
            return
        }
        val sound = pieces.whole ?: return
        if (VoiceNote.lengthMs(sound) == null) {
            refused++
            return
        }
        // Its line comes next. Only one at a time may be here without.
        tidy()
        sounds[msg.seat to msg.ref] = sound
    }

    /** Let go of the sound of whatever is no longer in the chat. */
    private fun tidy() {
        val kept = chat.mapTo(HashSet()) { it.seat to it.ref }
        sounds.keys.retainAll(kept)
    }

    private fun hear(line: ChatLine) {
        if (!fine(line)) {
            refused++
            return
        }
        if (lines.any { it.seat == line.seat && it.ref == line.ref }) return
        unheard.removeAll { it.ref == line.ref && line.seat == seat }
        lines = (lines + line).takeLast(Chat.KEEP)
        tidy()
        listener?.onSaid(line)
    }

    /** Take the host's record of what was said, and send again whatever is not in it. */
    private fun catchUp(record: List<ChatLine>) {
        val before = lines.mapTo(HashSet()) { it.seat to it.ref }
        lines = record.takeLast(Chat.KEEP).filter(::fine)
        unheard.removeAll { mine -> lines.any { it.seat == seat && it.ref == mine.ref } }
        for (line in unheard) ask(line)
        tidy()
        // Just started, this phone cannot tell what its player has already read.
        if (caughtUp) lines.filter { it.seat to it.ref !in before }.forEach { listener?.onSaid(it) }
        caughtUp = true
    }

    private fun hasSeat(s: GameState, you: Int): Boolean = you in 1 until SEATS && s.inGame[you] && !s.left[you]

    private fun onHappened(msg: Msg.Happened) {
        val s = state
        if (!synced || s == null || msg.seq <= s.seq) return
        if (msg.seq != s.seq + 1) return resync()

        diceBroken(s, msg.event)?.let { return alarm(it) }
        val outcome = Rules.apply(s, msg.event)
        if (outcome == null) {
            refused++
            return resync()
        }
        ownHalfMisused(outcome.state)?.let { return alarm(it) }
        if (outcome.state.hash() != msg.hash) {
            repairs++
            return resync()
        }

        state = outcome.state
        askedAt = -1
        if (msg.event is Event.NewGame) table = TableDto(table.players)
        save()
        listener?.onEffects(outcome.effects, outcome.state)
        advance()
    }

    /** Ask for everything again. Until it comes, events are not applied. */
    private fun resync() {
        synced = false
        hello()
    }

    // ---------------------------------------------------- checking the dice

    /** What is wrong with a dice event, if it breaks the promise the dice rest on. */
    private fun diceBroken(s: GameState, e: Event): String? {
        val inFlight = s.phase == Phase.NONCE || s.phase == Phase.REVEAL
        return when {
            e is Event.Commit && inFlight && e.roll == s.roll -> "A roll was started twice."
            e is Event.Witness && s.witness == seat -> "The host replaced this phone as witness while it was connected."
            e is Event.Reveal && s.phase == Phase.REVEAL && e.roll == s.roll && !FairDice.opens(s.commit, e.secret) ->
                "The roll was changed after both halves were fixed."
            else -> null
        }
    }

    /** What is wrong with [s] judged by the halves this phone made itself. */
    private fun ownHalfMisused(s: GameState): String? {
        if (s.commit.isEmpty()) return null
        val secret = keeper.half(HalfKind.SECRET)
        if (secret != null && secret.matchId == s.matchId && secret.roll == s.roll && secret.commit != s.commit) {
            return "This phone's half of the roll was swapped for another."
        }
        val nonce = keeper.half(HalfKind.NONCE)
        if (nonce != null && nonce.matchId == s.matchId && nonce.roll == s.roll && s.witness == seat) {
            if (nonce.commit != s.commit) return "The host started a roll again after seeing this phone's half."
            if (s.nonce.isNotEmpty() && s.nonce != nonce.half) return "This phone's half of the roll was swapped for another."
        }
        return null
    }

    private fun alarm(what: String) {
        diceFailures++
        diceAlarm = what
        save()
        // Off the table altogether, so the others see an empty chair and not a silent player.
        transport.close()
    }

    /** Send whatever the roll in flight is waiting for from this phone. */
    private fun advance() {
        val s = state ?: return
        if (s.phase == Phase.NONCE && s.witness == seat && sentNonce != s.roll) {
            val kept = keeper.half(HalfKind.NONCE)?.takeIf { it.matchId == matchId && it.roll == s.roll }
            val half = kept ?: Half(matchId, s.roll, s.commit, Halves.fresh()).also { keeper.keep(HalfKind.NONCE, it) }
            sentNonce = s.roll
            send(Msg.AskNonce(s.roll, half.half))
        }
        val mine = keeper.half(HalfKind.SECRET)?.takeIf { it.matchId == matchId }
        if (s.toMove != seat || mine == null) return
        if (s.phase == Phase.REVEAL && mine.roll == s.roll && sentReveal != s.roll) {
            sentReveal = s.roll
            send(Msg.AskReveal(s.roll, forgery?.invoke(s.nonce, matchId, s.roll) ?: mine.half))
        }
        // This roll had begun here and the host never heard. It is still the same roll.
        if (s.phase == Phase.ROLL && mine.roll == s.roll + 1 && sentCommit != mine.roll) {
            askedAt = s.seq
            sendCommit(mine.roll)
        }
    }

    private fun sendCommit(roll: Int) {
        val kept = keeper.half(HalfKind.SECRET)?.takeIf { it.matchId == matchId && it.roll == roll }
        val mine = kept ?: Halves.fresh().let { Half(matchId, roll, FairDice.commitTo(it), it) }
        if (kept == null) keeper.keep(HalfKind.SECRET, mine)
        sentCommit = roll
        send(Msg.AskCommit(roll, mine.commit))
    }

    private fun sensible(t: TableDto): Boolean =
        t.players.size in 1..SEATS && t.players.all { it.seat in NOBODY until SEATS && it.name == Names.clean(it.name) } &&
            t.suspect in NOBODY until SEATS

    private fun save() {
        val known = table.players.map { SavedPlayer(it.seat, if (it.seat == SEAT_HOST) "host" else "", it.name) }
        keeper.save(SavedTable(matchId, seat, known, state?.toDto(), diceFailures, diceAlarm))
    }

    private fun send(msg: Msg) = transport.send(Protocol.encode(msg))
}

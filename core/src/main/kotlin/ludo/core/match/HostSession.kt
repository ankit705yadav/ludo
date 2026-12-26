package ludo.core.match

import ludo.core.dice.FairDice
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.Emoji
import ludo.core.net.HubTransport
import ludo.core.net.Msg
import ludo.core.net.Names
import ludo.core.net.Pace
import ludo.core.net.Pieces
import ludo.core.net.PlayerDto
import ludo.core.net.Protocol
import ludo.core.net.Refusal
import ludo.core.net.TableDto
import ludo.core.net.VoiceNote
import ludo.core.net.toDto
import ludo.core.net.toState
import ludo.core.rules.Event
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.RULES_VERSION
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import kotlin.random.Random

/**
 * The host's phone, which is the hub. It decides who sits down, puts every
 * event in order, and tells everyone what happened. It has no say in the dice
 * beyond its own half: see [FairDice].
 */
class HostSession(
    private val hub: HubTransport,
    private val myId: String,
    myName: String,
    matchId: Long,
    saved: SavedTable?,
    private val keeper: Keeper,
    /** Only ever different in a test. */
    private val rulesVersion: Int = RULES_VERSION,
    private val forgery: Forgery? = null,
    /** Only ever false in a test: an app from before voice notes. */
    private val voice: Boolean = true,
    /** Only ever false in a test: an app from before 0.8.0. */
    private val emoji: Boolean = true,
    private val clock: () -> Long = System::nanoTime,
) : TableSession(), HubTransport.Listener {

    private inner class Member(val id: String, var name: String, var seat: Int, var here: Boolean, var link: String? = null) {
        // Their own phone holds them to half of this. What it let through can
        // still arrive in a bunch, and only a changed app sends more.
        val pace = Pace(Chat.MOST * 2, Chat.WINDOW_NANOS, clock)
        val notePace = Pace(VoiceNote.MOST * 2, VoiceNote.WINDOW_NANOS, clock)

        /** Their app can play voice notes. */
        var voice = false

        /** Their app can show any emoji. */
        var emoji = false
        val pieces = Pieces()
    }

    val matchId: Long = saved?.matchId ?: matchId
    private val members = ArrayList<Member>()
    private val asked = LinkedHashSet<Int>()
    private val lines = ArrayList<ChatLine>()
    private val sounds = HashMap<Pair<Int, Int>, ByteArray>()
    private val myPace = Pace(Chat.MOST, Chat.WINDOW_NANOS, clock)
    private val myNotePace = Pace(VoiceNote.MOST, VoiceNote.WINDOW_NANOS, clock)
    private var closed = false

    /** The seat whose phone broke the dice rules. Nothing moves until it is removed. */
    var suspect = NOBODY
        private set

    /** Someone was turned away because their app plays by different rules. */
    var versionClash: String? = null
        private set

    init {
        val old = saved?.players.orEmpty()
        if (old.isEmpty()) {
            members += Member(myId, Names.clean(myName), NOBODY, here = true)
        } else {
            old.mapTo(members) { Member(it.id, it.name, it.seat, here = it.id == myId) }
        }
        state = saved?.state?.toState()
        diceFailures = saved?.diceFailures ?: 0
        hub.listener = this
        save()
        // A roll may have been waiting for this phone when it was closed.
        advance()
    }

    override val mySeat: Int get() = if (state == null) NOBODY else SEAT_HOST

    override val players: List<Player> get() = members.map { Player(it.seat, it.name, it.here, it.link) }

    override val again: Set<Int> get() = asked

    val canStart: Boolean get() = state == null && members.count { it.here } >= 2

    /** Seat everyone who is here and begin. Whoever is away right now is left out. */
    fun start(): Boolean {
        if (!canStart) return false
        members.removeAll { !it.here }
        val seats = Rules.seatsFor(members.size)
        members.forEachIndexed { i, m -> m.seat = seats[i] }
        state = Rules.newMatch(matchId, seats)
        versionClash = null
        save()
        for (m in guests()) sendFull(m)
        listener?.onChanged()
        return true
    }

    override fun canRoll(): Boolean {
        val s = state ?: return false
        return s.phase == Phase.ROLL && s.toMove == SEAT_HOST && suspect == NOBODY && findWitness() != null
    }

    override fun roll(): Boolean {
        if (!canRoll()) return false
        val s = state!!
        val roll = s.roll + 1
        val kept = keeper.half(HalfKind.SECRET)?.takeIf { it.matchId == matchId && it.roll == roll }
        val mine = kept ?: Halves.fresh().let { Half(matchId, roll, FairDice.commitTo(it), it) }
        if (kept == null) keeper.keep(HalfKind.SECRET, mine)
        return happen(Event.Commit(SEAT_HOST, roll, mine.commit, findWitness()!!))
    }

    override fun canMove(): Boolean =
        state?.let { it.phase == Phase.MOVE && it.toMove == SEAT_HOST } == true && suspect == NOBODY

    override fun move(token: Int): Boolean = canMove() && happen(Event.Move(SEAT_HOST, token))

    override fun askAgain() {
        if (state?.isOver != true) return
        asked += SEAT_HOST
        againIfAgreed()
    }

    override val chat: List<ChatLine> get() = lines

    override fun canTalk(): Boolean = state != null && !closed

    override fun say(text: String): Boolean {
        val clean = Chat.clean(text)
        if (clean == null || !canTalk() || !myPace.take()) return false
        spread(ChatLine(SEAT_HOST, Random.nextInt(), clean))
        listener?.onChanged()
        return true
    }

    override fun react(emoji: String): Boolean {
        if (!Emoji.isOne(emoji) || !canTalk() || !myPace.take()) return false
        spread(SEAT_HOST, emoji)
        return true
    }

    override fun canSpeak(): Boolean = canTalk() && voice

    override fun speak(sound: ByteArray): Boolean {
        val ms = VoiceNote.lengthMs(sound)
        if (ms == null || !canSpeak() || !myNotePace.take()) return false
        spread(ChatLine(SEAT_HOST, Random.nextInt(), VoiceNote.label(ms), ms), sound)
        listener?.onChanged()
        return true
    }

    override fun soundOf(line: ChatLine): ByteArray? = sounds[line.seat to line.ref]

    /** True for a player the host may remove: one who is away, or one whose dice failed. */
    fun canRemove(seat: Int): Boolean {
        val s = state ?: return false
        if (seat == SEAT_HOST || seat !in 0 until SEATS || !s.inGame[seat] || s.left[seat]) return false
        return seat == suspect || !isHere(seat)
    }

    fun remove(seat: Int): Boolean {
        if (!canRemove(seat)) return false
        val m = members.first { it.seat == seat }
        if (m.here) sendTo(m, Msg.Refused(Refusal.REMOVED))
        depart(m)
        return true
    }

    /** End the game for everyone. */
    fun closeTable() {
        if (closed) return
        closed = true
        for (m in guests()) sendTo(m, Msg.Refused(Refusal.HOST_LEFT))
    }

    /** What the transport says about each line, by peer ID, for the connection details. */
    fun setLinks(paths: Map<String, String>) {
        var changed = false
        for (m in guests()) {
            val now = if (m.here) paths[m.id] else null
            if (m.link != now) changed = true
            m.link = now
        }
        if (!changed || state == null) return
        val msg = Msg.Links(guests().mapNotNull { m -> m.link?.let { m.seat to it } }.toMap())
        for (m in guests()) sendTo(m, msg)
    }

    // ------------------------------------------------------- the guests

    override fun onConnected(peer: String) {
        // Nothing is said until they have introduced themselves.
    }

    override fun onDisconnected(peer: String) {
        val m = member(peer) ?: return
        if (!m.here) return
        m.here = false
        m.link = null
        tellTable()
        advance()
        listener?.onChanged()
    }

    override fun onMessage(peer: String, frame: ByteArray) {
        if (closed) return
        val msg = Protocol.decode(frame)
        if (msg is Msg.Hello) {
            onHello(peer, msg)
            return
        }
        val m = member(peer)?.takeIf { it.here }
        if (msg == null || m == null) {
            refused++
            return
        }
        when (msg) {
            is Msg.AskCommit -> onCommit(m, msg)
            is Msg.AskNonce -> onNonce(m, msg)
            is Msg.AskReveal -> onReveal(m, msg)
            is Msg.AskMove -> onMove(m, msg)
            is Msg.AskAgain -> {
                val s = state
                if (s != null && s.isOver && msg.game == s.game && s.inGame[m.seat] && !s.left[m.seat]) {
                    asked += m.seat
                    againIfAgreed()
                }
            }
            is Msg.AskSay -> onSay(m, msg)
            is Msg.AskReact -> {
                val shown = Emoji.read(msg.face, if (emoji) msg.emoji else "")
                if (shown == null || state == null) refused++ else if (m.pace.take()) spread(m.seat, shown)
            }
            is Msg.AskNote -> if (voice) onNote(m, msg) else refused++
            is Msg.AskFetch -> {
                // It may have been too long ago, and nothing depends on it.
                val sound = sounds[msg.seat to msg.ref]
                if (sound != null && m.pace.take()) sendSound(m, msg.seat, msg.ref, sound)
            }
            Msg.Leave -> depart(m)
            else -> refused++
        }
        listener?.onChanged()
    }

    private fun onHello(peer: String, msg: Msg.Hello) {
        val name = Names.clean(msg.name)
        val known = member(peer)
        val s = state
        val why = when {
            peer == myId -> Refusal.FULL
            msg.v != rulesVersion -> {
                versionClash = known?.name ?: name
                Refusal.VERSION
            }
            s == null -> if (known == null && !makeRoom()) Refusal.FULL else null
            known == null -> Refusal.STARTED
            s.left[known.seat] -> Refusal.REMOVED
            else -> null
        }
        if (why != null) {
            hub.send(peer, Protocol.encode(Msg.Refused(why)))
            hub.drop(peer)
            listener?.onChanged()
            return
        }
        val m = known ?: Member(peer, name, NOBODY, here = false).also { members += it }
        m.name = name
        m.here = true
        m.voice = msg.voice
        m.emoji = msg.emoji
        if (s != null && msg.matchId == matchId && msg.seq == s.seq && msg.hash != s.hash()) repairs++
        save()
        sendFull(m)
        tellTable(except = m)
        advance()
        listener?.onChanged()
    }

    /** In the lobby a new arrival may take the chair of someone who wandered off. */
    private fun makeRoom(): Boolean {
        if (members.size < SEATS) return true
        val gone = members.firstOrNull { !it.here } ?: return false
        members.remove(gone)
        return true
    }

    private fun onCommit(m: Member, msg: Msg.AskCommit) {
        val s = state
        if (s == null || m.seat == suspect) {
            refused++
            return
        }
        if (msg.roll == s.roll && s.toMove == m.seat && (s.phase == Phase.NONCE || s.phase == Phase.REVEAL)) {
            // The same one again is only an echo from before a drop.
            if (msg.commit != s.commit) accuse(m, "${m.name}'s phone tried to start the same roll twice.")
            return
        }
        if (suspect != NOBODY || !happen(Event.Commit(m.seat, msg.roll, msg.commit, SEAT_HOST))) refused++
    }

    private fun onNonce(m: Member, msg: Msg.AskNonce) {
        val s = state
        if (s == null || s.witness != m.seat || !happen(Event.Nonce(msg.roll, msg.nonce))) refused++
    }

    private fun onReveal(m: Member, msg: Msg.AskReveal) {
        val s = state
        if (s == null || s.toMove != m.seat || s.phase != Phase.REVEAL || msg.roll != s.roll || m.seat == suspect) {
            refused++
            return
        }
        if (!FairDice.opens(s.commit, msg.secret)) {
            accuse(m, "${m.name}'s phone changed its half of the roll after seeing the other half.")
            return
        }
        happen(Event.Reveal(msg.roll, msg.secret))
    }

    private fun onMove(m: Member, msg: Msg.AskMove) {
        val s = state
        // Chosen while something else was on its way to them: they will see it and choose again.
        if (s != null && msg.seq < s.seq) return
        if (s == null || msg.seq != s.seq || suspect != NOBODY || !happen(Event.Move(m.seat, msg.token))) refused++
    }

    private fun onSay(m: Member, msg: Msg.AskSay) {
        if (state == null || Chat.clean(msg.text) != msg.text) {
            refused++
            return
        }
        // Sent again because the first answer was lost with the connection.
        if (lines.any { it.seat == m.seat && it.ref == msg.ref }) return
        if (m.pace.take()) spread(ChatLine(m.seat, msg.ref, msg.text))
    }

    private fun onNote(m: Member, msg: Msg.AskNote) {
        if (state == null || !m.pieces.take(msg.piece)) {
            refused++
            return
        }
        val sound = m.pieces.whole ?: return
        val ms = VoiceNote.lengthMs(sound)
        if (ms == null) {
            refused++
            return
        }
        if (lines.any { it.seat == m.seat && it.ref == msg.ref }) return
        if (m.notePace.take()) spread(ChatLine(m.seat, msg.ref, VoiceNote.label(ms), ms), sound)
    }

    private fun sendSound(m: Member, seat: Int, ref: Int, sound: ByteArray) {
        for (piece in Pieces.of(sound)) sendTo(m, Msg.Note(seat, ref, piece))
    }

    private fun spread(line: ChatLine, sound: ByteArray? = null) {
        lines += line
        if (lines.size > Chat.KEEP) lines.removeAt(0).let { sounds.remove(it.seat to it.ref) }
        if (sound != null) {
            sounds[line.seat to line.ref] = sound
            // Whoever spoke has it already, and an older app could do nothing with it.
            for (m in guests()) if (m.voice && m.seat != line.seat) sendSound(m, line.seat, line.ref, sound)
        }
        tell(Msg.Said(line))
        listener?.onSaid(line)
    }

    private fun spread(seat: Int, emoji: String) {
        val old = Emoji.OLD.indexOf(emoji)
        val msg = Msg.Reacted(seat, old, emoji)
        // An older app would show nothing for one it does not know, so there it is something said.
        val words = Msg.Said(ChatLine(seat, Random.nextInt(), emoji))
        for (m in guests()) sendTo(m, if (m.emoji || old >= 0) msg else words)
        listener?.onReacted(seat, emoji)
    }

    private fun accuse(m: Member, what: String) {
        suspect = m.seat
        diceFailures++
        diceAlarm = what
        save()
        tellTable()
    }

    /** They tapped Leave, or the host removed them. */
    private fun depart(m: Member) {
        m.here = false
        m.link = null
        if (state == null) {
            members.remove(m)
        } else {
            if (suspect == m.seat) {
                suspect = NOBODY
                diceAlarm = null
            }
            asked -= m.seat
            happen(Event.Retire(m.seat))
        }
        hub.drop(m.id)
        save()
        tellTable()
        againIfAgreed()
        listener?.onChanged()
    }

    private fun againIfAgreed() {
        val s = state
        if (s != null && s.isOver && asked.isNotEmpty()) {
            val seated = (0 until SEATS).filter { s.inGame[it] && !s.left[it] }
            if (seated.size >= 2 && asked.containsAll(seated)) {
                asked.clear()
                happen(Event.NewGame)
            }
        }
        tellTable()
        listener?.onChanged()
    }

    // -------------------------------------------------------- the game

    /** Apply an event, put it on disk, and only then tell everyone. */
    private fun happen(event: Event): Boolean {
        if (!applyAndTell(event)) return false
        advance()
        listener?.onChanged()
        return true
    }

    private fun applyAndTell(event: Event): Boolean {
        val outcome = Rules.apply(state ?: return false, event) ?: return false
        state = outcome.state
        save()
        tell(Msg.Happened(outcome.state.seq, event, outcome.state.hash()))
        listener?.onEffects(outcome.effects, outcome.state)
        return true
    }

    /** Do whatever the roll in flight is waiting for from this phone. */
    private fun advance() {
        while (!closed) {
            val s = state ?: return
            val next = when {
                s.phase == Phase.NONCE && s.witness == SEAT_HOST -> Event.Nonce(s.roll, myNonce(s.roll, s.commit))
                s.phase == Phase.NONCE && !isHere(s.witness) -> Event.Witness(s.roll, findWitness() ?: return)
                s.phase == Phase.REVEAL && s.toMove == SEAT_HOST -> {
                    val mine = keeper.half(HalfKind.SECRET)?.takeIf { it.matchId == matchId && it.roll == s.roll } ?: return
                    if (forgery != null) {
                        val forged = Event.Reveal(s.roll, forgery.invoke(s.nonce, matchId, s.roll))
                        tell(Msg.Happened(s.seq + 1, forged, 0L))
                        return
                    }
                    Event.Reveal(s.roll, mine.half)
                }
                else -> return
            }
            if (!applyAndTell(next)) return
        }
    }

    private fun myNonce(roll: Int, commit: String): String {
        keeper.half(HalfKind.NONCE)?.takeIf { it.matchId == matchId && it.roll == roll && it.commit == commit }?.let { return it.half }
        val fresh = Halves.fresh()
        keeper.keep(HalfKind.NONCE, Half(matchId, roll, commit, fresh))
        return fresh
    }

    private fun findWitness(): Int? {
        val s = state ?: return null
        return (1 until SEATS).firstOrNull { Rules.mayWitness(s, SEAT_HOST, it) && isHere(it) }
    }

    // --------------------------------------------------------- telling

    private fun member(id: String): Member? = members.firstOrNull { it.id == id && id != myId }

    private fun guests(): List<Member> = members.filter { it.id != myId }

    private fun table() = TableDto(members.map { PlayerDto(it.seat, it.name, it.here) }, asked.toList(), suspect)

    private fun sendTo(m: Member, msg: Msg) {
        if (m.here) hub.send(m.id, Protocol.encode(msg))
    }

    private fun tell(msg: Msg) {
        val frame = Protocol.encode(msg)
        for (m in guests()) if (m.here) hub.send(m.id, frame)
    }

    private fun tellTable(except: Member? = null) {
        val msg = Msg.Table(table())
        for (m in guests()) if (m !== except) sendTo(m, msg)
    }

    private fun sendFull(m: Member) {
        val s = state
        sendTo(m, Msg.Full(rulesVersion, matchId, m.seat, table(), s?.toDto(), s?.hash() ?: 0L, lines.toList(), voice, emoji))
    }

    private fun save() {
        keeper.save(
            SavedTable(matchId, mySeat, members.map { SavedPlayer(it.seat, it.id, it.name) }, state?.toDto(), diceFailures),
        )
    }
}

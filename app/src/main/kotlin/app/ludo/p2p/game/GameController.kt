package app.ludo.p2p.game

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ludo.p2p.audio.Sfx
import app.ludo.p2p.audio.Sound
import app.ludo.p2p.data.IdentityStore
import app.ludo.p2p.data.MatchStore
import app.ludo.p2p.data.Mode
import app.ludo.p2p.data.SavedMatch
import ludo.core.match.Bot
import ludo.core.match.GuestSession
import ludo.core.match.HostSession
import ludo.core.match.LocalSession
import ludo.core.match.Rng
import ludo.core.match.TableSession
import ludo.core.net.ChatLine
import ludo.core.net.Face
import ludo.core.rules.Effect
import ludo.core.rules.GameState
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.net.IrohGuestTransport
import ludo.net.IrohHubTransport
import ludo.net.IrohTransport
import java.security.SecureRandom
import kotlin.random.Random

/**
 * The program takes this device's turns, for the automatic table check: until
 * the match has seen [stopAt] events. A host starts by itself once [players]
 * are seated.
 */
class TestScript(val stopAt: Int, val players: Int, seed: Long) {
    val rng = Rng(seed)
}

/** Things worth a touch of the vibrator, each unlike the others. */
enum class Feel { LANDED, CAPTURED, HOME, TURN }

/** Something a player said, or a [face] they pulled, shown over their corner for [left] more nanoseconds. */
class Bubble(val text: String, val face: Face?, var left: Long)

/** The colours are who the players are when they share a phone. */
val COLOUR_NAMES = listOf("Red", "Green", "Yellow", "Blue")

/**
 * Everything one match needs on this device: the session, its connection,
 * storage, sound, and the [stage] that shows it. The screen reads from here
 * and calls back into it; nothing here draws.
 *
 * Main thread only.
 */
class GameController(
    context: Context,
    val mode: Mode,
    private val store: MatchStore,
    identity: IdentityStore,
    resumed: SavedMatch?,
    invite: String?,
    localPlayers: Int = 4,
    /** Set only by the automatic checks, in debug builds. */
    var test: TestScript? = null,
    /** Write sequence numbers and hashes to the log, for the automatic checks. */
    private val report: Boolean = false,
    /** A table made elsewhere, to be photographed. Debug builds only: see Showcase. */
    shown: TableSession? = null,
) : TableSession.Listener {

    private val app = context.applicationContext
    private val sfx = Sfx(app)
    private val keeper = store.MatchKeeper(mode, invite)
    private val log: (String) -> Unit = { Log.d(TAG, it) }
    private val name = identity.name ?: "Player"

    val hub: IrohHubTransport? =
        if (mode == Mode.HOST && shown == null) IrohHubTransport(identity.secretKey, app.mainExecutor, log) else null
    private val line: IrohGuestTransport? =
        if (mode == Mode.GUEST && shown == null) IrohGuestTransport(identity.secretKey, requireNotNull(invite), app.mainExecutor, log) else null
    val transport: IrohTransport? = hub ?: line

    val host: HostSession? = shown as? HostSession ?: hub?.let {
        HostSession(it, identity.endpointId, name, Random.nextLong(1, Long.MAX_VALUE), resumed?.table, keeper)
    }
    val guest: GuestSession? = shown as? GuestSession ?: line?.let { GuestSession(it, name, resumed?.table, keeper) }

    val session: TableSession = shown ?: host ?: guest ?: run {
        val random = SecureRandom()
        val die = { 1 + random.nextInt(6) }
        if (resumed != null) {
            LocalSession(resumed.table, COLOUR_NAMES, keeper, die)
        } else {
            LocalSession(Rules.newMatch(Random.nextLong(1, Long.MAX_VALUE), Rules.seatsFor(localPlayers)), COLOUR_NAMES, keeper, die)
        }
    }

    val stage = Stage { sound, rate ->
        if (foreground) {
            sfx.play(sound, rate = rate)
            when (sound) {
                Sound.SETTLE -> feel(Feel.LANDED)
                Sound.SNAP -> feel(Feel.CAPTURED)
                Sound.PETAL -> feel(Feel.HOME)
                else -> {}
            }
        }
    }

    /** Something to be felt in the hand, with a number so that the same thing twice is felt twice. */
    var touch by mutableStateOf<Pair<Int, Feel>?>(null)
        private set

    private fun feel(what: Feel) {
        touch = ((touch?.first ?: 0) + 1) to what
    }

    /** The cloth has been unrolled for this match. One that is being picked up again is already lying there. */
    var laid by mutableStateOf(resumed != null || shown != null)

    /** What moves around the pieces, for the eye alone. */
    val scene = Scene(stage) { sound, volume ->
        if (foreground) {
            sfx.play(sound, volume)
            if (sound == Sound.SETTLE) feel(Feel.LANDED)
        }
    }

    /** Changes every frame something on the board needs redrawing, and only then. */
    var tick by mutableLongStateOf(0L)
        private set

    /** Changes whenever the text around the board may need to. */
    var revision by mutableIntStateOf(0)
        private set

    /** Trying to connect for long enough that the player should be told why. */
    var stalled = false
        private set

    /** Lines said by others since the chat was last open. */
    var unread = 0
        private set
    private var chatIsOpen = false
    private val bubbles = arrayOfNulls<Bubble>(SEATS)
    private var poppedAt = 0L

    private var stagedSeq = -1
    private var wasIdle = true
    private var shownNote: Effect? = null
    private var shownSeat = -1
    private var buzzedFor = -1
    private var idleNanos = 0L
    private var offlineNanos = 0L
    private var linksNanos = 0L
    private var foreground = false
    private var online = false
    private var closed = false
    private var leftAt = 0L
    private var saidTicket: String? = null
    private var saidStatus: String? = null
    private var saidSynced = false
    private var saidEnd = false
    private val handler = Handler(Looper.getMainLooper())

    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            transport?.networkChanged()
        }

        override fun onLost(network: Network) {
            transport?.networkChanged()
        }
    }

    init {
        session.listener = this
        onChanged()
    }

    /** The seat drawn at the bottom left. */
    val viewSeat: Int get() = session.mySeat?.coerceAtLeast(0) ?: 0

    fun foreground() {
        if (closed || foreground) return
        foreground = true
        stage.calm = Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        handler.removeCallbacks(letGo)
        // Asleep for longer than the grace period: the timer that should have
        // let go never ran, and the connection has gone stale. Start clean.
        val away = SystemClock.elapsedRealtime() - leftAt
        if (online && leftAt != 0L && away > GRACE_MS) letGo.run()
        if (transport != null && !online && !isFinished) {
            online = true
            transport.connect()
            try {
                connectivity?.registerDefaultNetworkCallback(networkCallback)
            } catch (_: RuntimeException) {
                // Too many callbacks registered; iroh still notices most changes itself.
            }
        }
        offlineNanos = 0L
        stalled = false
        revision++
    }

    /**
     * The app left the screen. Android stops serving an app's sockets once it
     * has been in the background for a while, so the connection is closed
     * properly and reopened on return. A glance at another app is not worth
     * that: reconnecting costs several seconds, so for a short while the
     * connection is simply left open.
     */
    fun background() {
        if (!foreground) return
        foreground = false
        leftAt = SystemClock.elapsedRealtime()
        if (online) handler.postDelayed(letGo, GRACE_MS)
    }

    private val letGo = Runnable {
        if (!online) return@Runnable
        online = false
        transport?.pause()
        stopWatching()
    }

    private fun stopWatching() {
        try {
            connectivity?.unregisterNetworkCallback(networkCallback)
        } catch (_: RuntimeException) {
            // Was never registered.
        }
    }

    /** Nothing more can happen in this match on this phone. */
    private val isFinished: Boolean get() = guest?.let { it.refusal != null || it.diceAlarm != null } ?: false

    fun retry() {
        offlineNanos = 0L
        stalled = false
        if (online) transport?.connect()
        revision++
    }

    /** The player is going for good, and the others are told. */
    fun leave() {
        guest?.leave()
        host?.closeTable()
        close()
    }

    /** Put everything away without a word, as when the process ends. */
    fun close() {
        if (closed) return
        closed = true
        foreground = false
        handler.removeCallbacks(letGo)
        if (online) stopWatching()
        online = false
        session.listener = null
        keeper.stop()
        transport?.close()
        sfx.release()
    }

    // --------------------------------------------------------- talking

    fun bubble(seat: Int): Bubble? = bubbles[seat]

    fun chatOpen(open: Boolean) {
        chatIsOpen = open
        unread = 0
        revision++
    }

    override fun onSaid(line: ChatLine) {
        // What is read in the chat need not be said again over the cloth.
        if (!chatIsOpen) bubbles[line.seat] = Bubble(line.text, null, WORDS_NANOS)
        if (line.seat != session.mySeat) {
            if (!chatIsOpen) unread++
            pop(Sound.TALK)
        }
        if (report) Log.i(TEST_TAG, "said seat=${line.seat} text=${line.text}")
        revision++
    }

    override fun onReacted(seat: Int, face: Face) {
        bubbles[seat] = Bubble("", face, FACE_NANOS)
        if (seat != session.mySeat) pop(Sound.FACE)
        if (report) Log.i(TEST_TAG, "reacted seat=$seat face=$face")
        revision++
    }

    /** Once, however many lines arrive together after being away. */
    private fun pop(sound: Sound) {
        val now = SystemClock.elapsedRealtime()
        if (foreground && now - poppedAt > 200) sfx.play(sound)
        poppedAt = now
    }

    /** A sound that belongs to the screen and not to the match. */
    fun hear(sound: Sound) {
        if (foreground) sfx.play(sound)
    }

    private fun ageBubbles(elapsed: Long) {
        for (i in bubbles.indices) {
            val b = bubbles[i] ?: continue
            b.left -= elapsed
            if (b.left > 0) continue
            bubbles[i] = null
            revision++
        }
    }

    // --------------------------------------------------------- playing

    /** The seat the die is in front of: whoever's roll is being shown, or whoever is next. */
    val dieHolder: Int
        get() {
            val s = session.state ?: return NOBODY
            val shown = stage.dieSeat
            return if (stage.isIdle && !stage.tumbling || shown == NOBODY) s.toMove else shown
        }

    /** Whoever took first place in this game, or NOBODY. */
    private val winner: Int get() = session.state?.place?.indexOf(1) ?: NOBODY

    /** Whether a seat is on the near side of the phone, where [viewSeat] sits. */
    fun isNear(seat: Int): Boolean = seat == NOBODY || (seat - viewSeat + SEATS) % SEATS in listOf(0, 3)

    fun canRollNow(): Boolean = stage.isIdle && !stage.tumbling && session.canRoll()

    fun canMoveNow(): Boolean = stage.isIdle && session.canMove()

    fun movable(): List<Int> = if (canMoveNow()) Rules.movable(session.state!!) else emptyList()

    fun roll() {
        if (!canRollNow()) return
        stage.startTumbling(session.state!!.toMove)
        if (!session.roll()) stage.stopTumbling()
        tick++
    }

    fun move(token: Int) {
        if (canMoveNow()) session.move(token)
    }

    /** Called once per drawn frame with the time since the last one. */
    fun onFrame(elapsedNanos: Long) {
        val elapsed = elapsedNanos.coerceIn(0L, MAX_FRAME_NANOS)
        val still = stage.isIdle && !stage.tumbling && !scene.isMoving
        stage.onFrame(elapsed)
        val over = stage.isIdle && session.state?.isOver == true
        val holder = if (over) NOBODY else dieHolder
        val jumped = scene.follow(elapsed, holder, isNear(holder), winner)
        ageBubbles(elapsed)
        if (!still || jumped || scene.isMoving) tick++
        if (stage.isIdle != wasIdle || stage.note !== shownNote || stage.dieSeat != shownSeat) {
            wasIdle = stage.isIdle
            shownNote = stage.note
            shownSeat = stage.dieSeat
            revision++
        }
        idleNanos = if (stage.isIdle) idleNanos + elapsed else 0L
        buzzIfMyTurn()

        // Nothing to choose: play it, after long enough to see the die.
        if (test == null && idleNanos > FORCED_PAUSE_NANOS && session.canMove()) {
            Rules.onlyMove(session.state!!)?.let { session.move(it) }
        }

        if (transport != null) {
            if (guest != null && !guest.connected || hub != null && hub.ticket.value == null) offlineNanos += elapsed
            if (!stalled && offlineNanos > STALLED_AFTER_NANOS) {
                stalled = true
                revision++
            }
            linksNanos += elapsed
            if (host != null && linksNanos > LINKS_EVERY_NANOS) {
                linksNanos = 0L
                host.setLinks(hub!!.paths.value)
                revision++
            }
        }
        reportConnection()
        autoplay()
    }

    private fun buzzIfMyTurn() {
        val s = session.state ?: return
        if (mode == Mode.LOCAL || !stage.isIdle || s.phase != Phase.ROLL || !session.isMyTurn()) return
        // Once per turn, not for every extra roll in it.
        val turn = s.seq
        if (buzzedFor < 0) {
            feel(Feel.TURN)
            hear(Sound.TURN)
        }
        buzzedFor = turn
    }

    override fun onEffects(effects: List<Effect>, state: GameState) {
        if (state.toMove != session.mySeat) buzzedFor = -1
        stagedSeq = state.seq
        stage.play(effects, state)
        reportState(state)
    }

    override fun onChanged() {
        val s = session.state
        if (s != null && s.seq != stagedSeq) {
            // Not reached by watching: resumed, or caught up after being away.
            stagedSeq = s.seq
            stage.jumpTo(s)
        }
        if (guest != null) {
            if (guest.connected) {
                offlineNanos = 0L
                stalled = false
            } else if (stage.tumbling && s?.phase == Phase.ROLL && stage.isIdle) {
                stage.stopTumbling()
            }
            if (guest.refusal != null) store.clear()
        }
        reportConnection()
        tick++
        revision++
    }

    // Everything below serves the automatic table check and is inert in normal
    // play: it only acts when a debug build was started with a test script.

    private fun reportConnection() {
        if (!report) return
        val ticket = hub?.ticket?.value
        if (ticket != null && ticket != saidTicket) {
            saidTicket = ticket
            Log.i(TEST_TAG, "ticket=$ticket")
        }
        val status = transport?.status?.value?.toString()?.substringBefore("(")
        if (status != saidStatus) {
            saidStatus = status
            Log.i(TEST_TAG, "status=$status")
        }
        val end = guest?.refusal?.let { "refused=$it" } ?: session.diceAlarm?.let { "dice-alarm $it" }
        if (end != null && !saidEnd) Log.i(TEST_TAG, end)
        saidEnd = end != null
        val s = session.state
        val synced = s != null && (guest == null || guest.synced)
        if (synced && !saidSynced) Log.i(TEST_TAG, "synced seq=${s.seq} hash=${s.hash()}")
        saidSynced = synced
    }

    private fun reportState(s: GameState) {
        if (!report) return
        Log.i(
            TEST_TAG,
            "state seq=${s.seq} hash=${s.hash()} game=${s.game} repairs=${session.repairs} refused=${session.refused} " +
                "dice=${session.diceFailures} over=${s.isOver}",
        )
    }

    private fun autoplay() {
        val script = test ?: return
        if (host != null && host.state == null && host.players.count { it.here } >= script.players) host.start()
        val s = session.state ?: return
        if (s.seq >= script.stopAt) return
        if (session.canRoll()) session.roll() else if (session.canMove()) session.move(Bot.pick(s, script.rng))
    }

    companion object {
        private const val TAG = "Ludo"
        const val TEST_TAG = "LUDO_TEST"

        // After a stall, carry on from where it was instead of jumping.
        private const val MAX_FRAME_NANOS = 50_000_000L
        private const val FORCED_PAUSE_NANOS = 380_000_000L
        private const val STALLED_AFTER_NANOS = 30_000_000_000L
        private const val WORDS_NANOS = 4_500_000_000L
        private const val FACE_NANOS = 2_600_000_000L
        private const val LINKS_EVERY_NANOS = 3_000_000_000L

        /** How long the connection is left open after the app leaves the screen. */
        const val GRACE_MS = 15_000L
    }
}

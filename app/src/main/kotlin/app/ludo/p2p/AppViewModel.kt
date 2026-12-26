package app.ludo.p2p

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.ludo.p2p.data.IdentityStore
import app.ludo.p2p.data.Invite
import app.ludo.p2p.data.MatchStore
import app.ludo.p2p.data.Mode
import app.ludo.p2p.data.Release
import app.ludo.p2p.data.SavedMatch
import app.ludo.p2p.data.Settings
import app.ludo.p2p.data.Update
import app.ludo.p2p.data.Updater
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.TestScript
import ludo.core.match.GuestSession
import ludo.core.match.HostSession
import ludo.net.Iroh

enum class Screen { HOME, JOIN, HOW_TO_PLAY, SETTINGS, GAME }

/**
 * Which screen is showing and the match in progress, if any. Outlives the
 * activity across configuration changes, and puts a saved match back on the
 * table when the app starts again after being killed.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val identity = IdentityStore(app)
    private val store = MatchStore(app)
    val settings = Settings(app)
    val updater = Updater(app, viewModelScope)
    private var visible = false

    var screen by mutableStateOf(Screen.HOME)
        private set

    var controller by mutableStateOf<GameController?>(null)
        private set

    var name by mutableStateOf(identity.name)
        private set

    /** What to do once the player has typed a name, or null when not asking for one. */
    var namingFor by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** An invite that was opened while another game was on the table. */
    var waitingInvite by mutableStateOf<String?>(null)
        private set

    init {
        store.load()?.let { begin(it.mode, it, it.invite) }
    }

    fun show(target: Screen) {
        screen = if (target == Screen.GAME && controller == null) Screen.HOME else target
    }

    fun createGame() = withName { begin(Mode.HOST, null, null) }

    fun passAndPlay(players: Int) = begin(Mode.LOCAL, null, null, players)

    /**
     * Join the game an invite points at. [text] may be the whole invite
     * message, the link, or the bare code. Returns a sentence for the player
     * when it cannot be used, or null when it can.
     */
    fun join(text: String): String? {
        val ticket = Invite.find(text)
            ?: return "That is not an invite. Copy the whole message your friend sent, then tap Paste invite."
        if (Iroh.hostIdOf(ticket) == identity.endpointId) {
            return "That is your own invite. Send it to the friends you want to play."
        }
        withName { begin(Mode.GUEST, null, ticket) }
        return null
    }

    fun changeName() {
        namingFor = {}
    }

    /** Null when the player backed out. */
    fun nameTyped(text: String?) {
        val next = namingFor
        namingFor = null
        if (text == null) return
        identity.name = text
        name = identity.name
        next?.invoke()
    }

    private fun withName(then: () -> Unit) {
        if (identity.name == null) namingFor = then else then()
    }

    fun leave() {
        controller?.leave()
        controller = null
        store.clear()
        screen = Screen.HOME
    }

    /** An invite link was tapped. */
    fun openInvite(text: String?) {
        val ticket = Invite.find(text) ?: return
        if (controller == null) join(ticket) else waitingInvite = ticket
    }

    fun answerWaitingInvite(accept: Boolean) {
        val ticket = waitingInvite
        waitingInvite = null
        if (accept && ticket != null) join(ticket)
    }

    fun onStart() {
        visible = true
        controller?.foreground()
        // Never while there is a game to disturb, nor under the test scripts.
        if (controller == null && !TESTING) updater.onStart()
    }

    fun onStop() {
        visible = false
        controller?.background()
    }

    override fun onCleared() {
        updater.close()
        controller?.close()
        controller = null
    }

    /** Debug builds only: start a match that plays itself, for the automatic checks. */
    fun runTest(mode: String, ticket: String?, script: TestScript) {
        if (!TESTING) return
        when (mode) {
            "host" -> begin(Mode.HOST, null, null, test = script)
            "local" -> begin(Mode.LOCAL, null, null, script.players, script)
            "join" -> Invite.find(ticket)?.let { begin(Mode.GUEST, null, it, test = script) }
            // Carry on with the match on the table, as it is, up to a new stopping point.
            "go" -> controller?.test = script
        }
    }

    /** Debug builds only: a screen or a table held still, to be photographed. */
    fun showForTest(what: String) {
        if (!TESTING) return
        controller?.close()
        controller = null
        store.clear()
        namingFor = null
        screen = when (what) {
            "join" -> Screen.JOIN
            "howto" -> Screen.HOW_TO_PLAY
            "settings" -> Screen.SETTINGS
            else -> Screen.HOME
        }
        if (what == "name") namingFor = {}
        val next = Release("0.7.0", "", 1, "")
        updater.showForTest(
            when (what) {
                "update" -> Update.Offered(next)
                "updating" -> Update.Coming(next, 42)
                "updatefail" -> Update.Failed(next, "The download stopped. Check your connection.")
                else -> null
            },
        )
        val table = Showcase.session(getApplication(), what) ?: return
        val mode = if (table is HostSession) Mode.HOST else if (table is GuestSession) Mode.GUEST else Mode.LOCAL
        controller = GameController(getApplication(), mode, store, identity, settings, null, null, shown = table).apply { showLessons = what.startsWith("lesson") }
        if (what.startsWith("lesson")) settings.teachFrom(if (what == "lessonlines") 1 else 0)
        screen = Screen.GAME
        if (visible) controller?.foreground()
    }

    fun sayForTest(text: String) {
        if (TESTING) controller?.session?.say(text)
    }

    fun recordForTest(ms: Long) {
        if (TESTING) controller?.recordForTest(ms)
    }

    private fun begin(mode: Mode, resumed: SavedMatch?, invite: String?, players: Int = 4, test: TestScript? = null) {
        controller?.leave()
        if (resumed == null) store.clear()
        val next = GameController(getApplication(), mode, store, identity, settings, resumed, invite, players, test, report = TESTING)
        controller = next
        screen = Screen.GAME
        if (visible) next.foreground()
    }
}

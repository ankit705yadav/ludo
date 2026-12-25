package app.ludo.p2p

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import app.ludo.p2p.data.Invite
import app.ludo.p2p.game.TestScript
import app.ludo.p2p.ui.Ask
import app.ludo.p2p.ui.GameScreen
import app.ludo.p2p.ui.HomeScreen
import app.ludo.p2p.ui.HowToPlayScreen
import app.ludo.p2p.ui.JoinScreen
import app.ludo.p2p.ui.LudoTheme
import app.ludo.p2p.ui.NameDialog
import app.ludo.p2p.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) handle(intent)
        setContent {
            LudoTheme { App(model, ::shareInvite, ::copyInvite) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        model.onStart()
    }

    override fun onStop() {
        // Android closes an app's sockets in the background, so the match
        // lets go of its connection now and takes it up again in onStart.
        if (!isChangingConfigurations) model.onStop()
        super.onStop()
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val show = if (TESTING) intent.getStringExtra("show") else null
        if (show != null) return model.showForTest(show)
        val test = if (TESTING) intent.getStringExtra("test") else null
        if (test != null) {
            // adb shell am start -n app.ludo.p2p/.MainActivity --es test host --ei players 4 --ei events 200 --el seed 7
            // test: host, join (with --es ticket), local, go, say (with --es text T) or record (with --ei ms N). See scripts/table-test.sh.
            if (test == "say") {
                model.sayForTest(intent.getStringExtra("text").orEmpty())
                return
            }
            if (test == "record") {
                model.recordForTest(intent.getIntExtra("ms", 2_000).toLong())
                return
            }
            val script = TestScript(
                stopAt = intent.getIntExtra("events", 0),
                players = intent.getIntExtra("players", 4),
                seed = intent.getLongExtra("seed", 1L),
            )
            model.runTest(test, intent.getStringExtra("ticket"), script)
            return
        }
        // Only invites get here: see the filters in the manifest.
        if (intent.action == Intent.ACTION_VIEW) model.openInvite(intent.dataString)
    }

    private fun shareInvite(ticket: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, Invite.message(ticket))
        startActivity(Intent.createChooser(send, "Send invite with"))
    }

    private fun copyInvite(ticket: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Ludo invite", Invite.message(ticket)))
    }
}

@Composable
private fun App(model: AppViewModel, onShare: (String) -> Unit, onCopy: (String) -> Unit) {
    val controller = model.controller
    when (model.screen) {
        Screen.JOIN -> {
            BackHandler { model.show(Screen.HOME) }
            JoinScreen(onJoin = model::join, onBack = { model.show(Screen.HOME) })
        }
        Screen.HOW_TO_PLAY -> {
            BackHandler { model.show(Screen.HOME) }
            HowToPlayScreen(onBack = { model.show(Screen.HOME) })
        }
        Screen.SETTINGS -> {
            BackHandler { model.show(Screen.HOME) }
            SettingsScreen(model.settings, model.updater, onBack = { model.show(Screen.HOME) })
        }
        // A new match starts with nothing open that the last one left open.
        Screen.GAME -> if (controller != null) key(controller) {
            GameScreen(controller, onLeave = model::leave, onShare = onShare, onCopy = onCopy)
        }
        Screen.HOME -> HomeScreen(
            name = model.name,
            updater = model.updater,
            onCreate = model::createGame,
            onJoin = { model.show(Screen.JOIN) },
            onLocal = model::passAndPlay,
            onHowTo = { model.show(Screen.HOW_TO_PLAY) },
            onName = model::changeName,
            onSettings = { model.show(Screen.SETTINGS) },
        )
    }

    if (model.namingFor != null) NameDialog(model.name, onDone = model::nameTyped)

    if (model.waitingInvite != null) {
        Ask(
            title = "Join the new game?",
            text = "You opened an invite while a game is on the table. Joining it means leaving the game you are in for good.",
            yes = "Join new game",
            no = "Stay here",
            onAnswer = model::answerWaitingInvite,
        )
    }
}

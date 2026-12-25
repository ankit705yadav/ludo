package app.ludo.p2p.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ludo.p2p.data.Mode
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.GameLoop
import app.ludo.p2p.game.ordinal
import app.ludo.p2p.look.Studio
import app.ludo.p2p.game.watch
import kotlinx.coroutines.flow.MutableStateFlow
import ludo.core.net.Refusal
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import ludo.net.Status

@Composable
fun GameScreen(
    controller: GameController,
    onLeave: () -> Unit,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    GameLoop(controller)

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val pulse = controller.turnPulse
    LaunchedEffect(pulse) {
        if (pulse > 0) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    val idle = remember { MutableStateFlow<Status>(Status.Idle) }
    val none = remember { MutableStateFlow<String?>(null) }
    val status by (controller.transport?.status ?: idle).collectAsState()
    val ticket by (controller.hub?.ticket ?: none).collectAsState()

    val refusal = watch(controller) { it.guest?.refusal }
    val alarm = watch(controller) { it.guest?.diceAlarm }
    val outside = watch(controller) { it.guest?.admitted == false }
    val begun = watch(controller) { it.session.state != null }
    val over = watch(controller) { it.session.state?.isOver == true }
    val ended = refusal != null || alarm != null
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val leave = { if (ended) onLeave() else confirmLeave = true }
    BackHandler(onBack = leave)

    Box(Modifier.fillMaxSize().table())
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        when {
            refusal != null -> TurnedAway(refusal, onLeave)
            alarm != null -> DiceBroken(alarm, onLeave)
            outside -> Joining(controller, status, onLeave)
            !begun -> Lobby(controller, status, ticket, onShare, onCopy, leave)
            else -> Table(controller, status, leave)
        }
    }

    if (confirmLeave) {
        Ask(
            title = "Leave this game?",
            text = when {
                controller.mode == Mode.LOCAL -> "The board will be cleared."
                controller.mode == Mode.HOST && begun -> "Your phone runs the table, so this ends the game for everyone."
                controller.mode == Mode.HOST -> "The invite stops working and everyone who joined is sent home."
                begun && !over ->
                    "Leaving is for good: you take the last free place and the others play on. " +
                        "To take a break, just switch to another app. The game waits for you."
                else -> "You will need the invite to come back."
            },
            yes = "Leave game",
            no = "Stay",
            onAnswer = { yes ->
                confirmLeave = false
                if (yes) onLeave()
            },
        )
    }
}

// --------------------------------------------------------- over the board

/** A player's own piece, wherever they are listed. */
@Composable
internal fun Mark(seat: Int, faded: Boolean = false, size: Dp = 28.dp) {
    val px = LocalDensity.current.run { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, seat, px) { value = Studio.piece(seat, px) }
    Box(Modifier.size(size).alpha(if (faded) 0.45f else 1f)) { image?.let { Image(it, null, Modifier.size(size)) } }
}

@Composable
internal fun Result(controller: GameController, onLeave: () -> Unit) {
    controller.revision
    val session = controller.session
    val state = session.state ?: return
    val me = session.mySeat
    val order = (0 until SEATS).filter { state.place[it] > 0 }.sortedBy { state.place[it] }
    val winner = order.first()
    val stillHere = order.filter { !state.left[it] }
    Column(
        Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth(0.86f)
            .clip(RoundedCornerShape(20.dp))
            .background(Ink.TableDeep.copy(alpha = 0.97f))
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(if (winner == me) "You win" else "${session.nameOf(winner)} wins", style = Type.Heading, color = Ink.Ivory)
        Spacer(Modifier.height(8.dp))
        for (seat in order) {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ordinal(state.place[seat]), style = Type.Name, color = Ink.Quiet, modifier = Modifier.width(44.dp))
                Mark(seat, state.left[seat])
                Spacer(Modifier.width(10.dp))
                Text(if (seat == me) "You" else session.nameOf(seat), style = Type.Name, color = Ink.Ivory, modifier = Modifier.weight(1f))
                val word = when {
                    state.left[seat] -> "Left"
                    seat in session.again -> "Ready"
                    me != null && !session.isHere(seat) -> "Away"
                    else -> ""
                }
                Text(word, style = Type.Small, color = Ink.Quiet)
            }
        }
        Spacer(Modifier.height(10.dp))
        val asked = controller.guest?.wantsAgain ?: (me != null && me in session.again)
        when {
            stillHere.size < 2 -> Text("Nobody is left to play again with.", style = Type.Body, color = Ink.Quiet)
            asked -> Text("Waiting for the others to agree.", style = Type.Body, color = Ink.Ivory)
            else -> MainButton("Play again", session::askAgain, enabled = me == null || isUp(controller))
        }
        LinkButton("Leave game", onLeave)
    }
}

internal fun isUp(controller: GameController): Boolean =
    controller.guest?.let { it.connected && it.synced } ?: (controller.transport == null || controller.transport.status.value is Status.Open)

internal fun connectionWord(up: Boolean, status: Status): String = when {
    up -> "Connected"
    status is Status.Failed -> "Not connected"
    else -> "Reconnecting"
}

/** Who is reached how, and numbers for when something seems off. Opened by tapping the connection word. */
@Composable
internal fun Details(controller: GameController, onRemove: (Int) -> Unit) {
    controller.revision
    val session = controller.session
    val state = session.state ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 6.dp)) {
        for (p in session.players) {
            val how = when {
                state.left[p.seat] -> "left the game"
                p.seat == session.mySeat -> "this phone"
                !p.here -> "away"
                p.seat == SEAT_HOST -> "runs the table"
                else -> p.link ?: "connected"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${p.name}: $how", style = Type.Small, color = Ink.Quiet, modifier = Modifier.weight(1f))
                if (controller.host?.canRemove(p.seat) == true) LinkButton("Remove", onClick = { onRemove(p.seat) })
            }
        }
        Text(
            "Event ${state.seq}, check ${java.lang.Long.toHexString(state.hash()).takeLast(8)}. " +
                "Repaired: ${session.repairs}. Refused: ${session.refused}. Dice checks failed: ${session.diceFailures}.",
            style = Type.Small,
            color = Ink.Quiet,
        )
    }
}

// ----------------------------------------------- before and after the game

@Composable
private fun Page(back: String, onBack: () -> Unit, title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
        LinkButton(back, onBack)
        Spacer(Modifier.height(12.dp))
        Text(title, style = Type.Heading, color = Ink.Ivory)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun TurnedAway(why: Refusal, onClose: () -> Unit) {
    val (title, text) = when (why) {
        Refusal.VERSION -> "Different versions" to
            "This phone and the one that made the game have different versions of Ludo P2P, and they would not agree on the rules. " +
            "Install the same version on both, then join again."
        Refusal.FULL -> "The table is full" to "That game already has four players."
        Refusal.STARTED -> "Already started" to "That game started without this phone. Ask your friend for an invite to the next one."
        Refusal.REMOVED -> "You are out of this game" to "You left it, or the host removed you, so there is no way back in."
        Refusal.HOST_LEFT -> "The game has ended" to "The player who made the game left, and their phone ran the table."
    }
    Page("Home", onClose, title) { Text(text, style = Type.Body, color = Ink.Quiet) }
}

@Composable
private fun DiceBroken(what: String, onClose: () -> Unit) {
    Page("Leave", onClose, "The dice check failed") {
        Text(what, style = Type.Body, color = Ink.Alert)
        Spacer(Modifier.height(12.dp))
        Text(
            "Every roll is made by two phones and checked by all of them. This one does not add up, " +
                "so this phone has stopped playing. Someone at the table may be using a changed copy of the app.",
            style = Type.Body,
            color = Ink.Quiet,
        )
    }
}

@Composable
private fun Lobby(
    controller: GameController,
    status: Status,
    ticket: String?,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit,
) {
    controller.revision
    val host = controller.host
    val players = controller.session.players
    var copied by remember { mutableStateOf(false) }
    Page(if (host != null) "Close this game" else "Leave", onClose, if (host != null) "Invite your friends" else "You are in") {
        val failed = status as? Status.Failed
        when {
            host == null -> Text(
                if (isUp(controller)) "The game starts when ${players.firstOrNull()?.name ?: "the host"} says so."
                else "Lost touch with the table. Trying to get back.",
                style = Type.Body,
                color = if (isUp(controller)) Ink.Quiet else Ink.Alert,
            )
            failed != null -> {
                Text("Could not get an invite. ${failed.reason}", style = Type.Body, color = Ink.Alert)
                Spacer(Modifier.height(20.dp))
                MainButton("Try again", controller::retry)
            }
            ticket == null -> Text(
                if (controller.stalled) "Still getting your invite ready. Check that this phone is online."
                else "Getting your invite ready.",
                style = Type.Body,
                color = Ink.Quiet,
            )
            else -> {
                Text(
                    "Send the invite through any chat app, then come back here. Friends can only join while this screen is open.",
                    style = Type.Body,
                    color = Ink.Quiet,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OtherButton("Share invite", onClick = { onShare(ticket) }, modifier = Modifier.weight(1f))
                    OtherButton(if (copied) "Copied" else "Copy", onClick = {
                        onCopy(ticket)
                        copied = true
                    }, modifier = Modifier.weight(1f))
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        Text("At the table", style = Type.Name, color = Ink.Ivory)
        Spacer(Modifier.height(8.dp))
        for (i in 0 until SEATS) {
            val p = players.getOrNull(i)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (p != null) Ink.TableLift else Ink.TableDeep)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
            ) {
                Text(p?.name ?: "Free seat", style = Type.Name, color = if (p != null) Ink.Ivory else Ink.Quiet, modifier = Modifier.weight(1f))
                if (p != null) {
                    Text(
                        if (i == 0) "Made the game" else if (p.here) "Here" else "Away",
                        style = Type.Small,
                        color = if (p.here || i == 0) Ink.Quiet else Ink.Alert,
                    )
                }
            }
        }
        host?.versionClash?.let {
            Spacer(Modifier.height(10.dp))
            Text("$it could not join: their version of the app is different from yours.", style = Type.Small, color = Ink.Alert)
        }
        if (host != null) {
            Spacer(Modifier.height(20.dp))
            MainButton("Start game", onClick = { host.start() }, enabled = host.canStart)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !host.canStart -> "You need at least one friend to start."
                    players.any { !it.here } -> "Anyone who is away when you start is left out."
                    players.size < SEATS -> "Nobody can join once the game has started."
                    else -> "The table is full."
                },
                style = Type.Small,
                color = Ink.Quiet,
            )
        }
    }
}

@Composable
private fun Joining(controller: GameController, status: Status, onClose: () -> Unit) {
    controller.revision
    val failed = status as? Status.Failed
    Page("Cancel", onClose, if (failed != null) "Could not join" else "Joining the game") {
        Text(
            when {
                failed != null -> failed.reason
                controller.stalled ->
                    "Still trying. Make sure your friend has the game open and that both phones are online. " +
                        "If the invite is an old one, ask for a new one."
                else -> "Finding your friend's phone. This usually takes a few seconds."
            },
            style = Type.Body,
            color = if (failed != null || controller.stalled) Ink.Alert else Ink.Quiet,
        )
        if (failed != null) {
            Spacer(Modifier.height(20.dp))
            MainButton("Try again", controller::retry)
        }
    }
}

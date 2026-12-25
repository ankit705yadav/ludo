package app.ludo.p2p.ui

import android.graphics.Typeface
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.core.content.res.ResourcesCompat
import app.ludo.p2p.R
import app.ludo.p2p.data.Invite
import app.ludo.p2p.data.Mode
import app.ludo.p2p.game.Feel
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.GameLoop
import app.ludo.p2p.game.watch
import app.ludo.p2p.look.Dye
import app.ludo.p2p.look.Studio
import app.ludo.p2p.look.rememberKit
import kotlinx.coroutines.flow.MutableStateFlow
import ludo.core.match.Player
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
    val touch = controller.touch
    LaunchedEffect(touch) { touch?.let { view.performHapticFeedback(constant(it.second)) } }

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
    var leaving by remember { mutableStateOf(false) }
    BackHandler(onBack = leave)

    Box(Modifier.fillMaxSize().table())
    // Not the keyboard: it lies over the table, and only the chat makes way for it.
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
        when {
            refusal != null -> TurnedAway(refusal, onLeave)
            alarm != null -> DiceBroken(alarm, onLeave)
            outside -> Joining(controller, status, onLeave)
            !begun -> Lobby(controller, status, ticket, onShare, onCopy, leave)
            else -> Table(controller, status, leave, leaving, onLeft = onLeave)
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
                // The cloth is rolled up first, if there is one on the table.
                if (yes) if (begun && !ended) leaving = true else onLeave()
            },
        )
    }
}

/** Android 11 and newer have a feeling for good news and one for bad. Older phones get the nearest thing. */
private fun constant(feel: Feel): Int = when (feel) {
    Feel.LANDED -> HapticFeedbackConstants.CLOCK_TICK
    Feel.CAPTURED -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    Feel.HOME -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    Feel.TURN -> HapticFeedbackConstants.CONTEXT_CLICK
}

// --------------------------------------------------------- over the board

/** Words sewn onto whatever is behind them, no wider than [room] pixels. */
@Composable
internal fun Stitched(text: String, size: TextUnit, room: Float, colour: Int, strength: Float = 1f) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val px = density.run { size.toPx() }
    val image by produceState<ImageBitmap?>(null, text, px, room, colour) {
        value = Studio.words(text, ResourcesCompat.getFont(context, R.font.khand_bold) ?: Typeface.DEFAULT_BOLD, px, room, colour)
    }
    image?.let { Image(it, text, Modifier.size(density.run { it.width.toDp() }, density.run { it.height.toDp() }).alpha(strength)) }
}

/** A player's own piece, wherever they are listed. */
@Composable
internal fun Mark(seat: Int, faded: Boolean = false, size: Dp = 28.dp) {
    val px = LocalDensity.current.run { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, seat, px) { value = Studio.piece(seat, px) }
    Box(Modifier.size(size).alpha(if (faded) 0.45f else 1f)) { image?.let { Image(it, null, Modifier.size(size)) } }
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

/** A page of words on the table: one way back, a heading, and what there is to say. */
@Composable
internal fun Page(back: String, onBack: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().table())
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 4.dp)) {
            LinkButton(back, onBack)
            Spacer(Modifier.height(10.dp))
            Text(title, style = Type.Heading, color = Ink.Ivory, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            content()
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** News that ends or stops a game, on a label so that it is not missed. */
@Composable
private fun News(text: String, then: String? = null) = Column(Modifier.fillMaxWidth().patch(Dye.KORA, Ink.Ivory, corner = 6.dp, inset = 7.dp).padding(horizontal = 22.dp, vertical = 20.dp)) {
    Text(text, style = Type.Body, color = Ink.Iron)
    if (then != null) {
        Spacer(Modifier.height(10.dp))
        Text(then, style = Type.Body, color = Ink.Iron)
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
    Page("Home", onClose, title) {
        Spacer(Modifier.height(10.dp))
        News(text)
        Spacer(Modifier.height(20.dp))
        MainButton("Back to the start", onClose)
    }
}

@Composable
private fun DiceBroken(what: String, onClose: () -> Unit) {
    Page("Leave", onClose, "The dice check failed") {
        Spacer(Modifier.height(10.dp))
        News(
            what,
            "Every roll is made by two phones and checked by all of them. This one does not add up, " +
                "so this phone has stopped playing. Someone at the table may be using a changed copy of the app.",
        )
        Spacer(Modifier.height(20.dp))
        MainButton("Leave game", onClose)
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
    val host = controller.host
    val players = watch(controller) { it.session.players }
    val up = watch(controller, ::isUp)
    val stalled = watch(controller) { it.stalled }
    val clash = watch(controller) { it.host?.versionClash }
    val ready = watch(controller) { it.host?.canStart == true }
    var copied by remember { mutableStateOf(false) }
    var showing by rememberSaveable { mutableStateOf(false) }
    if (showing && ticket != null && host != null) {
        CodeDialog(Invite.link(ticket), players.filter { it.here }.drop(1).map { it.name }, onDone = { showing = false })
    }
    Page(if (host != null) "Close this game" else "Leave", onClose, if (host != null) "Invite your friends" else "You are in") {
        val failed = status as? Status.Failed
        Text(
            when {
                host == null && up -> "The game starts when ${players.firstOrNull()?.name ?: "the host"} says so."
                host == null -> "Lost touch with the table. Trying to get back."
                failed != null -> "Could not get an invite. ${failed.reason}"
                ticket == null && stalled -> "Still getting your invite ready. Check that this phone is online."
                ticket == null -> "Getting your invite ready."
                else -> "Send the invite through any chat app and come back here, or show its code to whoever is beside you. Friends can only join while this screen is open."
            },
            style = Type.Body,
            color = if (host == null && !up || failed != null) Ink.Alert else Ink.Quiet,
        )
        Spacer(Modifier.height(16.dp))
        Names(players)
        clash?.let {
            Spacer(Modifier.height(10.dp))
            Text("$it could not join: their version of the app is different from yours.", style = Type.Body, color = Ink.Alert)
        }
        if (host != null) {
            Spacer(Modifier.height(18.dp))
            val share = { if (ticket != null) onShare(ticket) }
            val copy = {
                if (ticket != null) {
                    onCopy(ticket)
                    copied = true
                }
            }
            when {
                failed != null -> MainButton("Try again", controller::retry)
                // Until somebody is here, sending the invite is the only thing worth doing.
                !ready -> {
                    MainButton("Share invite", share, enabled = ticket != null)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OtherButton("Show code", onClick = { showing = true }, modifier = Modifier.weight(1f), enabled = ticket != null)
                        OtherButton(if (copied) "Copied" else "Copy", copy, Modifier.weight(1f), enabled = ticket != null)
                    }
                }
                else -> {
                    MainButton("Start game", onClick = { host.start() })
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OtherButton("Share invite", share, Modifier.weight(1f), enabled = ticket != null)
                        OtherButton("Show code", onClick = { showing = true }, modifier = Modifier.weight(1f), enabled = ticket != null)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    !ready -> "You need at least one friend to start."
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

/**
 * The end of the cloth, still mostly rolled up, with the name of everyone who
 * has come sewn to it. Colours are only given out at the start, so names here
 * are in plain thread.
 */
@Composable
private fun Names(players: List<Player>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val density = LocalDensity.current
    val across = maxWidth
    val cell = density.run { across.toPx() } / 15f
    val row = max(46.dp, density.run { Type.Status.lineHeight.toDp() } + 22.dp)
    val top = density.run { (cell * 1.5f).toDp() }
    val high = top + row * SEATS + density.run { (cell * 3.5f).toDp() }
    val w = density.run { maxWidth.roundToPx() }
    val h = density.run { high.roundToPx() }
    val cloth by produceState<ImageBitmap?>(null, w, h) { value = Studio.runner(w, h, cell) }
    val kit by rememberKit(cell)
    Canvas(Modifier.fillMaxWidth().height(high)) {
        cloth?.let { drawImage(it) }
        kit?.roll?.let { if (cloth != null) drawImage(it, dstOffset = IntOffset(0, (-cell * 0.4f).toInt()), dstSize = IntSize(size.width.toInt(), (cell * 2.4f).toInt())) }
    }
    Column(Modifier.fillMaxWidth().padding(top = top, start = 34.dp, end = 34.dp)) {
        for (i in 0 until SEATS) {
            val p = players.getOrNull(i)
            Row(
                Modifier.fillMaxWidth().height(row).drawBehind { if (p == null) tacked(Ink.Iron.copy(alpha = 0.30f), size.height * 0.80f, 0f, size.width * 0.40f, 1.5.dp.toPx()) }
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (p == null) {
                    Text("Free seat", style = Type.Status, color = Ink.Iron.copy(alpha = 0.75f), modifier = Modifier.weight(1f))
                } else {
                    Box(Modifier.weight(1f)) { Stitched(p.name, Type.Name.fontSize * 1.15f, density.run { (across * 0.52f).toPx() }, Dye.IRON, if (p.here) 1f else 0.45f) }
                    Text(if (i == 0) "Made the game" else if (p.here) "Here" else "Away", style = Type.Status, color = Ink.Iron)
                }
            }
        }
    }
}

@Composable
private fun Joining(controller: GameController, status: Status, onClose: () -> Unit) {
    val failed = status as? Status.Failed
    Page("Cancel", onClose, if (failed != null) "Could not join" else "Joining the game") {
        val stalled = watch(controller) { it.stalled }
        Text(
            when {
                failed != null -> failed.reason
                stalled ->
                    "Still trying. Make sure your friend has the game open and that both phones are online. " +
                        "If the invite is an old one, ask for a new one."
                else -> "Finding your friend's phone. This usually takes a few seconds."
            },
            style = Type.Body,
            color = if (failed != null || stalled) Ink.Alert else Ink.Quiet,
        )
        if (failed != null) {
            Spacer(Modifier.height(20.dp))
            MainButton("Try again", controller::retry)
        }
        // The cloth is on its way: rolled up, waiting to be laid out.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 56.dp)) {
            val cell = LocalDensity.current.run { maxWidth.toPx() } / 17.3f
            val kit by rememberKit(cell)
            Canvas(Modifier.fillMaxWidth().height(LocalDensity.current.run { (cell * 3).toDp() })) { kit?.let { drawImage(it.roll) } }
        }
    }
}

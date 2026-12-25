package app.ludo.p2p.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ludo.p2p.data.Mode
import app.ludo.p2p.game.BoardView
import app.ludo.p2p.game.COLOUR_NAMES
import app.ludo.p2p.game.DieView
import app.ludo.p2p.game.EmptySaucer
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.GameLoop
import app.ludo.p2p.game.drawMark
import kotlinx.coroutines.flow.MutableStateFlow
import ludo.core.net.Refusal
import ludo.core.rules.Effect
import ludo.core.rules.HOME
import ludo.core.rules.Phase
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import ludo.core.rules.TOKENS
import ludo.net.Status

@Composable
fun GameScreen(
    controller: GameController,
    onLeave: () -> Unit,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    controller.revision // recompose whenever the match changes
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

    val guest = controller.guest
    val ended = guest?.refusal != null || guest?.diceAlarm != null
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val leave = { if (ended) onLeave() else confirmLeave = true }
    BackHandler(onBack = leave)

    Box(Modifier.fillMaxSize().background(Ink.Table).safeDrawingPadding()) {
        when {
            guest?.refusal != null -> TurnedAway(guest.refusal!!, onLeave)
            guest?.diceAlarm != null -> DiceBroken(guest.diceAlarm!!, onLeave)
            guest != null && !guest.admitted -> Joining(controller, status, onLeave)
            controller.session.state == null -> Lobby(controller, status, ticket, onShare, onCopy, leave)
            else -> Table(controller, status, leave)
        }
    }

    if (confirmLeave) {
        val started = controller.session.state != null
        Ask(
            title = "Leave this game?",
            text = when {
                controller.mode == Mode.LOCAL -> "The board will be cleared."
                controller.mode == Mode.HOST && started -> "Your phone runs the table, so this ends the game for everyone."
                controller.mode == Mode.HOST -> "The invite stops working and everyone who joined is sent home."
                started && controller.session.state?.isOver == false ->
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

// --------------------------------------------------------------- the table

@Composable
private fun Table(controller: GameController, status: Status, onLeave: () -> Unit) {
    controller.revision
    val session = controller.session
    val state = session.state ?: return
    val local = controller.mode == Mode.LOCAL
    var details by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(-1) }
    var chatting by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }

    if (chatting) {
        BackHandler { chatting = false }
        ChatPanel(controller, notice(controller), draft, onDraft = { draft = it }, onClose = { chatting = false })
        return
    }

    val blocking = controller.host?.let { h -> (h.suspect.takeIf { it > 0 } ?: h.waitingFor())?.takeIf(h::canRemove) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            LinkButton("Leave", onLeave)
            Spacer(Modifier.weight(1f))
            if (state.game > 1) Text("Game ${state.game}", style = Type.Small, color = Ink.Quiet)
            if (!local) {
                Spacer(Modifier.width(14.dp))
                Text(
                    text = connectionWord(controller, status),
                    style = Type.Small,
                    color = if (isUp(controller)) Ink.Quiet else Ink.Alert,
                    modifier = Modifier.clickable { details = !details }.padding(vertical = 14.dp, horizontal = 4.dp),
                )
            }
        }
        if (details && !local) Details(controller, onRemove = { removing = it })

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // On a short screen the board gives up some width to what is round
            // it: two rows of plates, the die, a few lines of text, a link.
            val around = if (local) 326.dp else if (blocking != null) 306.dp else 258.dp
            val boardSize = minOf(maxWidth - 12.dp, maxHeight - around).coerceAtLeast(200.dp)
            // The plates and the die need their room even when the board is narrow.
            val rowWidth = maxOf(boardSize, minOf(maxWidth - 12.dp, 350.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Each player's plate sits by the corner of the board that is theirs.
                fun corner(n: Int) = (controller.viewSeat + n) % SEATS
                if (local) {
                    // The phone lies between the players, so the far side is
                    // theirs: turned round to face them, with its own saucer.
                    Side(controller, corner(2), corner(1), Modifier.width(rowWidth).rotate(180f))
                } else {
                    Row(Modifier.width(rowWidth), horizontalArrangement = Arrangement.SpaceBetween) {
                        Plate(controller, corner(1), Alignment.Start)
                        Plate(controller, corner(2), Alignment.End)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.size(boardSize), contentAlignment = Alignment.Center) {
                    BoardView(controller)
                    if (state.isOver && controller.stage.isIdle) Result(controller, onLeave)
                    CORNERS.forEachIndexed { n, where ->
                        val seat = corner(n)
                        controller.bubble(seat)?.let {
                            val name = if (seat == session.mySeat) "You" else session.nameOf(seat)
                            BubbleView(it, name, seat, Modifier.align(where).size(boardSize * 0.42f).padding(4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (local) {
                    Side(controller, corner(0), corner(3), Modifier.width(rowWidth))
                } else {
                    Row(
                        Modifier.width(rowWidth),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Plate(controller, corner(0), Alignment.Start)
                        DieView(controller, 92.dp)
                        Plate(controller, corner(3), Alignment.End)
                    }
                    NoticeText(notice(controller), alert = session.diceAlarm != null || session.waitingFor() != null)
                }
                if (blocking != null) {
                    LinkButton("Remove ${session.nameOf(blocking)} from the game", onClick = { removing = blocking })
                }
            }
        }
        if (!local) TalkBar(controller, onChat = { chatting = true })
    }

    if (removing >= 0) {
        val name = session.nameOf(removing)
        Ask(
            title = "Remove $name?",
            text = "Their tokens come off the board and they take the last free place. They cannot come back into this game.",
            yes = "Remove $name",
            no = "Keep waiting",
            onAnswer = { yes ->
                if (yes) controller.host?.remove(removing)
                removing = -1
            },
        )
    }
}

/** Where the yards are on screen, the viewer's own first and then clockwise. */
private val CORNERS = listOf(Alignment.BottomStart, Alignment.TopStart, Alignment.TopEnd, Alignment.BottomEnd)

/**
 * One edge of a phone that is lying between its players: the plates of the two
 * seats on that side, the die if it is with one of them, and what they need to
 * know. [left] and [right] are as those players see it.
 */
@Composable
private fun Side(controller: GameController, left: Int, right: Int, modifier: Modifier) {
    controller.revision
    val here = controller.dieHolder == left || controller.dieHolder == right
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Plate(controller, left, Alignment.Start)
            if (here) DieView(controller, 92.dp) else EmptySaucer(92.dp)
            Plate(controller, right, Alignment.End)
        }
        NoticeText(if (here) notice(controller) else happened(controller))
    }
}

@Composable
private fun NoticeText(text: String, alert: Boolean = false) {
    Text(
        text = text,
        style = Type.Body,
        color = if (alert) Ink.Alert else Ink.Ivory,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

/** One player by their corner: mark, name, tokens home, and whether they are here. */
@Composable
private fun Plate(controller: GameController, seat: Int, side: Alignment.Horizontal) {
    controller.revision
    val session = controller.session
    val state = session.state ?: return
    if (!state.inGame[seat]) {
        Spacer(Modifier.width(124.dp))
        return
    }
    val mine = session.mySeat == seat
    val name = if (mine) "You" else session.nameOf(seat)
    val home = (0 until TOKENS).count { controller.stage.shown[seat * TOKENS + it] == HOME }
    // While moves are still being shown, the turn is whoever's die is on the table.
    val turn = if (controller.stage.isIdle) !state.isOver && state.toMove == seat else controller.stage.dieSeat == seat
    val away = !state.left[seat] && !session.isHere(seat)
    val line = when {
        state.left[seat] -> "Left"
        away -> "Away"
        state.place[seat] > 0 -> ordinal(state.place[seat])
        else -> "$home home"
    }
    val gone = state.left[seat] || away
    Row(
        Modifier
            .width(124.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (turn) Dyes[seat].deep else Ink.TableDeep)
            .semantics(mergeDescendants = true) {
                contentDescription = "$name, ${COLOUR_NAMES[seat]}, $line${if (turn) ", to play" else ""}"
            }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (side == Alignment.End) Arrangement.End else Arrangement.Start,
    ) {
        if (side == Alignment.Start) {
            Mark(seat, gone)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f), horizontalAlignment = side) {
            Text(name, style = Type.Name, color = if (gone) Ink.Quiet else Ink.Ivory, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = Type.Small, color = if (away) Ink.Alert else if (turn) Ink.Ivory else Ink.Quiet, maxLines = 1)
        }
        if (side == Alignment.End) {
            Spacer(Modifier.width(8.dp))
            Mark(seat, gone)
        }
    }
}

@Composable
internal fun Mark(seat: Int, faded: Boolean = false) {
    Canvas(Modifier.size(26.dp).alpha(if (faded) 0.45f else 1f)) {
        val r = size.minDimension / 2
        drawCircle(Ink.Cotton, r)
        drawCircle(Dyes[seat].base, r * 0.88f)
        drawMark(seat, center, r * 0.5f, Ink.Cotton)
    }
}

private fun ordinal(place: Int): String = when (place) {
    1 -> "1st"
    2 -> "2nd"
    3 -> "3rd"
    else -> "${place}th"
}

/** What was just seen on the board, in a sentence, or nothing. */
private fun happened(controller: GameController): String {
    val session = controller.session
    if (session.state?.isOver == true && controller.stage.isIdle) return ""
    val me = session.mySeat
    fun name(seat: Int) = if (seat == me) "You" else session.nameOf(seat)
    return when (val n = controller.stage.note) {
        is Effect.RollVoid -> "A third 6 in a row. It counts for nothing."
        is Effect.NoMove -> if (n.seat == me) "You have no move." else "${name(n.seat)} has no move."
        is Effect.Captured ->
            "${name(n.by)} sent ${if (n.seat == me) "your token" else "${name(n.seat)}'s token"} back."
        is Effect.GotHome -> "${name(n.seat)} brought a token home."
        is Effect.Placed -> if (n.seat == me) "You take ${ordinal(n.place)} place." else "${name(n.seat)} takes ${ordinal(n.place)} place."
        is Effect.Retired -> "${name(n.seat)} left the game."
        else -> ""
    }
}

/** One line: what stops play, or what just happened, or whose move it is. */
private fun notice(controller: GameController): String {
    val session = controller.session
    val state = session.state ?: return ""
    val stage = controller.stage
    if (state.isOver && stage.isIdle) return ""
    val me = session.mySeat
    fun name(seat: Int) = if (seat == me) "You" else session.nameOf(seat)

    session.diceAlarm?.let { return "The dice check failed. $it" }
    controller.guest?.suspect?.takeIf { it >= 0 }?.let { return "${name(it)}'s phone failed a dice check. The host has to remove them." }

    // Finish showing what happened before saying what it is waiting for.
    val said = happened(controller)
    if (!stage.isIdle) return said

    val away = session.waitingFor()
    if (away != null) {
        val who = session.nameOf(away)
        return when {
            away == SEAT_HOST -> "Waiting for $who, whose phone runs the table. Play goes on when they are back."
            state.toMove == me && state.phase == Phase.ROLL -> "Waiting for $who. A roll takes two phones, so you need someone here."
            else -> "Waiting for $who to come back."
        }
    }
    val next = when {
        session.isMyTurn() -> {
            val who = if (me == null) "${name(state.toMove)}: " else ""
            when {
                controller.canRollNow() -> "${who}tap the die to roll."
                controller.movable().size > 1 -> "${who}tap a token to move it ${state.die}."
                else -> ""
            }
        }
        state.phase == Phase.MOVE -> "${name(state.toMove)} rolled ${state.die} and is choosing."
        else -> "${name(state.toMove)} is about to roll."
    }.replaceFirstChar { it.uppercase() }
    return listOf(said, next).filter { it.isNotEmpty() }.joinToString(" ")
}

// --------------------------------------------------------- over the board

@Composable
private fun Result(controller: GameController, onLeave: () -> Unit) {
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

private fun isUp(controller: GameController): Boolean =
    controller.guest?.let { it.connected && it.synced } ?: (controller.transport == null || controller.transport.status.value is Status.Open)

private fun connectionWord(controller: GameController, status: Status): String = when {
    isUp(controller) -> "Connected"
    status is Status.Failed -> "Not connected"
    else -> "Reconnecting"
}

/** Who is reached how, and numbers for when something seems off. Opened by tapping the connection word. */
@Composable
private fun Details(controller: GameController, onRemove: (Int) -> Unit) {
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

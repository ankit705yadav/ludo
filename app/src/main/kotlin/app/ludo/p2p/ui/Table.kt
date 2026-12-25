package app.ludo.p2p.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import app.ludo.p2p.data.Mode
import app.ludo.p2p.game.ClothView
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.ordinal
import app.ludo.p2p.game.watch
import app.ludo.p2p.look.ClothPlan
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import ludo.core.rules.Board
import ludo.core.rules.Effect
import ludo.core.rules.Phase
import ludo.core.rules.SEATS
import ludo.core.rules.SEAT_HOST
import ludo.net.Status

/** The game itself: the cloth, one sentence about what is happening, and a way to talk. */
@Composable
internal fun Table(controller: GameController, status: Status, onLeave: () -> Unit, leaving: Boolean, onLeft: () -> Unit) {
    val session = controller.session
    val game = watch(controller) { it.session.state?.game } ?: return
    val local = controller.mode == Mode.LOCAL
    var details by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(-1) }
    var chatting by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var listening by rememberSaveable { mutableStateOf(false) }

    if (chatting) BackHandler { chatting = false }

    val blocking = watch(controller) { c -> c.host?.let { h -> (h.suspect.takeIf { it > 0 } ?: h.waitingFor())?.takeIf(h::canRemove) } }
    val alert = watch(controller) { it.session.diceAlarm != null || it.session.waitingFor() != null }
    val up = watch(controller, ::isUp)
    val sentenceNow = watch(controller, ::notice)
    val passing = watch(controller, ::passing)
    val panel = remember(controller) {
        // Moved and not made again if the layout changes, or whoever is writing would lose the keyboard.
        movableContentOf { notice: String, m: Modifier -> ChatPanel(controller, notice, draft, { draft = it }, { chatting = false }, m) }
    }
    // The size of the screen without regard to the keyboard, which must not
    // shrink the cloth that is being played on, or turn the layout on its side.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Room is set aside for the sentence and the buttons first, so that the
        // cloth never changes size while a game is going on.
        val density = LocalDensity.current
        val sentence = density.run { Type.Body.lineHeight.toDp() } * 2 + 12.dp
        // Round one phone there is little to say, since everyone can see it.
        val brief = density.run { Type.Body.lineHeight.toDp() } + 12.dp
        val beside = maxWidth > maxHeight
        val header = 48.dp
        val around = when {
            beside -> 8.dp
            local -> header + brief + sentence
            else -> header + sentence + 64.dp
        }
        val across = if (beside) maxWidth - max(maxWidth * 0.34f, 300.dp) else maxWidth
        val plan = remember(across, maxHeight, around, density, controller.viewSeat) {
            density.run { fit((across - 10.dp).toPx(), (maxHeight - around).toPx(), density.density, controller.viewSeat) }
        }
        val cloth = @Composable {
            // The fringe hangs outside the cloth, and the lamp falls on all of it.
            Box(
                Modifier.zIndex(-1f).size(density.run { plan.width.toDp() }, density.run { (plan.height + 2 * ClothPlan.FRINGE * plan.cell).toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                ClothView(controller, plan, closing = leaving, onClosed = onLeft)
                if (!leaving) Over(controller, plan)
            }
        }
        if (chatting) {
            // The cloth is held a little further off, and the chat has the rest.
            // With the keyboard up there is only room to say whose turn it is.
            val typing = WindowInsets.ime.getBottom(density) > 0
            val room = if (beside) DpSize(across, maxHeight - around) else DpSize(maxWidth - 8.dp, maxHeight * 0.50f)
            val far = density.run { min(room.width.toPx() / plan.width, room.height.toPx() / (plan.height + 2 * ClothPlan.PAD * plan.cell)).coerceAtMost(1f) }
            val small = @Composable {
                Box(Modifier.zIndex(-1f).size(density.run { (plan.width * far).toDp() }, density.run { ((plan.height + 2 * ClothPlan.PAD * plan.cell) * far).toDp() }), contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredSize(density.run { plan.width.toDp() }, density.run { plan.height.toDp() }).scale(far), contentAlignment = Alignment.Center) {
                        ClothView(controller, plan)
                        Over(controller, plan)
                    }
                }
            }
            if (beside) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.zIndex(-1f).width(across), contentAlignment = Alignment.Center) { small() }
                    panel(sentenceNow, Modifier.weight(1f).fillMaxHeight().imePadding())
                }
            } else {
                Column(Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!typing) small()
                    panel(sentenceNow, Modifier.weight(1f).fillMaxWidth())
                }
            }
            return@BoxWithConstraints
        }
        val top = @Composable {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp).heightIn(min = header), verticalAlignment = Alignment.CenterVertically) {
                LinkButton("Leave", onLeave)
                Spacer(Modifier.weight(1f))
                if (game > 1) Text("Game $game", style = Type.Small, color = Ink.Quiet)
                if (!local) {
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = connectionWord(up, status),
                        style = Type.Small,
                        color = if (up) Ink.Quiet else Ink.Alert,
                        modifier = Modifier.clickable { details = !details }.padding(vertical = 14.dp, horizontal = 4.dp),
                    )
                }
                val sounds = controller.settings.sounds
                IconButton(if (sounds) "Sound, on" else "Sound, off", onClick = { listening = true }) { speaker(it, sounds) }
            }
            if (details && !local) Details(controller, onRemove = { removing = it })
        }
        val finished = watch(controller) { it.session.state?.isOver == true && it.stage.isIdle }
        val under = @Composable {
            // Nothing is said until there is a cloth to say it about.
            if (leaving || !controller.laid) {
                Spacer(Modifier.height(sentence))
            } else if (finished) {
                Result(controller, sentence)
            } else if (local) {
                Sentence(passing, sentence)
            } else {
                Sentence(sentenceNow, sentence, alert)
            }
            if (blocking != null) LinkButton("Remove ${session.nameOf(blocking)} from the game", onClick = { removing = blocking })
        }
        val talk = @Composable { if (!local) TalkBar(controller, maxHeight - 64.dp, onChat = { chatting = true }) }

        if (beside) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.zIndex(-1f).width(across).fillMaxHeight(), contentAlignment = Alignment.Center) { cloth() }
                Column(Modifier.weight(1f).fillMaxHeight().padding(end = 12.dp)) {
                    top()
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (local) FarSentence(if (leaving || !controller.laid) "" else passing, brief)
                        under()
                    }
                    talk()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                top()
                Column(
                    Modifier.zIndex(-1f).weight(1f).fillMaxWidth().then(if (details || blocking != null) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (local) FarSentence(if (leaving || !controller.laid) "" else passing, brief)
                    cloth()
                    under()
                }
                talk()
            }
        }
    }

    if (listening) SoundDialog(controller.settings, voices = !local, onDone = { listening = false })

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

/** The largest cloth for a space of [w] by [h] pixels. The embroidery is what gives way when it is short. */
internal fun fit(w: Float, h: Float, scale: Float, view: Int): ClothPlan {
    val rest = Board.GRID + 2 * (ClothPlan.END + ClothPlan.FRINGE)
    val cell = minOf(w / ClothPlan.ACROSS, h / (rest + 2 * LEAST), 44 * scale)
    val whole = (floor(cell * 2) / 2).coerceAtLeast(8f)
    return ClothPlan(whole, min(MOST, (h / whole - rest) / 2).coerceAtLeast(0.3f), view)
}

/** Heights of the embroidery, in squares. */
private const val LEAST = 0.5f
private const val MOST = 1.75f

/** What a player just said, over their corner of the cloth for a while. */
@Composable
private fun Over(controller: GameController, plan: ClothPlan) {
    val session = controller.session
    val density = LocalDensity.current
    val bubbles = watch(controller) { c -> List(SEATS) { c.bubble(it) } }
    for (seat in 0 until SEATS) {
        val bubble = bubbles[seat] ?: continue
        val at = plan.yard(seat)
        val wide = 6.4f * plan.cell
        Box(
            Modifier
                .offset { IntOffset((at.x - plan.width / 2).roundToInt(), (at.y - plan.height / 2).roundToInt()) }
                .size(density.run { wide.toDp() }),
        ) {
            BubbleView(controller, bubble, if (seat == session.mySeat) "You" else session.nameOf(seat), seat, Modifier.fillMaxSize())
        }
    }
}

/** Who won, in a few words. */
private fun outcome(controller: GameController): String {
    val session = controller.session
    val winner = session.state?.place?.indexOf(1) ?: return ""
    return if (winner < 0) "" else if (winner == session.mySeat) "You win" else "${session.nameOf(winner)} wins"
}

/**
 * The end of a game. The cloth is the picture of it: the winner's thread is
 * round the hem and every place is sewn under its name, so all that is left to
 * say is who won, and all there is to do is play again.
 */
@Composable
private fun Result(controller: GameController, height: Dp) {
    val session = controller.session
    val me = session.mySeat
    val asked = watch(controller) { c -> c.guest?.wantsAgain ?: (me != null && me in session.again) }
    val company = watch(controller) { c -> c.session.state?.let { s -> (0 until SEATS).count { s.inGame[it] && !s.left[it] } } ?: 0 }
    val can = watch(controller) { it.session.mySeat == null || isUp(it) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val winner = watch(controller) { it.session.state?.place?.indexOf(1) ?: -1 }
        if (me == null && winner >= 0) Mark(winner, size = 44.dp)
        val said = watch(controller, ::outcome)
        Text(
            if (me == null) "wins" else said, style = Type.Heading, color = Ink.Ivory, maxLines = 2, overflow = TextOverflow.Ellipsis,
            // Whoever cannot see the piece beside it is told whose it is.
            modifier = Modifier.weight(1f).semantics { contentDescription = said },
        )
        when {
            company < 2 -> Text("Nobody is left to play again with.", style = Type.Small, color = Ink.Quiet, modifier = Modifier.weight(1f))
            asked -> Text("Waiting for the others to agree.", style = Type.Small, color = Ink.Ivory, modifier = Modifier.weight(1f))
            else -> MainButton("Play again", session::askAgain, Modifier.weight(1f), enabled = can)
        }
    }
}

/** What the players on the far side of a shared phone need to know, turned round for them. */
@Composable
private fun FarSentence(text: String, height: Dp) = Sentence(text, height, modifier = Modifier.rotate(180f))

@Composable
private fun Sentence(text: String, height: Dp, alert: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = Type.Body,
        color = if (alert) Ink.Alert else Ink.Ivory,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 24.dp, vertical = 6.dp),
    )
}

/**
 * What players round one phone need telling. The light and the die show whose
 * turn it is, and captures and places can be seen, so that is only why a turn
 * ended without a move. Nobody is called by their colour.
 */
private fun passing(controller: GameController): String = when (controller.stage.note) {
    is Effect.RollVoid -> "A third 6 in a row. It counts for nothing."
    is Effect.NoMove -> "No move."
    else -> ""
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
internal fun notice(controller: GameController): String {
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

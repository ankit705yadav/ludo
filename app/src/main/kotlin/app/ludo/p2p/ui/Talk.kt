package app.ludo.p2p.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import app.ludo.p2p.game.Bubble
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.watch
import app.ludo.p2p.look.Dye
import kotlinx.coroutines.delay
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.VoiceNote

private val Pill = RoundedCornerShape(12.dp)

/** How much of the screen the bar takes. */
internal val TALK = 76.dp

/**
 * Under the cloth in a game with friends: a face to pull, the chat, and the
 * microphone. Each can be held. The faces and the lines most often said open
 * over the finger, which slides to one and lets go, and the microphone listens
 * for as long as it is held. [room] is how much of the screen lies above, and
 * [start] and [end] how far the buttons keep from its sides. If the time is
 * right to [teach], a player new to this is shown it once.
 */
@Composable
fun TalkBar(controller: GameController, room: Dp, start: Dp, end: Dp, teach: Boolean, onChat: () -> Unit) {
    var pinned by rememberSaveable { mutableStateOf(false) }
    val session = controller.session
    val can = watch(controller) { it.session.canTalk() }
    val faces = rememberHoldMenu()
    val lines = rememberHoldMenu()
    val slide = remember { Slide() }
    val recording = controller.recordingSince != 0L
    val reactions = controller.settings.reactions
    val pull = { n: Int ->
        reactions.getOrNull(n)?.let { if (!session.react(it) && session.canTalk()) controller.tell(TOO_FAST) }
        pinned = false
    }
    val say = { text: String -> if (!session.say(text) && session.canTalk()) controller.tell(TOO_FAST) }
    val mine = controller.settings.lines
    val fit = linesFor(mine, room)
    if (pinned) BackHandler { pinned = false }

    // What is being taught, or -1.
    val settings = controller.settings
    val next = settings.taught.takeIf { teach && can && !recording && (it == 0 || it == 1 && fit.isNotEmpty()) } ?: -1
    val lesson by produceState(-1, next) {
        // Whatever was just sent is seen first.
        value = -1
        if (next >= 0) delay(1_300)
        value = next
    }
    val demo = remember(lesson) { HoldMenu() }
    val hand = remember(lesson) { Hand() }
    var faceAt by remember { mutableStateOf(Rect.Zero) }
    var chatAt by remember { mutableStateOf(Rect.Zero) }
    val busy = pinned || faces.held || lines.held
    fun Modifier.asideFrom(step: Int) = if (lesson < 0 || lesson == step) this else graphicsLayer { alpha = 0.3f }

    Box(Modifier.fillMaxWidth()) {
        if (lesson >= 0) Dimmed()
        Row(
            Modifier.fillMaxWidth().height(TALK).padding(start = start, end = end, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (recording) {
                RecordingStrip(controller, slide, Modifier.weight(1f).height(54.dp))
            } else {
                Box(
                    Modifier
                        .feels(FACE, 60.dp, beside = 14.dp, above = 8.dp)
                        .onGloballyPositioned { faceAt = it.boundsInRoot() }
                        .holds(faces, can, onTap = { if (can) pinned = !pinned }) {
                            pull(it)
                            settings.learned(0)
                        }
                        .clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = "Send a reaction"
                            onClick {
                                pinned = !pinned
                                true
                            }
                            customActions = reactions.mapIndexed { n, emoji ->
                                CustomAccessibilityAction("Send $emoji") {
                                    pull(n)
                                    true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { EmojiView(reactions.first(), FACE, Modifier.graphicsLayer { alpha = if (!can) 0.5f else if (lesson == 1) 0.3f else 1f }) }
                ChatStrip(
                    controller,
                    Modifier
                        .weight(1f)
                        .height(54.dp)
                        .asideFrom(1)
                        .patch()
                        .onGloballyPositioned { chatAt = it.boundsInRoot() }
                        .holds(lines, can && fit.isNotEmpty(), onTap = onChat) { n ->
                            fit.getOrNull(n)?.let(say)
                            settings.learned(1)
                        },
                    onChat, say,
                )
            }
            Box(Modifier.asideFrom(2)) { MicButton(controller, slide) }
        }

        // Laid over whatever is above the bar, which keeps its place.
        if (pinned || faces.held) Above { Faces(faces, reactions, pull, Modifier.align(Alignment.BottomStart)) }
        if (lines.held && fit.isNotEmpty()) Above { Presets(lines, fit, Modifier.align(Alignment.BottomEnd)) }
        if (lesson >= 0 && !busy) {
            Above { Lesson(lesson, demo, reactions, fit, onDone = { settings.learned(lesson) }) }
            HandView(hand, demo, from = { if (lesson == 0) faceAt else chatAt }, to = if (lesson == 0) 2 else (fit.size.coerceAtMost(LINES_TAUGHT) - 2).coerceAtLeast(0))
        }
        if (controller.hint != null && lesson < 0 && !lines.held && !faces.held) Above { HintView(controller, Modifier.align(Alignment.BottomEnd)) }
    }
}

/** The face that is held for the others. */
private val FACE = 48.dp

private const val TOO_FAST = "That was a lot at once. Wait a few seconds and send it again."

/** Something standing on top of the bar, without taking any room from it. */
@Composable
private fun BoxScope.Above(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.matchParentSize().wrapContentHeight(Alignment.Bottom, unbounded = true).padding(start = 10.dp, end = 10.dp, bottom = TALK + 6.dp),
        content = content,
    )
}

/** The long strip in the middle of the bar. It shows the last thing said. */
@Composable
private fun ChatStrip(controller: GameController, modifier: Modifier, onChat: () -> Unit, say: (String) -> Unit) {
    val session = controller.session
    val unread = watch(controller) { it.unread }
    val last = watch(controller) { it.session.chat.lastOrNull() }
    Row(
        modifier.padding(horizontal = 16.dp).clearAndSetSemantics {
            role = Role.Button
            contentDescription = if (unread > 0) "Chat, $unread new" else "Chat"
            onClick {
                onChat()
                true
            }
            customActions = controller.settings.lines.map { line ->
                CustomAccessibilityAction("Say $line") {
                    say(line)
                    true
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Chat", style = Type.Button, color = Ink.Iron)
        Spacer(Modifier.width(10.dp))
        Text(
            last?.let { "${if (it.seat == session.mySeat) "You" else session.nameOf(it.seat)}: ${it.text}" } ?: if (controller.settings.lines.isEmpty()) "" else "or hold",
            style = Type.Small,
            color = Ink.Iron.copy(alpha = if (last == null) 0.75f else 1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (unread > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                if (unread > 99) "99+" else "$unread",
                style = Type.Status,
                color = Ink.Ivory,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Ink.TableDeep).padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
    }
}

/** The reactions in a row: to slide along while the button is held, or to tap after it was tapped. */
@Composable
internal fun Faces(menu: HoldMenu, reactions: List<String>, onPull: (Int) -> Unit, modifier: Modifier) {
    Box(modifier.widthIn(max = 420.dp).fillMaxWidth()) {
        // Beside the faces and not round them: a patch keeps its picture, and would cut off a face that grows out of it.
        Box(Modifier.matchParentSize().patch(corner = 16.dp))
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            reactions.forEachIndexed { n, emoji ->
                val grown by animateFloatAsState(if (menu.over == n) 1.55f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                Box(
                    Modifier
                        .weight(1f)
                        .height(56.dp)
                        .choice(menu, n)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onPull(n) }
                        .clearAndSetSemantics { contentDescription = "Send $emoji" },
                    contentAlignment = Alignment.Center,
                ) {
                    // Up and out from under the fingertip.
                    EmojiView(
                        emoji, 40.dp,
                        Modifier.graphicsLayer {
                            scaleX = grown
                            scaleY = grown
                            translationY = -(grown - 1f) * 52.dp.toPx()
                        },
                    )
                }
            }
        }
    }
}

/** As many of the lines as there is room for, from the top down. Those nearest the thumb stay. */
@Composable
private fun linesFor(lines: List<String>, room: Dp): List<String> {
    val each = max(46.dp, LocalDensity.current.run { Type.Body.lineHeight.toDp() } + 18.dp)
    return lines.take(((room - 40.dp) / each).toInt().coerceAtLeast(1)).asReversed()
}

@Composable
internal fun Presets(menu: HoldMenu, lines: List<String>, modifier: Modifier) {
    val each = max(46.dp, LocalDensity.current.run { Type.Body.lineHeight.toDp() } + 18.dp)
    Column(modifier.width(IntrinsicSize.Max).patch(corner = 16.dp).padding(10.dp)) {
        lines.forEachIndexed { n, line ->
            val on = menu.over == n
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(each)
                    .choice(menu, n)
                    .then(if (on) Modifier.clip(RoundedCornerShape(10.dp)).background(Ink.TableLift) else Modifier)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(line, style = Type.Body, color = if (on) Ink.Ivory else Ink.Iron, fontWeight = if (on) FontWeight.Bold else null, maxLines = 1) }
        }
    }
}

/** An emoji as the phone draws it in any message. Its size does not follow the size of the text. */
@Composable
fun EmojiView(emoji: String, size: Dp, modifier: Modifier = Modifier) {
    val high = LocalDensity.current.run { (size * 0.80f).toSp() }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = high, lineHeight = high, softWrap = false, overflow = TextOverflow.Visible, modifier = Modifier.wrapContentSize(unbounded = true).clearAndSetSemantics {})
    }
}

/** What a player just said or reacted with, over their own corner of the board for a moment. Touches go through it. */
@Composable
fun BubbleView(controller: GameController, bubble: Bubble, name: String, seat: Int, modifier: Modifier = Modifier) {
    val pop = remember(bubble) { Animatable(0.4f) }
    LaunchedEffect(bubble) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "$name: ${bubble.emoji ?: bubble.text}"
                },
        ) {
            if (bubble.emoji != null) {
                EmojiView(bubble.emoji, 104.dp)
            } else if (bubble.note != null) {
                val playing = watch(controller) { it.playing == bubble.note }
                NoteView(
                    playing, false, { controller.heard }, bubble.note.note, Ink.TableDeep,
                    Modifier.width(136.dp).patch(thread = Dyes[seat].base).padding(horizontal = 14.dp),
                )
            } else {
                Text(
                    bubble.text,
                    style = Type.Small,
                    color = Ink.TableDeep,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.patch(thread = Dyes[seat].base).padding(horizontal = 14.dp, vertical = 11.dp),
                )
            }
        }
    }
}

/**
 * The chat, on a cloth of its own drawn up from the near edge of the table. The
 * match goes on above it. [notice] is what the player has to know meanwhile, if anything.
 */
@Composable
fun ChatPanel(controller: GameController, notice: String, draft: String, onDraft: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    DisposableEffect(controller) {
        controller.chatOpen(true)
        onDispose { controller.chatOpen(false) }
    }
    val session = controller.session
    val lines = watch(controller) { it.session.chat.toList() }
    val talk = watch(controller) { it.session.canTalk() }
    val list = rememberLazyListState()
    var tooFast by remember { mutableStateOf(false) }
    val slide = remember { Slide() }
    val recording = controller.recordingSince != 0L
    // The list hangs from the bottom, so its first item is the newest.
    LaunchedEffect(lines.lastOrNull()) { list.animateScrollToItem(0) }
    val send = {
        if (Chat.clean(draft) != null) {
            tooFast = !session.say(draft) && session.canTalk()
            if (!tooFast && session.canTalk()) onDraft("")
        }
    }

    Column(modifier.padding(horizontal = 6.dp).patch(Dye.KORA, Ink.Ivory, corner = 10.dp, inset = 6.dp).padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(notice, style = Type.Small, color = Ink.Iron, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            LinkButton("Close", onClose, ink = Ink.Iron)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
        ) {
            item { Spacer(Modifier.height(2.dp)) }
            items(lines.asReversed(), key = { "${it.seat} ${it.ref}" }) { Said(controller, it) }
            if (lines.isEmpty()) {
                item {
                    Text(
                        "Only the players at this table can read what you write, and it is gone when the game is closed.",
                        style = Type.Body,
                        color = Ink.Iron,
                    )
                }
            }
        }
        val trouble = if (!talk) "Not connected. You can write again when you are back at the table."
        else if (tooFast) TOO_FAST else null
        if (trouble != null) Text(trouble, style = Type.Small, fontWeight = FontWeight.Bold, color = Ink.Iron, modifier = Modifier.padding(top = 6.dp))
        val empty = draft.isEmpty()
        val quick = controller.settings.lines
        if (empty && talk && !recording && quick.isNotEmpty()) Quick(quick) { session.say(it).let { sent -> tooFast = !sent && session.canTalk() } }
        controller.hint?.let { HintView(controller, Modifier.padding(top = 8.dp)) }
        // The cloth itself is 24 dp from the side to here.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = clearOfEdge(end = true, already = 24.dp)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        onDraft(it.take(Chat.MAX))
                        tooFast = false
                    },
                    placeholder = { Text("Message", style = Type.Body, color = Ink.Iron.copy(alpha = 0.8f)) },
                    singleLine = true,
                    shape = Pill,
                    colors = onCloth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Over the box and not instead of it, or the keyboard would close under the thumb.
                if (recording) RecordingStrip(controller, slide, Modifier.matchParentSize())
            }
            Spacer(Modifier.width(10.dp))
            // There is nothing to send while nothing is written, so until then it is the microphone's place.
            if (empty) {
                MicButton(controller, slide, ink = Ink.Ivory, cloth = Dye.TABLE_LIFT)
            } else {
                OtherButton("Send", onClick = send, modifier = Modifier.width(92.dp), enabled = talk && Chat.clean(draft) != null)
            }
        }
    }
}

@Composable
private fun Said(controller: GameController, line: ChatLine) {
    val session = controller.session
    val name = if (line.seat == session.mySeat) "You" else session.nameOf(line.seat)
    val going = watch(controller) { it.session.isSending(line) }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Mark(line.seat)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (going) "$name, sending" else name, style = Type.Status, color = Dyes[line.seat].deep, maxLines = 1)
            if (line.note > 0) SaidAloud(controller, line) else Text(line.text, style = Type.Body, color = Ink.Iron)
        }
    }
}

/** A voice note in the chat, to be heard again, or for the first time by whoever was away. */
@Composable
private fun SaidAloud(controller: GameController, line: ChatLine) {
    val playing = watch(controller) { it.playing == line }
    val fetching = watch(controller) { it.fetching == line }
    val gone = watch(controller) { it.isGone(line) }
    if (gone) {
        Text("This voice note is no longer on the phone that made the game.", style = Type.Small, color = Ink.Iron)
        return
    }
    NoteView(
        playing, fetching, { controller.heard }, line.note, Ink.Iron,
        Modifier
            .widthIn(max = 260.dp)
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { controller.play(line) }
            .semantics { contentDescription = "Voice note, ${VoiceNote.seconds(line.note)} seconds. " + if (playing) "Stop" else "Play" },
    )
}

/** The lines most often said, to be tapped while nothing is being written. */
@Composable
private fun Quick(lines: List<String>, onSay: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(lines) { line ->
            Text(
                line,
                style = Type.Small,
                color = Ink.Iron,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Ink.Cotton)
                    .clickable(role = Role.Button) { onSay(line) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

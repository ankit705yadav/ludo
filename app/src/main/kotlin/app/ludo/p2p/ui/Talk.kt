package app.ludo.p2p.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ludo.p2p.game.Bubble
import app.ludo.p2p.game.GameController
import app.ludo.p2p.look.Studio
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.Face

private val Pill = RoundedCornerShape(12.dp)

/**
 * Under the cloth in a game with friends. The small round patch is for pulling
 * a face; the long strip is the chat, and shows the last thing said.
 */
@Composable
fun TalkBar(controller: GameController, onChat: () -> Unit) {
    controller.revision
    var choosing by rememberSaveable { mutableStateOf(false) }
    val session = controller.session
    val can = session.canTalk()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(52.dp),
        horizontalArrangement = Arrangement.spacedBy(if (choosing) 2.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (choosing) {
            // The faces take the place of the buttons, so the cloth never shifts.
            for (face in Face.entries) {
                Tap("Send ${face.says}", Modifier.weight(1f).fillMaxHeight(), can, onClick = {
                    session.react(face)
                    choosing = false
                }) { FacePatch(face, 48.dp) }
            }
            Tap("Close the faces", Modifier.weight(1f).fillMaxHeight(), onClick = { choosing = false }) {
                Text("\u2715", style = Type.Button, color = Ink.Quiet)
            }
        } else {
            Tap("Send a reaction", Modifier.alpha(if (can) 1f else 0.5f), can, onClick = { choosing = true }) {
                FacePatch(Face.LAUGH, 48.dp)
                Spacer(Modifier.width(8.dp))
                Text("React", style = Type.Button, color = Ink.Ivory)
                Spacer(Modifier.width(6.dp))
            }
            val unread = controller.unread
            val last = session.chat.lastOrNull()
            Tap(
                if (unread > 0) "Chat, $unread new" else "Chat",
                Modifier.weight(1f).fillMaxHeight().patch().padding(horizontal = 16.dp),
                onClick = onChat,
                arrangement = Arrangement.Start,
            ) {
                Text("Chat", style = Type.Button, color = Ink.Iron)
                Spacer(Modifier.width(12.dp))
                Text(
                    last?.let { "${if (it.seat == session.mySeat) "You" else session.nameOf(it.seat)}: ${it.text}" }.orEmpty(),
                    style = Type.Small,
                    color = Ink.Iron,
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
    }
}

/** Something to tap, with nothing drawn but what is put in it. */
@Composable
private fun Tap(
    says: String,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    arrangement: Arrangement.Horizontal = Arrangement.Center,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = says },
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One of the six faces, sewn. */
@Composable
fun FacePatch(face: Face, size: Dp, modifier: Modifier = Modifier) {
    val px = LocalDensity.current.run { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, face, px) { value = Studio.face(face.ordinal, px) }
    Box(modifier.size(size)) { image?.let { Image(it, null, Modifier.size(size)) } }
}

@Composable
private fun Key(says: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier
            .height(48.dp)
            .clip(Pill)
            .background(if (enabled) Ink.TableLift else Ink.TableDeep)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = says },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** What a player just said or pulled, over their own corner of the board for a moment. Touches go through it. */
@Composable
fun BubbleView(bubble: Bubble, name: String, seat: Int, modifier: Modifier = Modifier) {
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
                    contentDescription = "$name: ${bubble.face?.says ?: bubble.text}"
                },
        ) {
            val face = bubble.face
            if (face != null) {
                FacePatch(face, 112.dp)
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
 * The chat, in place of the board while it is open. The match goes on behind
 * it, so one line at the top keeps saying what it is waiting for.
 */
@Composable
fun ChatPanel(controller: GameController, notice: String, draft: String, onDraft: (String) -> Unit, onClose: () -> Unit) {
    controller.revision
    DisposableEffect(controller) {
        controller.chatOpen(true)
        onDispose { controller.chatOpen(false) }
    }
    val session = controller.session
    val lines = session.chat
    val list = rememberLazyListState()
    var tooFast by remember { mutableStateOf(false) }
    // The list hangs from the bottom, so its first item is the newest.
    LaunchedEffect(lines.lastOrNull()) { list.animateScrollToItem(0) }
    val send = {
        if (Chat.clean(draft) != null) {
            tooFast = !session.say(draft) && session.canTalk()
            if (!tooFast && session.canTalk()) onDraft("")
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        LinkButton("Back to the board", onClose)
        if (notice.isNotEmpty()) {
            Text(
                notice,
                style = Type.Body,
                color = if (session.isMyTurn()) Ink.Ivory else Ink.Quiet,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(Pill)
                    .background(if (session.isMyTurn()) Dyes[controller.viewSeat].deep else Ink.TableDeep)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            item { Spacer(Modifier.height(2.dp)) }
            items(lines.asReversed(), key = { "${it.seat} ${it.ref}" }) { Said(controller, it) }
            if (lines.isEmpty()) {
                item {
                    Text(
                        "Only the players at this table can read what you write, and it is gone when the game is closed.",
                        style = Type.Body,
                        color = Ink.Quiet,
                    )
                }
            }
        }
        val trouble = if (!session.canTalk()) "Not connected. You can write again when you are back at the table."
        else if (tooFast) "That was a lot at once. Wait a few seconds and send it again." else null
        if (trouble != null) Text(trouble, style = Type.Small, color = Ink.Alert, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    onDraft(it.take(Chat.MAX))
                    tooFast = false
                },
                placeholder = { Text("Message", style = Type.Body, color = Ink.Quiet) },
                singleLine = true,
                shape = Pill,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            val ready = session.canTalk() && Chat.clean(draft) != null
            Key("Send", Modifier.width(76.dp), ready, onClick = send) {
                Text("Send", style = Type.Button, color = if (ready) Ink.Ivory else Ink.Quiet)
            }
        }
    }
}

@Composable
private fun Said(controller: GameController, line: ChatLine) {
    val session = controller.session
    val name = if (line.seat == session.mySeat) "You" else session.nameOf(line.seat)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Mark(line.seat)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (session.isSending(line)) "$name, sending" else name,
                style = Type.Small,
                color = Dyes[line.seat].light,
                maxLines = 1,
            )
            Text(line.text, style = Type.Body, color = Ink.Ivory)
        }
    }
}

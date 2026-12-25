package app.ludo.p2p.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ludo.p2p.game.Bubble
import app.ludo.p2p.game.GameController
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.Face

private val Pill = RoundedCornerShape(14.dp)

/** Under the board in a game with friends: pull a face, or open the chat. */
@Composable
fun TalkBar(controller: GameController, onChat: () -> Unit) {
    controller.revision
    var choosing by rememberSaveable { mutableStateOf(false) }
    val can = controller.session.canTalk()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (choosing) 4.dp else 12.dp),
    ) {
        if (choosing) {
            // The faces take the place of the buttons, so the board never shifts.
            for (face in Face.entries) {
                Key("Send ${face.says}", Modifier.weight(1f), can, onClick = {
                    controller.session.react(face)
                    choosing = false
                }) { Text(face.emoji, fontSize = 24.sp) }
            }
            Key("Close the faces", Modifier.weight(1f), onClick = { choosing = false }) {
                Text("\u2715", style = Type.Button, color = Ink.Quiet)
            }
        } else {
            Key("Send a reaction", Modifier.weight(1f), can, onClick = { choosing = true }) {
                Text("React", style = Type.Button, color = if (can) Ink.Ivory else Ink.Quiet)
            }
            val unread = controller.unread
            Key(if (unread > 0) "Chat, $unread new" else "Chat", Modifier.weight(1f), onClick = onChat) {
                Text("Chat", style = Type.Button, color = Ink.Ivory)
                if (unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (unread > 99) "99+" else "$unread",
                        style = Type.Small,
                        color = Ink.TableDeep,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Ink.Cotton).padding(horizontal = 7.dp),
                    )
                }
            }
        }
    }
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
                Text(face.emoji, fontSize = 60.sp, lineHeight = 72.sp)
            } else {
                Text(
                    bubble.text,
                    style = Type.Small,
                    color = Ink.TableDeep,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(Pill)
                        .background(Ink.Ivory)
                        .border(2.dp, Dyes[seat].deep, Pill)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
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

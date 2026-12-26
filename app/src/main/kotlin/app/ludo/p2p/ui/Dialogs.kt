package app.ludo.p2p.ui

import android.graphics.Paint
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import app.ludo.p2p.data.Lines
import app.ludo.p2p.data.QrCode
import app.ludo.p2p.data.Reactions
import app.ludo.p2p.data.Settings
import app.ludo.p2p.look.Dye
import kotlin.math.floor
import ludo.core.net.Emoji
import ludo.core.net.Names

/** A question pinned over everything else on a piece of cloth of its own. */
@Composable
private fun Pinned(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .patch(Dye.KORA, Ink.Ivory, corner = 6.dp, inset = 8.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp, vertical = 24.dp),
        ) {
            Text(title, style = Type.Heading, color = Ink.Iron, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

/** A question with two answers. The one that changes nothing is the plain one. */
@Composable
fun Ask(title: String, text: String, yes: String, no: String, onAnswer: (Boolean) -> Unit) = Pinned(title, { onAnswer(false) }) {
    Text(text, style = Type.Body, color = Ink.Iron)
    Spacer(Modifier.height(20.dp))
    OtherButton(yes, onClick = { onAnswer(true) })
    Spacer(Modifier.height(6.dp))
    LinkButton(no, onClick = { onAnswer(false) }, modifier = Modifier.align(Alignment.CenterHorizontally), ink = Ink.Iron)
}

/** Asked once, before the first game with friends. Answers null when dismissed. */
@Composable
fun NameDialog(current: String?, onDone: (String?) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(current.orEmpty()) }
    val done = { if (typed.isNotBlank()) onDone(typed) }
    Pinned("Your name", { onDone(null) }) {
        Text("It is sewn to the cloth beside your corner, where your friends see it.", style = Type.Body, color = Ink.Iron)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it.take(Names.MAX) },
            singleLine = true,
            textStyle = Type.Name,
            colors = onCloth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { done() }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        )
        Spacer(Modifier.height(18.dp))
        OtherButton("Save name", onClick = done, enabled = typed.isNotBlank())
        Spacer(Modifier.height(6.dp))
        LinkButton("Cancel", onClick = { onDone(null) }, modifier = Modifier.align(Alignment.CenterHorizontally), ink = Ink.Iron)
    }
}

/** Colours for writing on cloth. */
@Composable
internal fun onCloth() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ink.Iron, unfocusedTextColor = Ink.Iron, cursorColor = Ink.Iron,
    focusedBorderColor = Ink.Iron, unfocusedBorderColor = Ink.Iron.copy(alpha = 0.7f),
    focusedContainerColor = Ink.Cotton, unfocusedContainerColor = Ink.Cotton,
    focusedLabelColor = Ink.Iron, unfocusedLabelColor = Ink.Iron, disabledTextColor = Ink.Iron,
)

/** One of the player's own lines for the chat. Answers with what was written, with nothing to remove it, or null when dismissed. */
@Composable
fun LineDialog(current: String?, onDone: (String?) -> Unit) {
    // Ready to be added to, with the cursor behind what is there.
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(current.orEmpty().let { TextFieldValue(it, TextRange(it.length)) }) }
    val fine = Lines.clean(typed.text) != null
    val done = { if (fine) onDone(typed.text) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Pinned(if (current == null) "A new line" else "Change this line", { onDone(null) }) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = if (it.text.length <= Lines.LONGEST) it else it.copy(text = it.text.take(Lines.LONGEST)) },
            singleLine = true,
            textStyle = Type.Body,
            colors = onCloth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { done() }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focus),
        )
        Spacer(Modifier.height(18.dp))
        OtherButton("Save line", onClick = done, enabled = fine)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (current != null) LinkButton("Remove line", onClick = { onDone("") }, ink = Ink.Iron)
            LinkButton("Cancel", onClick = { onDone(null) }, ink = Ink.Iron)
        }
    }
}

/** Another emoji for the place of [current]. Answers with it as soon as it is chosen, or null when dismissed. */
@Composable
fun ReactionDialog(current: String, onDone: (String?) -> Unit) = Pinned("Change $current", { onDone(null) }) {
    // An older phone does not have a picture for every one of them.
    val many = remember { Paint().let { p -> Reactions.MANY.filter(p::hasGlyph) } }
    var typed by rememberSaveable { mutableStateOf("") }
    for (row in many.chunked(6)) {
        Row(Modifier.fillMaxWidth()) {
            for (emoji in row) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (emoji == current) Modifier.background(Ink.Cotton) else Modifier)
                        .clickable(role = Role.Button) { onDone(emoji) }
                        .clearAndSetSemantics { contentDescription = emoji },
                    contentAlignment = Alignment.Center,
                ) { EmojiView(emoji, 34.dp) }
            }
            repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = typed,
        onValueChange = { text -> Emoji.first(text)?.let(onDone) ?: run { typed = text.take(Lines.LONGEST) } },
        label = { Text("Any other, from your keyboard") },
        supportingText = if (typed.isBlank()) null else { { Text("That is not an emoji.", style = Type.Small, color = Ink.Iron) } },
        singleLine = true,
        textStyle = Type.Body,
        colors = onCloth(),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(6.dp))
    LinkButton("Cancel", onClick = { onDone(null) }, modifier = Modifier.align(Alignment.CenterHorizontally), ink = Ink.Iron)
}

/** The sound switches, over a game that goes on. */
@Composable
fun SoundDialog(settings: Settings, voices: Boolean, onDone: () -> Unit) = Pinned("Sound", onDone) {
    SoundSwitches(settings, voices, ink = Ink.Iron, quiet = Ink.Iron)
    Spacer(Modifier.height(14.dp))
    OtherButton("Done", onClick = onDone)
}

/**
 * The invite for whoever is close enough to point a camera at it. Dark on
 * light, with nothing sewn over it and the lamp turned right up: a camera has
 * no patience with embroidery. [here] are those who have found their way in.
 */
@Composable
fun CodeDialog(link: String, here: List<String>, onDone: () -> Unit) = Dialog(onDismissRequest = onDone) {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        window?.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose {}
    }
    val code = remember(link) { QrCode(link) }
    Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color.White).verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Point your camera here", style = Type.Heading, color = Ink.TableDeep, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 18.dp).semantics { heading() })
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "The invite as a code for a camera" }) {
            // Whole pixels, or the edges blur.
            val field = floor(size.width / (code.size + 2 * QrCode.MARGIN))
            val from = floor((size.width - field * code.size) / 2)
            for (y in 0 until code.size) for (x in 0 until code.size) {
                if (code.isDark(x, y)) drawRect(Ink.TableDeep, Offset(from + x * field, from + y * field), Size(field, field))
            }
        }
        Text(
            if (here.isEmpty()) "Nobody has joined yet." else "Here now: ${here.joinToString()}",
            style = Type.Body, color = Ink.TableDeep, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        LinkButton("Close", onDone, ink = Ink.TableDeep)
    }
}

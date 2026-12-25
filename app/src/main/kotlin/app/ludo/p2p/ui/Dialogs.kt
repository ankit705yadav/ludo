package app.ludo.p2p.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.ludo.p2p.look.Dye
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

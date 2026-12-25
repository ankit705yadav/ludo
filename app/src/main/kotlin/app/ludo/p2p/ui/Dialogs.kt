package app.ludo.p2p.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import ludo.core.net.Names

/** A question with two answers. */
@Composable
fun Ask(title: String, text: String, yes: String, no: String, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        containerColor = Ink.TableLift,
        titleContentColor = Ink.Ivory,
        textContentColor = Ink.Ivory,
        title = { Text(title, style = Type.Heading) },
        text = { Text(text, style = Type.Body) },
        confirmButton = { LinkButton(yes, onClick = { onAnswer(true) }) },
        dismissButton = { LinkButton(no, onClick = { onAnswer(false) }) },
    )
}

/** Asked once, before the first game with friends. Answers null when dismissed. */
@Composable
fun NameDialog(current: String?, onDone: (String?) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(current.orEmpty()) }
    val done = { if (typed.isNotBlank()) onDone(typed) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        containerColor = Ink.TableLift,
        titleContentColor = Ink.Ivory,
        textContentColor = Ink.Ivory,
        title = { Text("Your name", style = Type.Heading) },
        text = {
            Column {
                Text("Your friends see this at the table.", style = Type.Body)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(Names.MAX) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { done() }),
                )
            }
        },
        confirmButton = { LinkButton("Save name", onClick = done) },
        dismissButton = { LinkButton("Cancel", onClick = { onDone(null) }) },
    )
}

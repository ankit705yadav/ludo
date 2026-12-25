package app.ludo.p2p.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Joining is one tap when the invite is on the clipboard. The text box is for
 * when it is not, for example when it was read out or typed across, and stays
 * out of the way until it is asked for.
 *
 * [onJoin] is given whatever text was found and answers with a sentence
 * explaining why it could not be used, or null when the game has started.
 */
@Composable
fun JoinScreen(onJoin: (String) -> String?, onBack: () -> Unit) {
    val context = LocalContext.current
    var typing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }

    Page("Back", onBack, "Join a game") {
        Text(
            "Ask your friend to tap Create game and send you the invite. Tap the link in it and the game opens. " +
                "Beside them, point your phone's camera at the code on their screen.",
            style = Type.Body,
            color = Ink.Quiet,
        )
        Spacer(Modifier.height(12.dp))
        Text("If the link does nothing, copy the whole message and paste it here.", style = Type.Body, color = Ink.Quiet)
        Spacer(Modifier.height(24.dp))
        MainButton("Paste invite", onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            problem = if (text.isNullOrBlank()) {
                "There is nothing copied yet. Copy the invite message, then tap Paste invite."
            } else {
                onJoin(text)
            }
        })
        problem?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, style = Type.Body, color = Ink.Alert)
        }
        Spacer(Modifier.height(20.dp))
        if (!typing) {
            LinkButton("Type the invite instead", onClick = { typing = true })
        } else {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = { Text("The invite", style = Type.Body, color = Ink.Iron) },
                singleLine = false,
                maxLines = 4,
                colors = onCloth(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OtherButton("Join with this invite", onClick = { problem = onJoin(typed) }, enabled = typed.isNotBlank())
        }
    }
}

package app.ludo.p2p.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ludo.p2p.data.Lines
import app.ludo.p2p.data.Reactions
import app.ludo.p2p.data.Settings
import app.ludo.p2p.data.Updater

@Composable
fun SettingsScreen(settings: Settings, updater: Updater, onBack: () -> Unit) = Page("Back", onBack, "Settings") {
    /** The line being written, or -1. */
    var writing by rememberSaveable { mutableIntStateOf(-1) }

    /** The reaction being changed, or -1. */
    var changing by rememberSaveable { mutableIntStateOf(-1) }

    Part("Sound") {
        SoundSwitches(settings, voices = true, ink = Ink.Ivory, quiet = Ink.Quiet)
    }
    Part("Your reactions", "They open when you tap or hold the emoji beside Chat during a game. Tap one to change it.") {
        Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 4.dp)) {
            settings.reactions.forEachIndexed { n, emoji ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { changing = n }
                        .clearAndSetSemantics { contentDescription = "Change $emoji" },
                    contentAlignment = Alignment.Center,
                ) { EmojiView(emoji, 42.dp) }
            }
        }
        if (settings.reactions != Reactions.FIRST) LinkButton("Put the first ones back", onClick = settings::firstReactions)
    }
    Part("Your lines", "They open when you hold Chat during a game. The first is nearest your thumb. Tap one to change or remove it.") {
        settings.lines.forEachIndexed { n, line ->
            Text(
                line,
                style = Type.Body,
                color = Ink.Ivory,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change") { writing = n }.padding(vertical = 11.dp),
            )
        }
        if (settings.lines.size < Lines.MOST) LinkButton("Add a line", onClick = { writing = settings.lines.size })
        if (settings.lines != Lines.FIRST) LinkButton("Put the first ones back", onClick = settings::firstLines)
    }
    Part(
        "New versions",
        "You have Ludo ${updater.version}. " + if (updater.looks) {
            "Once a day it asks GitHub whether there is a newer one. Nothing about you or your games is sent."
        } else {
            "It does not look for newer ones by itself."
        },
    ) {
        updater.answer?.let { Text(it, style = Type.Body, color = Ink.Ivory, modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        LinkButton("Look now", onClick = { updater.look(asked = true) })
        LinkButton(if (updater.looks) "Do not look by itself" else "Look once a day", onClick = { updater.allowLooking(!updater.looks) })
    }

    if (changing >= 0) {
        ReactionDialog(settings.reactions[changing]) { emoji ->
            if (emoji != null) settings.changeReaction(changing, emoji)
            changing = -1
        }
    }
    if (writing >= 0) {
        LineDialog(settings.lines.getOrNull(writing)) { text ->
            if (text != null) settings.changeLine(writing, text)
            writing = -1
        }
    }
}

@Composable
private fun Part(title: String, text: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
    Text(title, style = Type.Name, color = Ink.Ivory, modifier = Modifier.semantics { heading() })
    if (text != null) {
        Spacer(Modifier.height(2.dp))
        Text(text, style = Type.Body, color = Ink.Quiet)
    }
    Spacer(Modifier.height(4.dp))
    content()
}

/** What may be heard. The same two switches are in the settings and over a game. Round one phone there are no [voices]. */
@Composable
fun SoundSwitches(settings: Settings, voices: Boolean, ink: Color, quiet: Color) {
    Choice("Game sounds", "The die, the tokens and your turn", settings.sounds, settings::chooseSounds, ink, quiet)
    if (voices) Choice("Play voice notes by themselves", "Otherwise tap them in the chat", settings.aloud, settings::chooseAloud, ink, quiet)
}

@Composable
private fun Choice(title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit, ink: Color, quiet: Color) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.Body, color = ink)
        Text(text, style = Type.Small, color = quiet)
    }
    Spacer(Modifier.width(16.dp))
    Switch(
        on, onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Ink.TableDeep, checkedTrackColor = Ink.Cotton, checkedBorderColor = Ink.Iron,
            uncheckedThumbColor = Ink.Quiet, uncheckedTrackColor = Ink.TableLift, uncheckedBorderColor = Ink.Quiet,
        ),
    )
}

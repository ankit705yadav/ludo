package app.ludo.p2p.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ludo.p2p.data.Updater
import app.ludo.p2p.game.Lesson
import app.ludo.p2p.game.LessonView

/** The rules, shown on pieces of the real board wherever they can be, with a sentence or two for each. */
private val Rules = listOf<Triple<String, String, Lesson?>>(
    Triple("The aim", "Bring all four tokens once round the board and up your own column to the middle. The first to do it wins, and the rest play on.", null),
    Triple("Coming out", "A token leaves its yard only on a 6.", Lesson.OUT),
    Triple(
        "A turn",
        "Tap the die, then the token you want to move. A ring shows where each would land. If only one move is possible it is played for you.",
        null,
    ),
    Triple("Capturing", "Land where another colour stands and it goes back to its yard.", Lesson.CAPTURE),
    Triple("Safe squares", "Nobody can be captured on a square with a flower, or in a coloured column.", Lesson.SAFE),
    Triple("Getting home", "It takes the exact number. Each token that arrives becomes a petal.", Lesson.HOME),
    Triple("Rolling again", "A 6, a capture or a token getting home earns one more roll. A third 6 in a row counts for nothing and ends your turn.", null),
    Triple(
        "Playing with friends",
        "Tap Create game and send the invite through any chat app. Up to three friends copy it, open this app, tap Join game and then Paste invite. " +
            "Whoever made the game starts it, and their phone has to stay on.",
        null,
    ),
    Triple(
        "If someone goes away",
        "The game waits for them and carries on when they are back. Leaving with the Leave button is for good: that player takes the last place and the others play on.",
        null,
    ),
    Triple("Talking", "React shows a face over your corner of everyone's board, and Chat sends a message. Hold either one and slide to what you want to send. Hold the microphone to speak, and let go to send it. Only the players at the table see and hear any of it, and it is not kept.", null),
    Triple("Pass and play", "Lay the phone between you. Everyone has a die by their own corner, and only the one whose turn it is has it out.", null),
    Triple("The dice", "Every roll is made by two phones together, half each, and checked by all of them. Nobody can choose a number or see one coming.", null),
)

@Composable
fun HowToPlayScreen(updater: Updater, onBack: () -> Unit) = Page("Back", onBack, "How to play") {
    for ((title, text, lesson) in Rules) {
        Column(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
            Text(title, style = Type.Name, color = Ink.Ivory, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(2.dp))
            Text(text, style = Type.Body, color = Ink.Quiet)
            if (lesson != null) {
                Spacer(Modifier.height(12.dp))
                LessonView(lesson, Modifier.fillMaxWidth())
            }
        }
    }
    Text("New versions", style = Type.Name, color = Ink.Ivory, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(2.dp))
    Text(
        "You have Ludo ${updater.version}. " + if (updater.looks) {
            "Once a day it asks GitHub whether there is a newer one. Nothing about you or your games is sent."
        } else {
            "It does not look for newer ones by itself."
        },
        style = Type.Body,
        color = Ink.Quiet,
    )
    updater.answer?.let { Text(it, style = Type.Body, color = Ink.Ivory, modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    LinkButton("Look now", onClick = { updater.look(asked = true) })
    LinkButton(if (updater.looks) "Do not look by itself" else "Look once a day", onClick = { updater.allowLooking(!updater.looks) })
}

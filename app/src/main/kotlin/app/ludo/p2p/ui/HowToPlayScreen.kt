package app.ludo.p2p.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val Sections = listOf(
    "The aim" to "Bring your four tokens out of your yard, once round the board, and up your own column to the centre. " +
        "The first to get all four home wins, and the rest play on for the other places.",
    "A turn" to "Tap the die, then tap the token you want to move. It moves by exactly the number you rolled. " +
        "If only one move is possible it is played for you, and if there is none the turn passes.",
    "Coming out" to "A token leaves the yard only on a 6, and stands on your start square.",
    "Rolling again" to "A 6, a capture, or a token reaching home earns another roll. " +
        "It is one more roll, even if two of those happen at once. " +
        "But a third 6 in a row counts for nothing and ends your turn.",
    "Capturing" to "Land on a square where another colour stands and its tokens there go back to their yard. " +
        "There are no blocks: tokens may pass each other and stand together.",
    "Safe squares" to "Nobody can be captured on the four coloured start squares, the four squares with a star, " +
        "or in the coloured columns.",
    "Getting home" to "A token needs the exact number to reach the centre. If the roll is too high, it cannot move.",
    "Playing with friends" to "Tap Create game and send the invite through any chat app. " +
        "Up to three friends copy it, open this app, tap Join game and then Paste invite. " +
        "When everyone is in, whoever made the game starts it. Their phone runs the table, so it has to stay on.",
    "Talking" to "In a game with friends, React shows a face over your corner of everyone's board and Chat sends a message. " +
        "Only the players at the table see them, and they are not kept once the game is closed.",
    "Pass and play" to "Lay the phone between you. The die goes to the side of whoever's turn it is, " +
        "and the far side is turned round for the players sitting there.",
    "If someone goes away" to "The game waits for them and carries on when they are back. " +
        "Leaving with the Leave button is for good: that player takes the last place and the others play on.",
    "The dice" to "Every roll is made by two phones together, half each, and every phone checks it. " +
        "Nobody can choose a number or see one coming, not even whoever made the game.",
)

@Composable
fun HowToPlayScreen(onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink.Table)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        LinkButton("Back", onBack)
        Spacer(Modifier.height(12.dp))
        Text("How to play", style = Type.Heading, color = Ink.Ivory)
        for ((title, text) in Sections) {
            Spacer(Modifier.height(24.dp))
            Text(title, style = Type.Name, color = Ink.Cotton)
            Spacer(Modifier.height(6.dp))
            Text(text, style = Type.Body, color = Ink.Ivory)
        }
        Spacer(Modifier.height(24.dp))
    }
}

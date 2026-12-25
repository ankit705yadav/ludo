package app.ludo.p2p.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.ludo.p2p.game.StillCloth
import app.ludo.p2p.look.ClothPlan

@Composable
fun HomeScreen(
    name: String?,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onLocal: (Int) -> Unit,
    onHowTo: () -> Unit,
    onName: () -> Unit,
) {
    var counting by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().table().clipToBounds()) {
        // The cloth itself is the picture, thrown across the top corner of the table.
        val clearance = maxHeight * 0.34f
        val cell = LocalDensity.current.run { (maxWidth * 1.12f).toPx() } / ClothPlan.ACROSS
        StillCloth(
            ClothPlan(cell, 1.2f, 0),
            Modifier.align(Alignment.TopStart).offset(x = -maxWidth * 0.30f, y = -maxWidth * 0.92f).wrapContentSize(unbounded = true).rotate(14f),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.30f to Ink.Table.copy(alpha = 0f), 0.56f to Ink.Table),
            ),
        )
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Spacer(Modifier.height(clearance))
            Text("Ludo", style = Type.Title, color = Ink.Ivory)
            Spacer(Modifier.height(8.dp))
            Text(
                "Two to four friends, phone to phone, wherever you are. No account to make.",
                style = Type.Body,
                color = Ink.Quiet,
                modifier = Modifier.fillMaxWidth(0.9f),
            )
            Spacer(Modifier.height(28.dp))
            MainButton("Create game", onCreate)
            Spacer(Modifier.height(12.dp))
            OtherButton("Join game", onJoin)
            Spacer(Modifier.height(12.dp))
            OtherButton("Pass and play", onClick = { counting = true })
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkButton("How to play", onHowTo)
                LinkButton(if (name == null) "Set your name" else "Playing as $name", onName)
            }
        }
    }

    if (counting) {
        AlertDialog(
            onDismissRequest = { counting = false },
            containerColor = Ink.TableLift,
            titleContentColor = Ink.Ivory,
            textContentColor = Ink.Ivory,
            title = { Text("How many players?", style = Type.Heading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Everyone plays on this phone and passes it round.", style = Type.Body)
                    for (n in 2..4) {
                        OtherButton("$n players", onClick = {
                            counting = false
                            onLocal(n)
                        })
                    }
                }
            },
            confirmButton = {},
            dismissButton = { LinkButton("Cancel", onClick = { counting = false }) },
        )
    }
}

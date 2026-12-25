package app.ludo.p2p.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ludo.p2p.look.Dye

/** The one thing this screen most wants you to do: a label of bleached cloth, sewn on. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    ClothButton(text, onClick, modifier, enabled, Dye.BLEACHED, Ink.Iron, Ink.Iron, 60.dp)

/** The other things to do: cut from the table's own cloth, so they wait their turn. */
@Composable
fun OtherButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    ClothButton(text, onClick, modifier, enabled, Dye.TABLE_LIFT, Ink.Quiet, Ink.Ivory, 54.dp)

@Composable
private fun ClothButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, cloth: Int, thread: Color, ink: Color, height: Dp) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = height)
            // Pressed into the table.
            .graphicsLayer {
                scaleX = if (pressed) 0.975f else 1f
                scaleY = scaleX
                alpha = if (enabled) 1f else 0.45f
            }
            .patch(cloth, thread, corner = 7.dp)
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.Button, color = ink, textAlign = TextAlign.Center) }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, ink: Color = Ink.Ivory) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = ink),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) { Text(text, style = Type.Body, modifier = Modifier.underlined(if (ink == Ink.Ivory) Ink.Quiet else ink).padding(bottom = 5.dp)) }
}

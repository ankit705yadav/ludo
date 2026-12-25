package app.ludo.p2p.ui

import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The whole palette. The board is a stitched cotton cloth, the kind this game
 * was first played on, spread on an indigo table: the cloth is the bright
 * thing in the room. The four players are dye colours, and nothing else on
 * screen uses them, so a colour always means a person.
 */
object Ink {
    val Table = Color(0xFF1D2142)
    val TableDeep = Color(0xFF14172F)
    val TableLift = Color(0xFF2C3262)
    val Cotton = Color(0xFFF3E9D2)
    val CottonShade = Color(0xFFE4D6B4)
    val Thread = Color(0xFF8A7656)
    val Ivory = Color(0xFFF7F2E6)
    val Quiet = Color(0xFFAFB5D6)
    val Alert = Color(0xFFFFB59C)
}

/** One player's dye: the colour itself, a dark edge for it, and a tint readable on the table. */
class Dye(val base: Color, val deep: Color, val light: Color)

val Dyes = listOf(
    Dye(Color(0xFFC43D2B), Color(0xFF7E2013), Color(0xFFFF9C8A)),
    Dye(Color(0xFF2C8A57), Color(0xFF145233), Color(0xFF7FD6A6)),
    Dye(Color(0xFFE0A100), Color(0xFF8A6000), Color(0xFFFFD467)),
    Dye(Color(0xFF2B63BE), Color(0xFF163A78), Color(0xFF94BCFF)),
)

/**
 * Two system faces, so nothing has to ship with the app: condensed bold for
 * names and headings, and the regular face for sentences.
 */
private val Condensed = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))

object Type {
    val Title = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 72.sp, lineHeight = 68.sp, letterSpacing = (-1).sp)
    val Heading = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp)
    val Name = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 22.sp)
    val Button = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)
    val Body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
    val Small = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
}

private val Scheme = darkColorScheme(
    primary = Ink.Cotton,
    onPrimary = Ink.TableDeep,
    secondary = Ink.Ivory,
    onSecondary = Ink.TableDeep,
    background = Ink.Table,
    onBackground = Ink.Ivory,
    surface = Ink.TableLift,
    onSurface = Ink.Ivory,
    surfaceVariant = Ink.TableLift,
    onSurfaceVariant = Ink.Quiet,
    error = Ink.Alert,
    outline = Ink.Quiet,
)

@Composable
fun LudoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        typography = Typography(bodyLarge = Type.Body, bodyMedium = Type.Body, bodySmall = Type.Small, labelLarge = Type.Button),
        content = content,
    )
}

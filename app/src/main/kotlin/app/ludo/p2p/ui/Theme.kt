package app.ludo.p2p.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.ludo.p2p.R
import app.ludo.p2p.look.Dye as Vat

private fun paint(rgb: Int) = Color(0xFF000000.toInt() or rgb)

/**
 * The colours of the table and the cloth, from the one list in look/Dyes.kt.
 * The cloth is the bright thing in the room. The four players are dye colours,
 * and nothing else on screen uses them, so a colour always means a person.
 */
object Ink {
    val Table = paint(Vat.TABLE)
    val TableDeep = paint(Vat.TABLE_DEEP)
    val TableLift = paint(Vat.TABLE_LIFT)
    val Cotton = paint(Vat.BLEACHED)
    val Kora = paint(Vat.KORA)
    val Iron = paint(Vat.IRON)
    val Soot = paint(Vat.SOOT)
    val Rust = paint(Vat.RUST)
    val Ivory = paint(Vat.IVORY)
    val Quiet = paint(Vat.QUIET)
    val Alert = paint(Vat.ALERT)
}

/** One player's dye: the colour itself, taken up twice, and watered down to be read on the table. */
class Dye(val base: Color, val deep: Color, val light: Color)

val Dyes = List(4) { Dye(paint(Vat.base[it]), paint(Vat.deep[it]), paint(Vat.light[it])) }

/**
 * Khand, for names, headings and numbers. It is as narrow and sturdy as the
 * lettering stamped on a bale of cloth, and it has Devanagari, so every name at
 * the table is set with the same care. Sentences stay in the phone's own face.
 */
val Khand = FontFamily(Font(R.font.khand_semibold, FontWeight.SemiBold), Font(R.font.khand_bold, FontWeight.Bold))

object Type {
    val Title = TextStyle(fontFamily = Khand, fontWeight = FontWeight.Bold, fontSize = 80.sp, lineHeight = 74.sp, letterSpacing = (-1).sp)
    val Heading = TextStyle(fontFamily = Khand, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp)
    val Name = TextStyle(fontFamily = Khand, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 24.sp)
    val Button = TextStyle(fontFamily = Khand, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 25.sp)
    val Status = TextStyle(fontFamily = Khand, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 18.sp)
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

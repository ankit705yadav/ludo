package app.ludo.p2p.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.ludo.p2p.ui.Dyes
import app.ludo.p2p.ui.Ink
import kotlin.math.abs
import kotlin.math.sin

/** The other side's saucer, while the die is across the board. */
@Composable
fun EmptySaucer(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Ink.TableDeep, r * 0.94f, center)
        drawCircle(Ink.TableLift, r * 0.88f, center, style = Stroke(r * 0.05f))
    }
}

/**
 * The die in its saucer. The saucer takes the colour of whoever's turn it is,
 * and glows when a tap will roll.
 */
@Composable
fun DieView(controller: GameController, size: Dp, modifier: Modifier = Modifier) {
    controller.revision
    val can = controller.canRollNow()
    val stage = controller.stage
    Canvas(
        modifier
            .size(size)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = can, role = Role.Button) { controller.roll() }
            .semantics {
                contentDescription = when {
                    can -> "Roll the die"
                    stage.tumbling -> "The die is rolling"
                    stage.die in 1..6 -> "The die shows ${stage.die}"
                    else -> "The die"
                }
            },
    ) {
        controller.tick
        val over = stage.isIdle && controller.session.state?.isOver == true
        val dye = if (over) null else Dyes.getOrNull(controller.dieHolder)
        val r = this.size.minDimension / 2
        drawCircle(dye?.deep ?: Ink.TableLift, r * 0.94f, center)
        drawCircle(dye?.base ?: Ink.TableLift, r * 0.86f, center)
        if (controller.canRollNow()) {
            val pulse = 0.5f + 0.5f * sin(stage.clock * 5f)
            drawCircle(Ink.Ivory, r * (0.89f + 0.03f * pulse), center, style = Stroke(r * (0.05f + 0.06f * pulse)))
        }
        val side = r * 0.98f
        if (stage.tumbling) {
            // Faces flick by while it turns and bounces.
            val t = stage.clock
            val face = 1 + (t * 13f).toInt() % 6
            val bounce = abs(sin(t * 11f))
            rotate(t * 540f, center - Offset(0f, r * 0.14f * bounce)) {
                drawFace(face, center - Offset(0f, r * 0.14f * bounce), side * (0.9f + 0.08f * bounce), 1f)
            }
        } else {
            val settle = 1f - (stage.landing * 2.4f).coerceAtMost(1f)
            // Last turn's number fades back while the next player has yet to roll.
            val old = stage.isIdle && controller.session.canRoll() || stage.die == 0
            rotate(-50f * settle * settle) {
                drawFace(if (stage.die in 1..6) stage.die else 1, center, side * (1f + 0.16f * settle), if (old) 0.55f else 1f)
            }
        }
    }
}

private fun DrawScope.drawFace(n: Int, c: Offset, side: Float, strength: Float) {
    val corner = CornerRadius(side * 0.2f)
    val at = c - Offset(side / 2, side / 2)
    drawRoundRect(Ink.TableDeep.copy(alpha = 0.35f), at + Offset(0f, side * 0.06f), Size(side, side), corner)
    drawRoundRect(lerp(Ink.CottonShade, Ink.Ivory, strength), at, Size(side, side), corner)
    val d = side * 0.27f
    val pip = Ink.TableDeep.copy(alpha = strength)
    fun dot(x: Int, y: Int) = drawCircle(pip, side * 0.095f, c + Offset(x * d, y * d))
    if (n % 2 == 1) dot(0, 0)
    if (n >= 2) {
        dot(-1, 1)
        dot(1, -1)
    }
    if (n >= 4) {
        dot(-1, -1)
        dot(1, 1)
    }
    if (n == 6) {
        dot(-1, 0)
        dot(1, 0)
    }
}

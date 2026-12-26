package app.ludo.p2p.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.ludo.p2p.game.GameController
import app.ludo.p2p.game.watch
import kotlinx.coroutines.delay
import ludo.core.net.VoiceNote

/** How far to the left the finger has to go to throw a recording away, in dp. */
private const val AWAY = 110f

/** Where the finger is on that way, shared between the button that feels it and the strip that shows it. */
class Slide {
    /** 0 where the recording began, 1 where it is thrown away. */
    var away by mutableFloatStateOf(0f)
}

/**
 * The microphone. It is held while speaking; letting go sends, and sliding to
 * the left first throws it away. With a screen reader it is tapped to begin and
 * tapped again to send.
 *
 * It takes the room of the circle, but feels a finger well outside it: a thumb
 * comes at it from the side and without looking. [edge] is how far it is to the
 * edge of the screen, all of which is part of the button.
 */
@Composable
fun MicButton(controller: GameController, slide: Slide, edge: Dp, ink: Color = Ink.Iron, cloth: Int = app.ludo.p2p.look.Dye.BLEACHED) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val view = LocalView.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Refused for good, the phone does not ask again and only its settings can change it.
        val forGood = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        controller.tell(
            when {
                granted -> "Now hold it to record, and let go to send."
                forGood -> "Ludo may not use the microphone. Tap here to change that in the phone's settings."
                else -> "Voice notes need the microphone. Everything else works without."
            },
            settings = forGood,
        )
    }
    /** True once there is a recording under way. */
    val begin by rememberUpdatedState {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            controller.startRecording()
        } else {
            ask.launch(Manifest.permission.RECORD_AUDIO)
            false
        }
    }
    val can = watch(controller) { it.session.canTalk() }
    val recording = controller.recordingSince != 0L
    Box(
        Modifier
            .layout { measurable, _ ->
                val it = measurable.measure(Constraints.fixed((BESIDE + MIC + edge).roundToPx(), (MIC + ABOVE * 2).roundToPx()))
                layout(MIC.roundToPx(), MIC.roundToPx()) { it.place(-BESIDE.roundToPx(), -ABOVE.roundToPx()) }
            }
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = if (recording) "Send the voice note" else "Record a voice note"
                onClick {
                    if (controller.recordingSince == 0L) return@onClick begin()
                    controller.finishRecording()
                    true
                }
            }
            .pointerInput(controller) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    slide.away = 0f
                    if (!begin()) return@awaitEachGesture
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    var ended = false
                    try {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            slide.away = ((down.position.x - c.position.x) / (AWAY * density)).coerceIn(0f, 1f)
                            val up = c.changedToUp()
                            c.consume()
                            if (slide.away >= 1f) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                break
                            }
                            if (up) {
                                ended = true
                                controller.finishRecording()
                                break
                            }
                        }
                    } finally {
                        // Slid away, or the finger was taken from us.
                        if (!ended) controller.cancelRecording()
                        slide.away = 0f
                    }
                }
            },
    ) {
        Box(
            Modifier
                .offset(BESIDE, ABOVE)
                .size(MIC)
                .graphicsLayer {
                    scaleX = if (recording) 1.15f else 1f
                    scaleY = scaleX
                    alpha = if (can) 1f else 0.5f
                }
                .patch(cloth, ink, corner = MIC / 2, inset = 5.dp),
            contentAlignment = Alignment.Center,
        ) { Canvas(Modifier.size(28.dp)) { microphone(ink) } }
    }
}

/** The circle that is seen of the microphone, and how far beyond it a finger is felt. */
private val MIC = 60.dp
private val BESIDE = 14.dp
private val ABOVE = 8.dp

private fun DrawScope.microphone(ink: Color) {
    val u = size.width / 24f
    val line = Stroke(2.2f * u, cap = StrokeCap.Round)
    drawRoundRect(ink, Offset(8.4f * u, 1.5f * u), Size(7.2f * u, 12.6f * u), CornerRadius(3.6f * u))
    drawPath(Path().apply { arcTo(Rect(5f * u, 3.6f * u, 19f * u, 17.6f * u), 0f, 180f, true) }, ink, style = line)
    drawLine(ink, Offset(12f * u, 17.8f * u), Offset(12f * u, 21.6f * u), line.width, StrokeCap.Round)
    drawLine(ink, Offset(8.4f * u, 22f * u), Offset(15.6f * u, 22f * u), line.width, StrokeCap.Round)
}

/** What takes the place of the buttons while a note is recorded: that it is heard, for how long, and the way out. */
@Composable
fun RecordingStrip(controller: GameController, slide: Slide, modifier: Modifier = Modifier) {
    val since = controller.recordingSince
    val ms by produceState(0L, since) {
        while (since != 0L) {
            value = SystemClock.elapsedRealtime() - since
            delay(50)
        }
    }
    val left = ((VoiceNote.MAX_MS - ms + 999) / 1000).coerceAtLeast(0)
    Row(
        modifier.patch().padding(horizontal = 14.dp).semantics(mergeDescendants = true) { contentDescription = "Recording" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(26.dp)) {
            // Read here, so that only the dot is drawn again and not the row.
            ms
            val r = size.width / 2
            drawCircle(RECORDING.copy(alpha = 0.28f), r * (0.45f + 0.55f * controller.recordingLevel))
            drawCircle(RECORDING, r * 0.42f)
        }
        Spacer(Modifier.width(8.dp))
        Text(clock(ms), style = Type.Button, color = Ink.Iron)
        Text(
            if (left <= 5) "$left s left" else "\u25C2 Slide to cancel",
            style = Type.Small,
            color = Ink.Iron,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f).graphicsLayer {
                translationX = -slide.away * 28.dp.toPx()
                alpha = 1f - 0.7f * slide.away
            },
        )
    }
}

/** Red as on any recorder. It is no player's: theirs are never without their mark. */
private val RECORDING = Color(0xFFD0342C)

internal fun clock(ms: Long): String = "${ms / 60_000}:${"%02d".format(ms / 1000 % 60)}"

/** One line of help over the buttons. */
@Composable
fun HintView(controller: GameController, modifier: Modifier = Modifier) {
    val hint = controller.hint ?: return
    val context = LocalContext.current
    Text(
        hint.text,
        style = Type.Small,
        color = Ink.Iron,
        modifier = modifier
            .widthIn(max = 420.dp)
            .patch()
            .then(
                if (hint.settings) Modifier.clickable(role = Role.Button) {
                    controller.hintTaken()
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
                } else Modifier,
            )
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** A voice note: whether it is playing, how far it has got, and how long it is. */
@Composable
fun NoteView(playing: Boolean, waiting: Boolean, heard: () -> Float, ms: Int, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(22.dp).alpha(if (waiting) 0.4f else 1f)) {
            if (playing) {
                val w = size.width * 0.26f
                for (x in listOf(size.width * 0.16f, size.width * 0.58f)) drawRoundRect(ink, Offset(x, size.height * 0.12f), Size(w, size.height * 0.76f), CornerRadius(w * 0.3f))
            } else {
                val mark = Path().apply {
                    moveTo(size.width * 0.2f, size.height * 0.08f)
                    lineTo(size.width * 0.92f, size.height * 0.5f)
                    lineTo(size.width * 0.2f, size.height * 0.92f)
                    close()
                }
                drawPath(mark, ink)
            }
        }
        Spacer(Modifier.width(10.dp))
        Spacer(
            Modifier.weight(1f).height(20.dp).drawBehind {
                val y = size.height / 2
                val thread = 3.dp.toPx()
                // Stitches still to come, and those already pulled tight.
                tacked(ink.copy(alpha = 0.35f), y, 0f, size.width, thread)
                val done = heard()
                if (playing && done > 0f) drawLine(ink, Offset(0f, y), Offset(size.width * done, y), thread * 1.4f, StrokeCap.Round)
            },
        )
        Spacer(Modifier.width(10.dp))
        Text(clock(VoiceNote.seconds(ms) * 1000L), style = Type.Status, color = ink)
    }
}

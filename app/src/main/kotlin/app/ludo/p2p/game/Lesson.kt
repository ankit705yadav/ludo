package app.ludo.p2p.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.ludo.p2p.look.ClothPlan
import app.ludo.p2p.look.rememberCloth
import app.ludo.p2p.look.rememberKit
import app.ludo.p2p.ui.Ink
import kotlinx.coroutines.delay
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME as AT_HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** One rule shown by a single move on a corner of the real board, made by the real rules. */
enum class Lesson(val says: String, val die: Int, private val mine: List<Int>, private val theirs: List<Int>) {
    OUT("A red token comes out of its yard on a 6.", 6, listOf(YARD, YARD, YARD, YARD), listOf(YARD, YARD, YARD, YARD)),
    CAPTURE("A red token lands on a green one, which goes back to its yard.", 3, listOf(1, YARD, YARD, YARD), listOf(43, YARD, YARD, YARD)),
    SAFE("A red token joins a green one on a square with a flower. Nobody is sent back.", 3, listOf(5, YARD, YARD, YARD), listOf(47, YARD, YARD, YARD)),
    HOME("A red token gets home with the exact number, and its petal is sewn.", 3, listOf(53, AT_HOME, YARD, YARD), listOf(AT_HOME, YARD, YARD, YARD));

    fun before(): GameState = Rules.newMatch(1L, Rules.seatsFor(4)).also { s ->
        for (t in 0 until TOKENS) {
            s.tokens[t] = mine[t]
            s.tokens[TOKENS + t] = theirs[t]
        }
        s.phase = Phase.MOVE
        s.die = die
    }

    /** What the eye should be on. */
    val focus: Pair<Float, Float> get() = when (this) {
        OUT -> 4.6f to 12.2f
        CAPTURE -> 6.0f to 10.2f
        SAFE -> 3.6f to 8.9f
        HOME -> 7.5f to 8.6f
    }
}

/** Plays once when it comes into view, and again when tapped. After that it lies still. */
@Composable
fun LessonView(lesson: Lesson, modifier: Modifier = Modifier) {
    val stage = remember(lesson) { Stage { _, _ -> } }
    val scene = remember(lesson) { Scene(stage) }
    val start = remember(lesson) { lesson.before() }
    var tick by remember { mutableLongStateOf(0L) }
    var seen by remember { mutableStateOf(false) }
    var times by remember { mutableIntStateOf(0) }
    val measurer = rememberTextMeasurer()

    LaunchedEffect(lesson, seen, times) {
        stage.jumpTo(start)
        scene.follow(0, NOBODY, true)
        tick++
        if (!seen) return@LaunchedEffect
        delay(700)
        val done = Rules.apply(start, Event.Move(0, 0)) ?: return@LaunchedEffect
        stage.play(done.effects, done.state)
        var last = 0L
        do withFrameNanos { now ->
            // Slower than in a game, because it is there to be watched.
            val elapsed = if (last == 0L) 0L else ((now - last) * 0.6f).toLong().coerceAtMost(50_000_000L)
            last = now
            stage.onFrame(elapsed)
            scene.follow(elapsed, NOBODY, true)
            tick++
        } while (!stage.isIdle || scene.isMoving)
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val across = 11.6f
        val cell = density.run { (minOf(maxWidth, 460.dp).toPx() / across).toInt().toFloat() }
        val plan = remember(cell) { ClothPlan(cell, 0.5f, 0) }
        val sewn by rememberCloth(plan, setOf(0, 1, 2, 3), 7L)
        val kit by rememberKit(cell)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(density.run { (cell * 5.6f).toDp() })
                .clip(RoundedCornerShape(6.dp))
                .background(Ink.Kora)
                .onGloballyPositioned { if (!seen && it.boundsInWindow().height > it.size.height * 0.8f) seen = true }
                .clickable(onClickLabel = "Show it again") { times++ }
                .semantics { contentDescription = lesson.says },
        ) {
            tick
            val cloth = sewn ?: return@Canvas
            val things = kit ?: return@Canvas
            val eye = lesson.focus.let { (x, y) -> plan.at(x, y) }
            // Never past the edge of the cloth.
            val x = eye.x.coerceIn(size.width / 2, plan.width - size.width / 2)
            translate(size.width / 2 - x, size.height / 2 - eye.y) {
                drawCloth(cloth, plan)
                drawMatch(stage, scene, start, emptyList(), false, plan, things, cloth, measurer, withDie = false)
            }
            drawSmallDie(things, lesson.die, size.width - cell * 1.35f, cell * 1.3f, cell)
        }
    }
}


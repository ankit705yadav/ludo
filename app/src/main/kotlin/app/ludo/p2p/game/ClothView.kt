package app.ludo.p2p.game

import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import app.ludo.p2p.R
import app.ludo.p2p.audio.Sound
import app.ludo.p2p.data.Mode
import app.ludo.p2p.look.ClothPainter
import app.ludo.p2p.look.ClothPlan
import app.ludo.p2p.look.Dye
import app.ludo.p2p.look.Kit
import app.ludo.p2p.look.Place
import app.ludo.p2p.look.Sewn
import app.ludo.p2p.look.Studio
import app.ludo.p2p.look.dusk
import app.ludo.p2p.look.ease
import app.ludo.p2p.look.rememberCloth
import app.ludo.p2p.look.rememberKit
import app.ludo.p2p.look.toImage
import app.ludo.p2p.ui.Dyes
import app.ludo.p2p.ui.Ink
import app.ludo.p2p.ui.Type
import app.ludo.p2p.ui.sewnLine
import app.ludo.p2p.ui.tacked
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import ludo.core.rules.Board
import ludo.core.rules.Cell
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.OFF
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/**
 * The pieces of one player on one square. They are always at the same step
 * there, so any of them stands for all: [token] is the first, [count] how many.
 */
private class Pile(
    val seat: Int, val token: Int, val count: Int, val x: Float, val y: Float, val scale: Float, val outX: Float = 1f, val outY: Float = -1f,
)

/** Where every piece is right now, except one in the air and those already home. */
private fun piles(plan: ClothPlan, stage: Stage): List<Pile> {
    val out = ArrayList<Pile>()
    val squares = LinkedHashMap<Cell, ArrayList<IntArray>>()
    val u = plan.cell
    for (seat in 0 until SEATS) for (token in 0 until TOKENS) {
        if (seat * TOKENS + token == stage.flight?.piece) continue
        when (val at = stage.shown[seat * TOKENS + token]) {
            OFF, HOME -> {}
            YARD -> plan.nest(seat, token).let { out += Pile(seat, token, 1, it.x, it.y, 1f) }
            else -> {
                val here = squares.getOrPut(Board.cell(seat, at)) { ArrayList() }
                val mine = here.firstOrNull { it[0] == seat }
                if (mine != null) mine[2]++ else here += intArrayOf(seat, token, 1)
            }
        }
    }
    for ((cell, here) in squares) {
        val c = plan.centre(cell)
        here.forEachIndexed { i, (seat, token, count) ->
            val (dx, dy, scale) = when (here.size) {
                1 -> Triple(0f, 0f, 1f)
                2 -> if (i == 0) Triple(-0.25f, -0.25f, 0.84f) else Triple(0.25f, 0.25f, 0.84f)
                else -> Triple(if (i % 2 == 0) -0.40f else 0.40f, if (i < 2) -0.40f else 0.40f, 0.74f)
            }
            // The count sits on the outer side, clear of its neighbours.
            out += Pile(seat, token, count, c.x + dx * u, c.y + dy * u, scale, if (dx < 0) -1f else 1f, if (here.size > 2 && dy > 0) 1f else -1f)
        }
    }
    return out
}

/** Where a piece on its way home is let go: over the petal it is about to become. */
private fun homeSpot(plan: ClothPlan, seat: Int, sewn: Int): Place {
    val a = ClothPainter.petalTurn(plan.quarter(seat), sewn.coerceIn(0, TOKENS - 1))
    val r = 0.85f * plan.cell
    return plan.middle.let { Place(it.x + sin(a) * r, it.y - cos(a) * r) }
}

/**
 * The cloth on the table with the match on it: names, pieces, light and die.
 * It is as large as [plan] says, and its fringe and shadow hang outside that.
 */
@Composable
fun ClothView(controller: GameController, plan: ClothPlan, modifier: Modifier = Modifier, closing: Boolean = false, onClosed: () -> Unit = {}) {
    val table = watch(controller) { it.session.state?.let { s -> Setting((0 until SEATS).filter { n -> s.inGame[n] }.toSet(), borderSeed(s.matchId, s.game)) } } ?: return
    val sewn by rememberCloth(plan, table.seats, table.border)
    val kit by rememberKit(plan.cell)
    val px = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val local = controller.mode == Mode.LOCAL

    // Unrolled once for each match, and rolled up again when it is over.
    val open = remember(controller) { Animatable(if (controller.laid) 1f else 0f) }
    val dyed = remember(controller) { Animatable(if (controller.laid) 1f else 0f) }
    val ready = sewn != null && kit != null
    var screen by remember { mutableStateOf(Rect.Zero) }
    val view = LocalView.current
    val linen by produceState<ImageBitmap?>(null, px.density) { value = Studio.linen(px.density) }
    LaunchedEffect(controller, ready, closing) {
        if (closing) {
            controller.hear(Sound.ROLLUP)
            open.animateTo(0f, tween(440, easing = FastOutLinearInEasing))
            onClosed()
        } else if (ready && !controller.laid) {
            controller.hear(Sound.UNROLL)
            open.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
            controller.laid = true
            dyed.animateTo(1f, tween(760, easing = LinearEasing))
        }
    }

    Box(modifier.size(px.run { plan.width.toDp() }, px.run { plan.height.toDp() })
        // Where the screen is, as seen from the cloth.
        .onGloballyPositioned { at -> at.positionInWindow().let { screen = Rect(-it.x, -it.y, view.rootView.width - it.x, view.rootView.height - it.y) } }
        .unrolled(plan, { screen }, { kit?.roll }) { if (ready) open.value else 0f }) {
        Canvas(Modifier.fillMaxSize()) {
            // Once it lies flat the screen itself is cloth: see GameScreen.
            if (open.value < 1f) linen?.let { drawRect(ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)), screen.topLeft, screen.size) }
            sewn?.let { drawCloth(it, plan) }
            if (dyed.value < 1f) drawUndyed(plan, table.seats, dyed.value)
        }
        // Nobody sets the pieces out before the cloth is ready for them.
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            alpha = ((dyed.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
            // The shade reaches past this box, and must not be cut off at its edge while it fades in.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }) {
            controller.tick
            val things = kit
            if (things != null && sewn != null) {
                drawMatch(controller.stage, controller.scene, state(controller) ?: return@Canvas, controller.movable(), controller.canRollNow(), plan, things, sewn!!, measurer, wide = local)
            }
        }
        for (n in 0 until SEATS) {
            val seat = (plan.view + n) % SEATS
            val near = n == 0 || n == 3
            val left = n < 2
            // Two dice lying between two names leave less for each of them.
            val room = if (plan.sharesEdge(seat, table.seats)) ROOM_SHARED else ROOM
            val wide = px.run { (room * plan.cell).toDp() }
            val high = px.run { (ClothPlan.ROW * plan.cell).toDp() }
            NameTag(
                controller, seat, plan, room,
                // The far side of a shared phone is read from the far side, so its left is our right.
                alignEnd = if (local && !near) left else !left,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (if (left) EDGE * plan.cell else plan.width - (EDGE + room) * plan.cell).roundToInt(),
                            (plan.rowCentre(near) - ClothPlan.ROW / 2 * plan.cell).roundToInt(),
                        )
                    }
                    .size(wide, high)
                    .then(if (local && !near) Modifier.rotate(180f) else Modifier),
            )
        }
        BoardTouch(controller, plan)
        DieTouch(controller, plan, table.seats)
    }
}

/**
 * As much of the cloth as is [open], from 0 to 1. The rest is on the roll, which
 * travels away from the nearest player and gets thinner as it goes.
 */
private fun Modifier.unrolled(plan: ClothPlan, screen: () -> Rect, roll: () -> ImageBitmap?, open: () -> Float): Modifier = drawWithContent {
    val p = open()
    if (p >= 1f) return@drawWithContent drawContent()
    val whole = screen()
    // The roll waits in sight, just above the near edge of the screen.
    val end = whole.bottom - 1.6f * plan.cell
    val edge = end - (end - whole.top + 2 * plan.cell) * p
    if (p > 0f) clipRect(whole.left, edge, whole.right, whole.bottom) { this@drawWithContent.drawContent() }
    val image = roll() ?: return@drawWithContent
    // The last of it lies flat instead of vanishing.
    val thick = (0.35f + 0.65f * kotlin.math.sqrt(1 - p)) * (((1 - p) / 0.06f).coerceAtMost(1f))
    withTransform({
        translate(plan.width / 2 - image.width / 2f, edge - image.height * thick * 0.52f)
        scale(1f, thick, Offset.Zero)
    }) { drawImage(image) }
}

/** The corners before the dye has taken: it spreads from the four nests until it meets itself. */
private fun DrawScope.drawUndyed(plan: ClothPlan, seats: Set<Int>, taken: Float) {
    val u = plan.cell
    val half = ClothPlan.YARD_HALF * u
    for (seat in seats) {
        val c = plan.yard(seat)
        val spread = Path().apply {
            for (t in 0 until TOKENS) plan.nest(seat, t).let { n ->
                // No two drops spread alike.
                val reach = ease(taken * 1.25f - 0.08f * ((t * 7 + seat * 3) % 4)) * 3.3f * u
                if (reach > 0f) addOval(Rect(n.x - reach * 1.06f, n.y - reach * 0.94f, n.x + reach * 1.06f, n.y + reach * 0.94f))
            }
        }
        clipPath(spread, ClipOp.Difference) {
            drawRoundRect(Ink.Kora, Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(u * 0.34f), alpha = 0.94f)
        }
    }
}

/** Who the cloth is laid for, and which one it is. */
private data class Setting(val seats: Set<Int>, val border: Long)

/**
 * Something worked out from the match, refreshed with every event but telling
 * the screen only when it has really changed. Events can come many times a
 * second, and most of them change nothing about any one part of it.
 */
@Composable
internal fun <T> watch(controller: GameController, what: (GameController) -> T): T {
    val value = remember(controller) {
        derivedStateOf(structuralEqualityPolicy()) {
            controller.revision
            what(controller)
        }
    }
    return value.value
}

/** Another game of the same match gets another border. */
fun borderSeed(matchId: Long, game: Int): Long = matchId * 31 + game

private const val EDGE = 0.55f

/** How much of the row a name may take, leaving the die its place. */
private const val ROOM = 5.55f
private const val ROOM_SHARED = 4.45f

// --------------------------------------------------------------- touching it

@Composable
private fun BoardTouch(controller: GameController, plan: ClothPlan) {
    val px = LocalDensity.current
    val movable = watch(controller) { it.movable() }
    val said = watch(controller, ::describe)
    Box(
        Modifier
            .offset { IntOffset(0, plan.boardTop.roundToInt()) }
            .size(px.run { plan.width.toDp() }, px.run { (Board.GRID * plan.cell).toDp() })
            .semantics {
                contentDescription = said
                customActions = movable.map { t ->
                    val at = controller.session.state!!.let { it.token(it.toMove, t) }
                    val from = if (at == YARD) "in the yard" else "on step ${at + 1} of ${HOME + 1}"
                    CustomAccessibilityAction("Move token ${t + 1}, $from") {
                        controller.move(t)
                        true
                    }
                }
            }
            .pointerInput(controller, plan) {
                detectTapGestures { tap ->
                    val state = controller.session.state ?: return@detectTapGestures
                    val can = controller.movable()
                    val x = tap.x
                    val y = tap.y + plan.boardTop
                    fun away(p: Pile) = (p.x - x) * (p.x - x) + (p.y - y) * (p.y - y)
                    // Only pieces that can move are worth hitting, so a tap
                    // anywhere on or beside a pile finds the right one.
                    piles(plan, controller.stage)
                        .filter { it.seat == state.toMove && it.token in can }
                        .minByOrNull(::away)
                        ?.takeIf { away(it) < (plan.cell * 1.35f).let { r -> r * r } }
                        ?.let { controller.move(it.token) }
                }
            },
    )
}

@Composable
private fun DieTouch(controller: GameController, plan: ClothPlan, seats: Set<Int>) {
    val px = LocalDensity.current
    val can = watch(controller) { it.canRollNow() }
    val holder = watch(controller) { it.dieHolder }
    if (holder == NOBODY) return
    val at = plan.dieSpot(holder, seats, controller.mode == Mode.LOCAL)
    val said = watch(controller) {
        when {
            it.canRollNow() -> "Roll the die"
            it.stage.tumbling -> "The die is rolling"
            it.stage.die in 1..6 -> "The die shows ${it.stage.die}"
            else -> "The die"
        }
    }
    val wide = 2.86f * plan.cell
    val high = ClothPlan.ROW * plan.cell
    Box(
        Modifier
            .offset { IntOffset((at.x - wide / 2).roundToInt(), (at.y - high / 2).roundToInt()) }
            .size(px.run { wide.toDp() }, px.run { high.toDp() })
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = can, role = Role.Button) { controller.roll() }
            .semantics {
                contentDescription = said
            },
    )
}

private fun describe(controller: GameController): String {
    val s = controller.session.state ?: return "Ludo board"
    return "Ludo board. " + controller.session.players.filter { it.seat >= 0 && s.isPlaying(it.seat) }.joinToString(" ") { p ->
        val at = (0 until TOKENS).map { s.token(p.seat, it) }
        "${p.name}, ${COLOUR_NAMES[p.seat]}: ${at.count { it == HOME }} home, ${at.count { it == YARD }} in the yard."
    }
}

// --------------------------------------------------------------------- names

/** A player's name, sewn to the cloth beside their corner in thread of their own dye. */
@Composable
private fun NameTag(controller: GameController, seat: Int, plan: ClothPlan, wide: Float, alignEnd: Boolean, modifier: Modifier) {
    val (name, home, turn, gone, line) = watch(controller) { standing(it, seat) } ?: return
    val shared = controller.mode == Mode.LOCAL
    val context = LocalContext.current
    val density = LocalDensity.current
    val thread = Dyes[seat].base
    val height = min(density.run { Type.Name.fontSize.toPx() } * 1.5f, plan.cell * (if (line == null) 1.6f else 1.3f))
    val room = (wide - 0.25f) * plan.cell
    val sewn by produceState<ImageBitmap?>(null, name, height, room, seat) {
        val face = ResourcesCompat.getFont(context, R.font.khand_bold) ?: Typeface.DEFAULT_BOLD
        value = Studio.words(name, face, height, room, Dye.deep[seat])
    }
    Column(
        modifier.semantics(mergeDescendants = true) {
            contentDescription = "$name, ${COLOUR_NAMES[seat]}, ${line ?: "$home home"}${if (turn) ", to play" else ""}"
        },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        // Players round one phone can see each other. A colour is not a name.
        if (!shared) sewn?.let {
            Image(it, null, Modifier.size(density.run { it.width.toDp() }, density.run { it.height.toDp() }).alpha(if (gone) 0.42f else 1f).drawBehind {
                // Whoever is to play has their name underlined in their own thread.
                if (turn) tacked(thread, size.height + plan.cell * 0.16f, Studio.WORD_PAD.toFloat(), size.width - Studio.WORD_PAD, plan.cell * 0.13f)
            })
        }
        if (line != null) Text(line, style = if (shared) Type.Name else Type.Status, color = Ink.Soot, maxLines = 1, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = if (turn && !shared) 5.dp else 0.dp))
    }
}

/** What there is to say about a player beside their corner. */
private data class Standing(val name: String, val home: Int, val turn: Boolean, val gone: Boolean, val line: String?)

private fun standing(controller: GameController, seat: Int): Standing? {
    val session = controller.session
    val state = session.state ?: return null
    if (!state.inGame[seat]) return null
    val away = !state.left[seat] && !session.isHere(seat)
    val home = (0 until TOKENS).count { controller.stage.shown[seat * TOKENS + it] == HOME }
    return Standing(
        name = if (session.mySeat == seat) "You" else session.nameOf(seat),
        home = home,
        turn = !(state.isOver && controller.stage.isIdle) && controller.dieHolder == seat,
        gone = state.left[seat] || away,
        // How many are home can be seen in the middle of the cloth, so only what cannot is written.
        line = when {
            state.left[seat] -> "Left"
            away -> "Away"
            // Not before the piece that did it has been seen to arrive.
            state.place[seat] > 0 && (home == TOKENS || controller.stage.isIdle) -> ordinal(state.place[seat]) + if (state.isOver && seat in session.again) ", ready" else ""
            else -> null
        },
    )
}

fun ordinal(place: Int): String = when (place) {
    1 -> "1st"
    2 -> "2nd"
    3 -> "3rd"
    else -> "${place}th"
}

// ------------------------------------------------------------------- drawing

/** The cloth, at the size asked for even if the picture was made for another. */
internal fun DrawScope.drawCloth(sewn: Sewn, plan: ClothPlan) {
    val k = plan.cell / sewn.plan.cell
    val pad = plan.pad
    val w = sewn.image.width * k
    val h = sewn.image.height * k * (plan.height + 2 * pad) / ((sewn.plan.height + 2 * sewn.plan.pad) * k)
    drawImage(sewn.image, dstOffset = IntOffset(-pad.roundToInt(), -pad.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
}

private fun DrawScope.drawAt(image: ImageBitmap, x: Float, y: Float, scale: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null) {
    val w = image.width * scale
    val h = image.height * scale
    withTransform({
        translate(x - w / 2, y - h / 2)
        scale(scale, scale, Offset.Zero)
    }) { drawImage(image, alpha = alpha, colorFilter = filter) }
}

private fun state(controller: GameController) = controller.session.state

/**
 * Everything on the cloth that can change. [can] are the tokens of whoever is
 * to move that may be moved, and [roll] is whether the die is waiting to be tapped.
 */
internal fun DrawScope.drawMatch(
    stage: Stage, scene: Scene, state: GameState, can: List<Int>, roll: Boolean, plan: ClothPlan, kit: Kit, sewn: Sewn, measurer: TextMeasurer, withDie: Boolean = true,
    wide: Boolean = false,
) {
    val u = plan.cell

    drawHem(plan, scene)
    drawPetals(plan, stage, scene, sewn)
    drawPucker(plan, scene)
    drawTrail(plan, scene, kit)

    val all = piles(plan, stage)
    val (ready, still) = all.partition { it.seat == state.toMove && it.token in can }
    for (p in still) drawPile(p, kit, u, measurer, lift = 0f)

    drawLight(plan, scene)

    for (p in ready) {
        val end = landing(state, p.token)
        val at = if (end.at == HOME) homeSpot(plan, p.seat, state.homeCount(p.seat)) else plan.centre(Board.cell(p.seat, end.at))
        // Round whoever it would send back, and inside the square otherwise.
        if (end.captures) drawAt(kit.snaps, at.x, at.y, 1.06f)
        drawAt(kit.rings[p.seat], at.x, at.y, if (end.captures) 1.42f else if (end.at == HOME) 0.8f else 1f)
    }
    for (p in ready) {
        drawAt(kit.halo, p.x, p.y - LIFTED * u * 0.4f, p.scale * 1.06f)
        drawPile(p, kit, u, measurer, lift = LIFTED)
    }

    stage.flight?.let { f -> drawFlight(f, plan, kit, stage) }
    if (withDie) drawDice(scene, state, roll, plan, kit, wide)
}

/** How high a piece that can be moved is held, in squares. It stays there; nothing throbs while nobody is touching it. */
private const val LIFTED = 0.16f

private fun DrawScope.drawPile(p: Pile, kit: Kit, u: Float, measurer: TextMeasurer, lift: Float) {
    val size = Kit.PIECE * u * p.scale * (1 + lift * 0.45f)
    val y = p.y - lift * u * 0.4f
    // Those beneath show as edges, away from the lamp.
    for (k in (p.count - 1).coerceAtMost(3) downTo 1) piece(kit, p.seat, p.x + k * u * 0.055f * p.scale, y + k * u * 0.085f * p.scale, size, u, if (k == p.count - 1) lift else -1f)
    piece(kit, p.seat, p.x, y, size, u, if (p.count == 1) lift else -1f)
    if (p.count > 1) {
        val r = u * 0.235f
        val cx = p.x + p.outX * size * 0.37f
        val cy = y + p.outY * size * 0.37f
        drawCircle(Ink.Ivory, r * 1.18f, Offset(cx, cy))
        drawCircle(Ink.TableDeep, r, Offset(cx, cy))
        val words = measurer.measure("${p.count}", Type.Name.copy(color = Ink.Ivory, fontSize = (r * 1.75f).toSp(), lineHeight = (r * 1.8f).toSp()))
        drawText(words, topLeft = Offset(cx - words.size.width / 2f, cy - words.size.height / 2f + r * 0.10f))
    }
}

/** One piece, and its shadow unless [lift] is negative: it falls away from the lamp, further and softer the higher the piece. */
private fun DrawScope.piece(kit: Kit, seat: Int, x: Float, y: Float, size: Float, u: Float, lift: Float) {
    if (lift >= 0f) {
        val grown = size * (1.24f + lift * 0.5f) / kit.shadow.width
        drawAt(kit.shadow, x + u * (0.06f + lift * 0.42f), y + u * (0.10f + lift * 0.85f), grown, alpha = 0.92f - lift * 0.5f)
    }
    drawAt(kit.pieces[seat], x, y, size / kit.size)
}

private fun DrawScope.drawFlight(f: Stage.Flight, plan: ClothPlan, kit: Kit, stage: Stage) {
    val seat = f.piece / TOKENS
    val token = f.piece % TOKENS
    val home = (0 until TOKENS).count { stage.shown[seat * TOKENS + it] == HOME }
    fun place(p: Int): Place = when (p) {
        YARD -> plan.nest(seat, token)
        HOME -> homeSpot(plan, seat, home)
        else -> plan.centre(Board.cell(seat, p))
    }
    val a = place(f.from)
    val b = place(f.to)
    val u = plan.cell
    // Swept back low and even; a hop leaves the cloth.
    val swept = f.to == YARD
    val t = if (swept) ease(f.t) else f.t
    if (swept) {
        // The thread that held it has snapped, and its own yard reels it in.
        val nest = Offset(b.x, b.y)
        val piece = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        val slack = Path().apply {
            moveTo(nest.x, nest.y)
            val bow = (1 - f.t) * u * 0.5f * sin(f.t * 22f)
            quadraticTo((nest.x + piece.x) / 2 + bow, (nest.y + piece.y) / 2 - bow, piece.x, piece.y)
        }
        drawPath(slack, Color.Black.copy(alpha = 0.35f), style = Stroke(u * 0.10f, cap = StrokeCap.Round))
        drawPath(slack, Dyes[seat].base, style = Stroke(u * 0.085f, cap = StrokeCap.Round))
    }
    val hop = if (swept) 0.05f else sin(f.t * PI).toFloat() * 0.5f
    val scale = if (f.to == HOME) 1f - 0.55f * t else 1f
    piece(kit, seat, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t - hop * u * 0.55f, Kit.PIECE * u * scale * (1 + hop * 0.35f), u, hop)
}

/** One sewn petal for every token that has got home. */
private fun DrawScope.drawPetals(plan: ClothPlan, stage: Stage, scene: Scene, sewn: Sewn) {
    val c = plan.middle
    val k = plan.cell / sewn.plan.cell
    for (seat in 0 until SEATS) {
        val home = (0 until TOKENS).count { stage.shown[seat * TOKENS + it] == HOME }
        sewn.petals[seat].take(home).forEachIndexed { i, petal ->
            val lay = {
                withTransform({
                    translate(c.x + petal.dx * k, c.y + petal.dy * k)
                    scale(k, k, Offset.Zero)
                }) { drawImage(petal.image) }
            }
            // The newest is being sewn, from the middle of the cloth outwards.
            val done = scene.petal[seat]
            if (i == home - 1 && done < 1f) {
                val reach = (ClothPainter.PETAL_FROM + (ClothPlan.PETAL + 0.1f - ClothPainter.PETAL_FROM) * done) * plan.cell
                clipPath(Path().apply { addOval(Rect(Offset(c.x, c.y), reach)) }) { lay() }
            } else {
                lay()
            }
        }
    }
}

/** The winner's thread, running from their corner right round the edge of the cloth. */
private fun DrawScope.drawHem(plan: ClothPlan, scene: Scene) {
    if (scene.winner == NOBODY) return
    val m = 0.10f * plan.cell
    val w = plan.width
    val h = plan.height
    val at = plan.yard(scene.winner)
    // Corners clockwise, beginning with theirs.
    val corners = listOf(Offset(m, h - m), Offset(m, m), Offset(w - m, m), Offset(w - m, h - m))
    val start = if (at.x < w / 2) (if (at.y > h / 2) 0 else 1) else (if (at.y < h / 2) 2 else 3)
    var left = ease(scene.hem) * 2 * (w - 2 * m + h - 2 * m)
    val thread = plan.cell * 0.17f
    val line = Path().apply {
        moveTo(corners[start].x, corners[start].y)
        for (k in 1..4) {
            val a = corners[(start + k - 1) % 4]
            val b = corners[(start + k) % 4]
            val long = (b - a).getDistance()
            val t = (left / long).coerceIn(0f, 1f)
            (a + (b - a) * t).let { lineTo(it.x, it.y) }
            left -= long
            if (left <= 0f) break
        }
    }
    sewnLine(line, Dyes[scene.winner].base, thread)
}

/** Where a piece was pulled away the cloth is drawn up into folds, which then fall flat again. */
private fun DrawScope.drawPucker(plan: ClothPlan, scene: Scene) {
    val hop = scene.tugged ?: return
    if (scene.settled >= 1f) return
    val c = plan.centre(Board.cell(hop.seat, hop.from))
    val u = plan.cell
    val up = (scene.settled * 6f).coerceAtMost(1f) * (1 - scene.settled) * (1 - scene.settled)
    for (k in 0 until 9) {
        val a = k * 2 * PI.toFloat() / 9 + hop.from
        val d = Offset(cos(a), sin(a))
        val side = Offset(-d.y, d.x) * (u * 0.05f)
        val from = Offset(c.x, c.y) + d * (u * 0.18f)
        val to = Offset(c.x, c.y) + d * (u * (0.75f + 0.35f * (k % 3)) * (0.5f + up))
        drawLine(Color.Black.copy(alpha = 0.42f * up), from + side, to + side, u * 0.10f, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.50f * up), from - side, to - side, u * 0.07f, StrokeCap.Round)
    }
}

/** Two stitches for every square passed, in the thread of whoever moved. */
private fun DrawScope.drawTrail(plan: ClothPlan, scene: Scene, kit: Kit) {
    scene.trail.forEachIndexed { i, hop ->
        val from = if (hop.from == YARD) return@forEachIndexed else plan.centre(Board.cell(hop.seat, hop.from))
        val to = plan.centre(Board.cell(hop.seat, hop.to))
        val done = if (i == scene.trail.lastIndex) scene.needle else 1f
        // Pulled out from the end where it was begun.
        if ((i + 0.5f) / scene.trail.size < scene.pulled) return@forEachIndexed
        val angle = kotlin.math.atan2(to.y - from.y, to.x - from.x) * 180f / PI.toFloat()
        for (t in listOf(0.25f, 0.75f)) {
            if (done < t) continue
            val x = from.x + (to.x - from.x) * t
            val y = from.y + (to.y - from.y) * t
            rotate(angle, Offset(x, y)) { drawAt(kit.stitches[hop.seat], x, y) }
        }
    }
}

/** The corner that is to play is in the light, and the rest of the cloth falls away from it. */
private fun DrawScope.drawLight(plan: ClothPlan, scene: Scene) {
    fun corner(seat: Int): Offset = if (seat == NOBODY) Offset(plan.width / 2, plan.height / 2) else {
        val y = plan.yard(seat)
        Offset(y.x, y.y + (plan.rowCentre(y.y > plan.height / 2) - y.y) * 0.45f)
    }
    val t = ease(scene.lightShift)
    val at = corner(scene.litFrom).let { a -> corner(scene.lit).let { b -> a + (b - a) * t } }
    val dark = DARK * ((if (scene.litFrom == NOBODY) 0f else 1 - t) + (if (scene.lit == NOBODY) 0f else t))
    if (dark < 0.01f) return
    // It falls on the table as well, or its edge would show. The falloff is a
    // small picture stretched over everything: working a gradient out for every
    // pixel of every frame costs a phone far more.
    val far = 60 * plan.cell
    val reach = DUSK_REACH * plan.cell
    clipRect(-far, -far, plan.width + far, plan.height + far) {
        drawImage(
            dusk, dstOffset = IntOffset((at.x - reach).roundToInt(), (at.y - reach).roundToInt()),
            dstSize = IntSize((reach * 2).roundToInt(), (reach * 2).roundToInt()), alpha = dark,
        )
        // Beyond the picture it is as dark as it gets.
        val x0 = at.x - reach
        val y0 = at.y - reach
        val x1 = at.x + reach
        val y1 = at.y + reach
        drawRect(NIGHT, Offset(-far, -far), Size(plan.width + 2 * far, (y0 + far).coerceAtLeast(0f)), alpha = dark)
        drawRect(NIGHT, Offset(-far, y1), Size(plan.width + 2 * far, (plan.height + far - y1).coerceAtLeast(0f)), alpha = dark)
        drawRect(NIGHT, Offset(-far, y0), Size((x0 + far).coerceAtLeast(0f), y1 - y0), alpha = dark)
        drawRect(NIGHT, Offset(x1, y0), Size((plan.width + far - x1).coerceAtLeast(0f), y1 - y0), alpha = dark)
    }
}

/** From the middle of the lamp's pool to as dark as it gets, and how far that reaches in squares. */
private val dusk: ImageBitmap by lazy { dusk(128).toImage() }
private const val DUSK_REACH = 40f
private val NIGHT = Color(0xFF070818)
private const val DARK = 0.13f

/**
 * The die of whoever's turn it is, by their own corner. When the turn passes it
 * is taken up there and put down by the next player's.
 */
private fun DrawScope.drawDice(scene: Scene, state: GameState, ready: Boolean, plan: ClothPlan, kit: Kit, wide: Boolean) {
    val seats = (0 until SEATS).filter { state.inGame[it] }.toSet()
    for (seat in seats.filter { scene.forward[it] > 0f }.sortedBy { scene.forward[it] }) {
        val at = plan.dieSpot(seat, seats, wide)
        if (ready && seat == state.toMove) drawAt(kit.call, at.x, at.y)
        drawDie(scene.dice[seat], at, ease(scene.forward[seat]), kit, plan.cell)
    }
}

private fun DrawScope.drawDie(m: DieMotion, at: Place, forward: Float, kit: Kit, u: Float) {
    val wide = Kit.DIE * u * forward
    val x = at.x + m.x * wide
    val y = at.y + m.y * wide
    val size = wide * (1 + m.z * 0.16f)
    drawAt(kit.shadow, x + u * (0.13f + m.z * 0.7f), y + u * (0.20f + m.z * 1.1f), size * (1.42f + m.z * 0.2f) / kit.shadow.width, alpha = (0.95f - m.z * 0.28f).coerceAtLeast(0.3f))
    translate(x, y - m.z * u * 0.5f) { cube(m.turn, size, kit) }
}

/** The die as a real cube: a rounded body, and on it the faces that can be seen from above. */
private fun DrawScope.cube(turn: Turn, size: Float, kit: Kit) {
    val h = size / 2
    val inner = h * 0.80f
    val seen = SIDES.map { it to turn.of(it.x, it.y, it.z) }.filter { it.second[2] > 0.02f }.sortedBy { it.second[2] }
    for ((side, n) in seen) {
        // Two edges of the face, square to each other and to the way it points.
        val along = if (abs(side.x) > 0.5f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
        val a = turn.of(along[0], along[1], along[2])
        val b = floatArrayOf(n[1] * a[2] - n[2] * a[1], n[2] * a[0] - n[0] * a[2], n[0] * a[1] - n[1] * a[0])
        val light = (0.42f + 0.60f * ((-n[0] * 0.50f - n[1] * 0.56f + n[2] * 0.66f) / 0.66f)).coerceIn(0.34f, 1.12f)
        val body = Path().apply {
            for ((k, c) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).withIndex()) {
                val px = n[0] * h + (a[0] * c.first + b[0] * c.second) * inner
                val py = n[1] * h + (a[1] * c.first + b[1] * c.second) * inner
                if (k == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        val edge = shaded(Dye.BONE, min(1f, light * 0.90f))
        drawPath(body, edge, style = Fill)
        drawPath(body, edge, style = Stroke((h - inner) * 2, join = StrokeJoin.Round))
        val face = kit.faces[side.n - 1]
        val k = size * 0.965f / face.width
        val m = Matrix()
        m.values[0] = a[0] * k
        m.values[1] = a[1] * k
        m.values[4] = b[0] * k
        m.values[5] = b[1] * k
        m.values[12] = n[0] * h - (a[0] + b[0]) * k * face.width / 2
        m.values[13] = n[1] * h - (a[1] + b[1]) * k * face.width / 2
        val shade = max(0f, min(1f, light))
        withTransform({ transform(m) }) {
            drawImage(face, colorFilter = if (shade > 0.985f) null else ColorFilter.tint(Color(shade, shade, shade * 0.98f), BlendMode.Modulate))
        }
    }
}

private fun shaded(rgb: Int, k: Float) = Color(((rgb shr 16) and 255) / 255f * k, ((rgb shr 8) and 255) / 255f * k, (rgb and 255) / 255f * k)

/** A cloth nobody is playing on, with the tokens of [seats] waiting in their yards. */
@Composable
fun StillCloth(plan: ClothPlan, seats: Set<Int>, modifier: Modifier = Modifier) {
    val sewn by rememberCloth(plan, seats, 7L)
    val kit by rememberKit(plan.cell)
    val px = LocalDensity.current
    Canvas(modifier.size(px.run { plan.width.toDp() }, px.run { plan.height.toDp() })) {
        sewn?.let { drawCloth(it, plan) }
        val things = kit ?: return@Canvas
        for (seat in seats) for (t in 0 until TOKENS) plan.nest(seat, t).let { piece(things, seat, it.x, it.y, Kit.PIECE * plan.cell, plan.cell, 0f) }
    }
}

/** What was left on the folded cloth after the last game. */
internal fun DrawScope.drawLoose(kit: Kit, u: Float) {
    val y = size.height
    val x = size.width
    val at = listOf(Offset(x - 2.9f * u, y - 3.0f * u), Offset(x - 1.75f * u, y - 2.35f * u), Offset(2.0f * u, 1.9f * u), Offset(3.2f * u, 1.35f * u))
    at.forEachIndexed { seat, c -> piece(kit, seat, c.x, c.y, Kit.PIECE * u * 1.12f, u, 0.03f) }
    drawSmallDie(kit, 6, x - 2.2f * u, 1.9f * u, u)
}

/** The die lying still with [n] up. */
internal fun DrawScope.drawSmallDie(kit: Kit, n: Int, x: Float, y: Float, u: Float) {
    val wide = Kit.DIE * u * 0.86f
    drawAt(kit.shadow, x + u * 0.13f, y + u * 0.20f, wide * 1.42f / kit.shadow.width, alpha = 0.95f)
    translate(x, y) { cube(DieMotion().also { it.lie(n) }.turn, wide, kit) }
}

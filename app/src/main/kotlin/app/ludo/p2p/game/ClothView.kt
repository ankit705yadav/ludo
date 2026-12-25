package app.ludo.p2p.game

import android.graphics.Typeface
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import app.ludo.p2p.ui.tacked
import ludo.core.rules.Board
import ludo.core.rules.Cell
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.OFF
import ludo.core.rules.SEATS
import ludo.core.rules.START
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
fun ClothView(controller: GameController, plan: ClothPlan, modifier: Modifier = Modifier) {
    val table = watch(controller) { it.session.state?.let { s -> Setting((0 until SEATS).filter { n -> s.inGame[n] }.toSet(), borderSeed(s.matchId, s.game)) } } ?: return
    val sewn by rememberCloth(plan, table.seats, table.border)
    val kit by rememberKit(plan.cell)
    val px = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val local = controller.mode == Mode.LOCAL

    Box(modifier.size(px.run { plan.width.toDp() }, px.run { plan.height.toDp() })) {
        Canvas(Modifier.fillMaxSize()) { sewn?.let { drawCloth(it, plan) } }
        Canvas(Modifier.fillMaxSize()) {
            controller.tick
            val things = kit
            if (things != null && sewn != null) drawMatch(controller, plan, things, sewn!!, measurer)
        }
        for (n in 0 until SEATS) {
            val seat = (plan.view + n) % SEATS
            val near = n == 0 || n == 3
            val left = n < 2
            val wide = px.run { (ROOM * plan.cell).toDp() }
            val high = px.run { (ClothPlan.ROW * plan.cell).toDp() }
            NameTag(
                controller, seat, plan,
                // The far side of a shared phone is read from the far side, so its left is our right.
                alignEnd = if (local && !near) left else !left,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (if (left) EDGE * plan.cell else plan.width - (EDGE + ROOM) * plan.cell).roundToInt(),
                            (plan.rowCentre(near) - ClothPlan.ROW / 2 * plan.cell).roundToInt(),
                        )
                    }
                    .size(wide, high)
                    .then(if (local && !near) Modifier.rotate(180f) else Modifier),
            )
        }
        BoardTouch(controller, plan)
        DieTouch(controller, plan)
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

private const val EDGE = 0.75f

/** How much of the row a name may take, leaving the die its place. */
private const val ROOM = 5.55f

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
private fun DieTouch(controller: GameController, plan: ClothPlan) {
    val px = LocalDensity.current
    val can = watch(controller) { it.canRollNow() }
    val at = plan.dieSpot(watch(controller) { it.isNear(it.dieHolder) })
    val said = watch(controller) {
        when {
            it.canRollNow() -> "Roll the die"
            it.stage.tumbling -> "The die is rolling"
            it.stage.die in 1..6 -> "The die shows ${it.stage.die}"
            else -> "The die"
        }
    }
    val wide = 3.4f * plan.cell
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
private fun NameTag(controller: GameController, seat: Int, plan: ClothPlan, alignEnd: Boolean, modifier: Modifier) {
    val (name, home, turn, gone, line) = watch(controller) { standing(it, seat) } ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    val thread = Dyes[seat].base
    val height = min(density.run { Type.Name.fontSize.toPx() } * 1.5f, plan.cell * (if (line == null) 1.6f else 1.3f))
    val room = (ROOM - 0.35f) * plan.cell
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
        sewn?.let {
            Image(it, null, Modifier.size(density.run { it.width.toDp() }, density.run { it.height.toDp() }).alpha(if (gone) 0.42f else 1f).drawBehind {
                // Whoever is to play has their name underlined in their own thread.
                if (turn) tacked(thread, size.height + plan.cell * 0.16f, Studio.WORD_PAD.toFloat(), size.width - Studio.WORD_PAD, plan.cell * 0.13f)
            })
        }
        if (line != null) Text(line, style = Type.Status, color = Ink.Iron, maxLines = 1, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = if (turn) 5.dp else 0.dp))
    }
}

/** What there is to say about a player beside their corner. */
private data class Standing(val name: String, val home: Int, val turn: Boolean, val gone: Boolean, val line: String?)

private fun standing(controller: GameController, seat: Int): Standing? {
    val session = controller.session
    val state = session.state ?: return null
    if (!state.inGame[seat]) return null
    val away = !state.left[seat] && !session.isHere(seat)
    return Standing(
        name = if (session.mySeat == seat) "You" else session.nameOf(seat),
        home = (0 until TOKENS).count { controller.stage.shown[seat * TOKENS + it] == HOME },
        turn = !(state.isOver && controller.stage.isIdle) && controller.dieHolder == seat,
        gone = state.left[seat] || away,
        // How many are home can be seen in the middle of the cloth, so only what cannot is written.
        line = when {
            state.left[seat] -> "Left"
            away -> "Away"
            state.place[seat] > 0 -> ordinal(state.place[seat])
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
    val pad = ClothPlan.PAD * plan.cell
    val w = sewn.image.width * k
    val h = sewn.image.height * k * (plan.height + 2 * pad) / ((sewn.plan.height + 2 * ClothPlan.PAD * sewn.plan.cell) * k)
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

private fun DrawScope.drawMatch(controller: GameController, plan: ClothPlan, kit: Kit, sewn: Sewn, measurer: TextMeasurer) {
    val stage = controller.stage
    val scene = controller.scene
    val state = controller.session.state ?: return
    val u = plan.cell

    drawPetals(plan, stage, sewn)
    drawTrail(plan, scene, kit)

    val can = controller.movable()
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
    drawDie(controller, plan, kit)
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
    val hop = if (swept) 0.05f else sin(f.t * PI).toFloat() * 0.5f
    val scale = if (f.to == HOME) 1f - 0.55f * t else 1f
    piece(kit, seat, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t - hop * u * 0.55f, Kit.PIECE * u * scale * (1 + hop * 0.35f), u, hop)
}

/** One sewn petal for every token that has got home. */
private fun DrawScope.drawPetals(plan: ClothPlan, stage: Stage, sewn: Sewn) {
    val c = plan.middle
    val k = plan.cell / sewn.plan.cell
    for (seat in 0 until SEATS) {
        val home = (0 until TOKENS).count { stage.shown[seat * TOKENS + it] == HOME }
        for (petal in sewn.petals[seat].take(home)) {
            withTransform({
                translate(c.x + petal.dx * k, c.y + petal.dy * k)
                scale(k, k, Offset.Zero)
            }) { drawImage(petal.image) }
        }
    }
}

/** Two stitches for every square passed, in the thread of whoever moved. */
private fun DrawScope.drawTrail(plan: ClothPlan, scene: Scene, kit: Kit) {
    scene.trail.forEachIndexed { i, hop ->
        val from = if (hop.from == YARD) return@forEachIndexed else plan.centre(Board.cell(hop.seat, hop.from))
        val to = plan.centre(Board.cell(hop.seat, hop.to))
        val done = if (i == scene.trail.lastIndex) scene.needle else 1f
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
    }
}

/** From the middle of the lamp's pool to as dark as it gets, and how far that reaches in squares. */
private val dusk: ImageBitmap by lazy { dusk(128).toImage() }
private const val DUSK_REACH = 40f
private const val DARK = 0.38f

private fun DrawScope.drawDie(controller: GameController, plan: ClothPlan, kit: Kit) {
    val scene = controller.scene
    val m = scene.die
    val u = plan.cell
    val wide = Kit.DIE * u
    val near = plan.dieSpot(true)
    val far = plan.dieSpot(false)
    val passing = 4 * scene.dieAt * (1 - scene.dieAt)
    val x = near.x + m.x * wide
    val y = far.y + (near.y - far.y) * scene.dieAt + m.y * wide
    val high = m.z + passing * 0.7f
    val size = wide * (1 + high * 0.16f)
    val ready = controller.canRollNow()

    if (ready) {
        // Yours to pick up: the ring it lies in is sewn bright.
        val ring = plan.dieSpot(controller.isNear(controller.dieHolder))
        drawAt(kit.call, ring.x, ring.y)
    }
    drawAt(kit.shadow, x + u * (0.13f + high * 0.7f), y + u * (0.20f + high * 1.1f), size * (1.42f + high * 0.2f) / kit.shadow.width, alpha = (0.95f - high * 0.28f).coerceAtLeast(0.3f))
    translate(x, y - high * u * 0.5f) { cube(m.turn, size, kit) }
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

/** The cloth with pieces on it, for the home screen. */
@Composable
fun StillCloth(plan: ClothPlan, modifier: Modifier = Modifier) {
    val sewn by rememberCloth(plan, setOf(0, 1, 2, 3), 7L)
    val kit by rememberKit(plan.cell)
    val px = LocalDensity.current
    Canvas(modifier.size(px.run { plan.width.toDp() }, px.run { plan.height.toDp() })) {
        sewn?.let { drawCloth(it, plan) }
        val things = kit ?: return@Canvas
        val out = mapOf(0 to 17, 1 to 30, 2 to 4, 3 to 53)
        for (seat in 0 until SEATS) for (t in 0 until TOKENS) {
            val at = if (t == 0) plan.centre(Board.cell(seat, out.getValue(seat))) else plan.nest(seat, t)
            piece(things, seat, at.x, at.y, Kit.PIECE * plan.cell, plan.cell, 0f)
        }
    }
}

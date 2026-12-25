package app.ludo.p2p.look

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ludo.core.rules.SEATS
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max

fun Picture.toImage(): ImageBitmap =
    Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).also { it.prepareToDraw() }.asImageBitmap()

/** A cloth ready to be laid on the table: [image] is [ClothPlan.pad] pixels larger than the plan all round. */
class Sewn(val plan: ClothPlan, val image: ImageBitmap, val petals: List<List<Petal>>) {
    /** A petal ready to be laid down, with its corner measured from the middle of the cloth. */
    class Petal(val image: ImageBitmap, val dx: Int, val dy: Int)
}

/** The loose things that lie on a cloth whose squares are [cell] pixels. */
class Kit(val cell: Float) {
    val size = (cell * PIECE * 1.3f).toInt()
    val pieces = List(SEATS) { piece(it, size).toImage() }
    val shadow = shadow((cell * 1.4f).toInt()).toImage()
    val faces = List(6) { face(it + 1, (cell * DIE * 1.15f).toInt()).toImage() }

    /** The cloth put away. */
    val roll = roll((cell * 17.3f).toInt(), (cell * 3f).toInt(), cell).toImage()

    /** One stitch in each player's thread, lying from left to right. */
    val stitches = List(SEATS) { seat -> spot(0.62f, 0.34f) { n -> n.line(-0.17f, 0f, 0.17f, 0f, Tint(Dye.base[seat]), 1.25f) } }

    /** Round a piece that can be moved. */
    val halo = spot(1.75f, 1.75f) { n ->
        n.stem(60, Tint(Dye.IRON).times(0.7f), 0.85f, circle(0.735f))
        n.stem(60, Tint(Dye.IVORY), 1.15f, circle(0.655f))
    }

    /** Round the die when it is yours to roll. */
    val call = spot(2.9f, 2.9f) { n -> n.stem(100, Tint(Dye.IVORY), 1.25f, circle(ClothPainter.RING)) }

    /** Where it would land. */
    val rings = List(SEATS) { seat ->
        spot(1.3f, 1.3f) { n ->
            n.stem(48, Tint(Dye.deep[seat]).mix(Tint(Dye.base[seat]), 0.35f), 1.25f, circle(0.44f))
            n.running(48, Tint(Dye.IVORY), 0.9f, stitch = 2.6f, gap = 1.6f, curve = circle(0.31f))
        }
    }

    /** Where it would land on somebody: the same ring with its thread cut and sprung apart. */
    val snaps = spot(1.9f, 1.9f) { n ->
        for (k in 0 until 8) {
            val a = (k * PI / 4 + PI / 8).toFloat()
            val c = kotlin.math.cos(a)
            val s = kotlin.math.sin(a)
            n.line(c * 0.66f, s * 0.66f, c * 0.86f, s * 0.86f, Tint(Dye.IRON).times(0.7f), 1.7f)
            n.line(c * 0.66f, s * 0.66f, c * 0.86f, s * 0.86f, Tint(Dye.IVORY), 1.05f)
        }
    }

    private fun spot(w: Float, h: Float, sew: (Needle) -> Unit): ImageBitmap {
        val f = Fabric((w * cell).toInt(), (h * cell).toInt(), cell, 17)
        sew(Needle(f, f.w / 2f, f.h / 2f, cell, 0f, 1f, max(2.2f, cell * 0.105f), Chance(2)))
        return Picture(f.w, f.h, f.lit()).toImage()
    }

    companion object {
        /** Widths in squares. */
        const val PIECE = 1.14f
        const val DIE = 1.72f
    }
}

/**
 * Where pictures are made: away from the main thread, one at a time, and kept
 * while they are likely to be wanted again.
 */
object Studio {
    private val cloths = LruCache<String, Sewn>(5)
    private val kits = LruCache<Float, Kit>(3)
    private val words = LruCache<String, ImageBitmap>(48)
    private val tiles = LruCache<String, ImageBitmap>(8)
    private val big = LruCache<String, ImageBitmap>(2)
    private val bench = Mutex()

    private suspend fun <K : Any, V : Any> make(cache: LruCache<K, V>, key: K, how: () -> V): V =
        cache.get(key) ?: withContext(Dispatchers.Default) {
            bench.withLock { cache.get(key) ?: how().also { cache.put(key, it) } }
        }

    suspend fun cloth(plan: ClothPlan, seats: Set<Int>, seed: Long): Sewn = make(cloths, "$plan $seats $seed") {
        val painter = ClothPainter(plan, seats, seed)
        Sewn(plan, painter.paint().toImage(), painter.petals().map { mine -> mine.map { Sewn.Petal(it.picture.toImage(), it.dx, it.dy) } })
    }

    suspend fun kit(cell: Float): Kit = make(kits, cell) { Kit(cell) }

    /** One piece on its own, [px] pixels across. */
    suspend fun piece(seat: Int, px: Int): ImageBitmap = make(words, "piece $seat $px") { app.ludo.p2p.look.piece(seat, px).toImage() }

    /** One of the six faces, in the order the phones know them by. */
    suspend fun face(which: Int, px: Int): ImageBitmap = make(words, "face $which $px") { mask(which, px).toImage() }

    /** The table, [scale] pixels to a dp. */
    suspend fun table(scale: Float): ImageBitmap = make(tiles, "table$scale") { table(256, 2.45f * scale).toImage() }

    /** Undyed cloth to cover the whole screen, woven as closely as the one the board is sewn on. */
    suspend fun linen(scale: Float): ImageBitmap = make(tiles, "linen$scale") { swatch(252, 1.4f * scale, Dye.KORA, 0.10f, 0.045f).toImage() }

    /** Plain cloth for labels and buttons. */
    suspend fun swatch(colour: Int, scale: Float): ImageBitmap =
        make(tiles, "$colour $scale") { swatch(192, 1.45f * scale, colour, 0.13f, 0.06f).toImage() }

    /** [text] in satin stitch, at most [room] pixels wide: letters shrink to fit before anything is cut off. */
    suspend fun words(text: String, face: Typeface, px: Float, room: Float, colour: Int): ImageBitmap = make(words, "$text $px $room $colour") {
        val drawn = drawn(text, face, px, room)
        lettering(drawn.mask, drawn.w, drawn.h, WORD_PAD, colour, max(1.9f, drawn.size * 0.050f)).toImage()
    }

    private class Drawn(val mask: FloatArray, val w: Int, val h: Int, val size: Float)

    private fun drawn(text: String, face: Typeface, px: Float, room: Float): Drawn {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = px
            letterSpacing = 0.02f
        }
        var wide = paint.measureText(text)
        if (wide > room) {
            paint.textSize = px * (room / wide)
            wide = paint.measureText(text)
        }
        // From the top of what is written to the bottom of it, and never less
        // than a capital with a tail, so that names line up across the cloth.
        // The face leaves far more room above for Devanagari than most names need.
        val ink = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        val plain = android.graphics.Rect().also { paint.getTextBounds("Hg", 0, 2, it) }
        val top = minOf(ink.top, plain.top)
        val w = ceil(wide).toInt() + 4
        val h = maxOf(ink.bottom, plain.bottom) - top + 2
        val drawn = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(drawn).drawText(text, 2f, 1f - top, paint)
        val pixels = IntArray(w * h).also { drawn.getPixels(it, 0, w, 0, 0, w, h) }
        drawn.recycle()
        return Drawn(FloatArray(w * h) { (pixels[it] ushr 24) / 255f }, w, h, paint.textSize)
    }

    /** The folded cloth, [w] by [h], stamped with [title]. */
    suspend fun folded(title: String, face: Typeface, w: Int, h: Int, cell: Float): ImageBitmap = make(big, "folded $title $w $h") {
        val drawn = drawn(title, face, h * 0.46f, w * 0.62f)
        folded(w, h, cell, drawn.mask, drawn.w, drawn.h).toImage()
    }

    suspend fun runner(w: Int, h: Int, cell: Float): ImageBitmap = make(big, "runner $w $h") { runner(w, h, cell, 11L).toImage() }

    const val WORD_PAD = 6
}

@Composable
fun rememberCloth(plan: ClothPlan, seats: Set<Int>, seed: Long): State<Sewn?> =
    produceState<Sewn?>(null, plan, seats, seed) { value = Studio.cloth(plan, seats, seed) }

@Composable
fun rememberKit(cell: Float): State<Kit?> = produceState<Kit?>(null, cell) { value = Studio.kit(cell) }

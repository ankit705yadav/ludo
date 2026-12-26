package app.ludo.p2p.look

import app.ludo.p2p.game.SAFE_CELLS
import ludo.core.rules.Board
import ludo.core.rules.HOME
import ludo.core.rules.SEATS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Every phone at a table has to sew the same cloth, and what is laid on it has to land where it was sewn. */
class ClothTest {
    private val everyone = setOf(0, 1, 2, 3)
    private val small = ClothPlan(24f, 1.75f, 0)

    /** Left in app/build/look, to be looked at. */
    private fun keep(p: Picture, name: String) {
        val img = BufferedImage(p.w, p.h, BufferedImage.TYPE_INT_ARGB)
        img.setRGB(0, 0, p.w, p.h, p.pixels, 0, p.w)
        File("build/look").mkdirs()
        ImageIO.write(img, "png", File("build/look/$name.png"))
    }

    @Test
    fun theSameMatchIsAlwaysTheSameCloth() {
        val one = ClothPainter(small, everyone, 42L).paint()
        assertArrayEquals(one.pixels, ClothPainter(small, everyone, 42L).paint().pixels)
        assertFalse(one.pixels.contentEquals(ClothPainter(small, everyone, 43L).paint().pixels))
        keep(ClothPainter(ClothPlan(65f, 1.75f, 1), everyone, 42L).paint(), "cloth")
        keep(ClothPainter(ClothPlan(65f, 1.75f, 0), setOf(0, 2), 43L).paint(), "cloth2")
    }

    /** The cloth that is under the match while the chat is open. */
    @Test
    fun withoutItsBorderTheBoardIsTheSame() {
        val bare = small.copy(strip = 0f)
        assertEquals(small.height - 2 * small.strip * small.cell, bare.height, 0.01f)
        assertEquals(small.boardBottom - small.boardTop, bare.boardBottom - bare.boardTop, 0.01f)
        val one = ClothPainter(bare, everyone, 42L).paint()
        assertArrayEquals("nothing left of the border", one.pixels, ClothPainter(bare, everyone, 43L).paint().pixels)
        keep(ClothPainter(ClothPlan(65f, 0f, 1), everyone, 42L).paint(), "bare")
    }

    @Test
    fun aPieceIsMarkedExactlyWhereItCannotBeSentBack() {
        for (seat in 0 until SEATS) for (step in 0 until HOME) {
            val loop = Board.loopIndex(seat, step)
            assertEquals("seat $seat on step $step", loop >= 0 && Board.isSafe(loop), Board.cell(seat, step) in SAFE_CELLS)
        }
        assertEquals(8, SAFE_CELLS.size)
    }

    /** Not a check, but the way to see the mark at the size of a phone and of a small one: build/look/safe-*.png. */
    @Test
    fun safePieces() {
        for (cell in listOf(25f, 42f, 65f)) {
            val plan = ClothPlan(cell, 0.5f, 0)
            val cloth = ClothPainter(plan, everyone, 42L).paint()
            val out = BufferedImage(cloth.w, cloth.h, BufferedImage.TYPE_INT_ARGB)
            out.setRGB(0, 0, cloth.w, cloth.h, cloth.pixels, 0, cloth.w)
            val g = out.createGraphics()
            fun put(p: Picture, x: Float, y: Float, wide: Float) {
                val img = BufferedImage(p.w, p.h, BufferedImage.TYPE_INT_ARGB)
                img.setRGB(0, 0, p.w, p.h, p.pixels, 0, p.w)
                val pad = ClothPlan.PAD * cell
                g.drawImage(img, (x + pad - wide / 2).toInt(), (y + pad - wide / 2).toInt(), wide.toInt(), wide.toInt(), null)
            }
            val pieces = List(SEATS) { piece(it, (cell * 1.14f * 1.3f).toInt()) }
            val ring = wreath(cell)
            // Each on a safe square, and one beside it that is not.
            val at = listOf(0 to 0, 1 to 8, 2 to 13, 3 to 21, 0 to 34, 0 to 9, 1 to 7, 2 to 14, 3 to 30).map { (seat, step) -> Triple(seat, Board.cell(seat, step), Board.isSafe(Board.loopIndex(seat, step))) }
            for ((_, c, safe) in at) if (safe) plan.centre(c).let { put(ring, it.x, it.y, ring.w.toFloat()) }
            for ((seat, c, _) in at) plan.centre(c).let { put(pieces[seat], it.x, it.y, cell * 1.14f) }
            g.dispose()
            File("build/look").mkdirs()
            ImageIO.write(out, "png", File("build/look/safe-${cell.toInt()}.png"))
        }
    }

    @Test
    fun bordersDiffer() {
        val seen = (0 until 400L).map { Border(it * 31 + 1).words }.toSet()
        assertTrue("${seen.size} borders in 400 matches", seen.size >= 80)
    }

    @Test
    fun nothingLeavesTheClothOnAnyScreen() {
        for (view in 0 until SEATS) for (cell in listOf(9f, 18.5f, 65f)) {
            val plan = ClothPlan(cell, 0.3f, view)
            for (seat in 0 until SEATS) for (step in 0..HOME) plan.centre(Board.cell(seat, step)).let {
                assertTrue(it.x in 0f..plan.width && it.y in plan.boardTop..plan.boardBottom)
            }
            // Your own yard is at the bottom left, and the others follow clockwise.
            val mine = plan.yard(view)
            assertTrue(mine.x < plan.width / 2 && mine.y > plan.height / 2)
            assertTrue(plan.yard((view + 1) % SEATS).let { it.x < plan.width / 2 && it.y < plan.height / 2 })
        }
    }

    @Test
    fun diceNeverLieOnEachOther() {
        for (view in 0 until SEATS) for (seats in listOf(setOf(0, 2), setOf(0, 1, 2), everyone)) for (wide in listOf(false, true)) {
            val plan = ClothPlan(40f, 1f, view)
            val spots = seats.map { plan.dieSpot(it, seats, wide) }
            for (i in spots.indices) for (j in 0 until i) {
                val dx = spots[i].x - spots[j].x
                val dy = spots[i].y - spots[j].y
                assertTrue(Math.hypot(dx.toDouble(), dy.toDouble()) > 2 * ClothPainter.RING * plan.cell)
            }
            for (s in seats) assertEquals("on its owner's side", plan.yard(s).y > plan.height / 2, plan.dieSpot(s, seats, wide).y > plan.height / 2)
        }
    }

    @Test
    fun petalsPointAtTheirOwnPlayer() {
        for (view in 0 until SEATS) {
            val plan = ClothPlan(40f, 1f, view)
            for (seat in 0 until SEATS) {
                val last = plan.centre(Board.cell(seat, HOME - 1))
                val toX = Math.round((last.x - plan.middle.x) / plan.cell)
                val toY = Math.round((last.y - plan.middle.y) / plan.cell)
                val a = plan.quarter(seat) * Math.PI / 2
                assertEquals("seat $seat seen from $view", toX, Math.round(Math.sin(a)).toInt() * maxOf(1, Math.abs(toX)))
                assertEquals("seat $seat seen from $view", toY, -Math.round(Math.cos(a)).toInt() * maxOf(1, Math.abs(toY)))
            }
        }
    }

    @Test
    fun chanceIsTheSameEverywhere() {
        // Worked out by hand elsewhere. If these change, phones on different versions sew different cloths.
        val c = Chance(20261225L)
        assertEquals(listOf(140, 988, 193, 619), List(4) { c.below(1000) })
    }
}

package app.ludo.p2p.game

import ludo.core.match.Bot
import ludo.core.match.Rng
import ludo.core.rules.Effect
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.NOBODY
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What moves for the eye alone has to end up telling the truth, and has to end. */
class SceneTest {
    private fun next(s: GameState, rng: Rng) =
        (if (s.phase == Phase.ROLL) Rules.rollHere(s, 1 + rng.nextInt(6)) else Rules.apply(s, Event.Move(s.toMove, Bot.pick(s, rng))))!!

    /** The number facing whoever looks down at the die. */
    private fun faceUp(d: DieMotion): Int = SIDES.maxBy { d.turn.of(it.x, it.y, it.z)[2] }.also {
        assertTrue("it lies flat", d.turn.of(it.x, it.y, it.z)[2] > 0.999f)
    }.n

    @Test
    fun theDieAlwaysLandsOnItsNumber() {
        for (frame in listOf(8L, 16L, 33L, 50L)) for (burst in listOf(1, 5, 40)) {
            val stage = Stage { _, _ -> }
            val scene = Scene(stage)
            val rng = Rng(frame * 10 + burst)
            var s = Rules.newMatch(1L, Rules.seatsFor(4))
            stage.jumpTo(s)
            while (!s.isOver) {
                repeat(burst) {
                    if (!s.isOver) next(s, rng).let {
                        s = it.state
                        stage.play(it.effects, s)
                    }
                }
                var frames = 0
                while (!stage.isIdle || scene.isMoving) {
                    stage.onFrame(frame * 1_000_000)
                    scene.follow(frame * 1_000_000, if (s.isOver && stage.isIdle) NOBODY else s.toMove, s.toMove in listOf(0, 3))
                    assertTrue("it comes to rest", ++frames < 4000)
                }
                if (stage.die in 1..6) assertEquals("burst $burst at $frame ms", stage.die, faceUp(scene.die))
                assertEquals(0f, scene.die.z, 0f)
                assertEquals(if (s.isOver) NOBODY else s.toMove, scene.lit)
            }
        }
    }

    @Test
    fun aRollWithNoNumberYetKeepsTumblingAndStillLands() {
        val stage = Stage { _, _ -> }
        val scene = Scene(stage)
        val s = Rules.newMatch(1L, Rules.seatsFor(2))
        stage.jumpTo(s)
        stage.startTumbling(0)
        // Ten seconds of a bad connection.
        repeat(600) {
            stage.onFrame(16_000_000)
            scene.follow(16_000_000, 0, true)
            assertTrue(scene.isMoving)
            assertTrue("it stays over its place", kotlin.math.abs(scene.die.x) < 2 && kotlin.math.abs(scene.die.y) < 2)
        }
        stage.play(listOf(Effect.Rolled(0, 5), Effect.NoMove(0)), s)
        repeat(200) {
            stage.onFrame(16_000_000)
            scene.follow(16_000_000, 0, true)
        }
        assertFalse(scene.isMoving)
        assertEquals(5, faceUp(scene.die))
    }

    @Test
    fun noThreadIsLeftBehind() {
        val stage = Stage { _, _ -> }
        val scene = Scene(stage)
        val s = Rules.newMatch(1L, Rules.seatsFor(4))
        stage.jumpTo(s)
        fun run() = repeat(120) {
            stage.onFrame(16_000_000)
            scene.follow(16_000_000, 0, true)
        }
        run()
        stage.play(listOf(Effect.Moved(0, 1, 4, 9)), s)
        run()
        assertEquals("one stretch for every square passed", 5, scene.trail.size)
        stage.startTumbling(1)
        run()
        assertEquals("pulled out by the next roll", 0, scene.trail.size)
        stage.play(listOf(Effect.Rolled(1, 3), Effect.Moved(1, 0, 2, 5)), s)
        run()
        assertTrue(scene.trail.isNotEmpty())
        stage.jumpTo(s)
        run()
        assertEquals("and by a jump", 0, scene.trail.size)
    }

    @Test
    fun theBoardForetellsWhatTheRulesDo() {
        val rng = Rng(5)
        var captures = 0
        var homes = 0
        repeat(40) {
            var s = Rules.newMatch(it.toLong(), Rules.seatsFor(2 + it % 3))
            while (!s.isOver) {
                if (s.phase == Phase.MOVE) for (t in Rules.movable(s)) {
                    val told = landing(s, t)
                    val fx = Rules.apply(s, Event.Move(s.toMove, t))!!.effects
                    assertEquals(fx.filterIsInstance<Effect.Moved>().single().to, told.at)
                    assertEquals(fx.any { e -> e is Effect.Captured }, told.captures)
                    if (told.captures) captures++
                    if (told.at == HOME) homes++
                }
                s = next(s, rng).state
            }
        }
        assertTrue("$captures captures and $homes homes were seen", captures > 50 && homes > 100)
    }
}

package app.ludo.p2p.game

import ludo.core.match.Bot
import ludo.core.match.Rng
import ludo.core.rules.Effect
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is drawn has to end up where the match is, however the events come. */
class StageTest {
    private val stage = Stage { _, _ -> }

    private fun run(frames: Int = 5000) {
        repeat(frames) { if (!stage.isIdle) stage.onFrame(16_000_000L) }
        assertTrue(stage.isIdle)
    }

    private fun next(s: GameState, rng: Rng) =
        (if (s.phase == Phase.ROLL) Rules.rollHere(s, 1 + rng.nextInt(6)) else Rules.apply(s, Event.Move(s.toMove, Bot.pick(s, rng))))!!

    @Test
    fun theBoardEndsUpAsTheMatchIs() {
        // One event at a time as a person plays, then in bursts as after a stall.
        for (burst in listOf(1, 7, 60)) {
            val rng = Rng(burst.toLong())
            var s = Rules.newMatch(1L, Rules.seatsFor(4))
            stage.jumpTo(s)
            while (!s.isOver) {
                repeat(burst) {
                    if (!s.isOver) {
                        val out = next(s, rng)
                        s = out.state
                        stage.play(out.effects, s)
                    }
                }
                run()
                assertArrayEquals("burst $burst, event ${s.seq}", s.tokens, stage.shown)
                assertFalse(stage.tumbling)
            }
        }
    }

    @Test
    fun aRollThatWillNeverLandStopsWhenItsPlayerLeaves() {
        val start = Rules.newMatch(1L, Rules.seatsFor(3))
        stage.jumpTo(start)
        val rolling = Rules.apply(start, Event.Commit(0, 1, "ab".repeat(32), 1))!!
        stage.play(rolling.effects, rolling.state)
        run()
        assertTrue("it turns until the number is known", stage.tumbling)
        val left = Rules.apply(rolling.state, Event.Retire(0))!!
        stage.play(left.effects, left.state)
        run()
        assertFalse("the next player could not roll", stage.tumbling)
    }

    @Test
    fun someoneElseLeavingDoesNotStopARoll() {
        val start = Rules.newMatch(1L, Rules.seatsFor(3))
        stage.jumpTo(start)
        val rolling = Rules.apply(start, Event.Commit(0, 1, "ab".repeat(32), 1))!!
        stage.play(rolling.effects + Effect.Retired(2), rolling.state)
        run()
        assertTrue(stage.tumbling)
        assertEquals(0, stage.dieSeat)
    }
}

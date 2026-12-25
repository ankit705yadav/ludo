package ludo.core

import ludo.core.dice.FairDice
import ludo.core.match.Bot
import ludo.core.match.DeterminismCheck
import ludo.core.match.Rng
import ludo.core.net.toDto
import ludo.core.net.toState
import ludo.core.rules.Board
import ludo.core.rules.Effect
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.LAST_LOOP
import ludo.core.rules.LOOP
import ludo.core.rules.OFF
import ludo.core.rules.Outcome
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RulesTest {
    private fun match(players: Int = 4, setUp: GameState.() -> Unit = {}): GameState =
        Rules.newMatch(1L, Rules.seatsFor(players)).also(setUp)

    private fun GameState.put(seat: Int, vararg at: Int) = at.copyInto(tokens, seat * TOKENS)

    private fun GameState.rolls(die: Int): Outcome = Rules.rollHere(this, die)!!
    private fun GameState.moves(token: Int): Outcome = Rules.apply(this, Event.Move(toMove, token))!!

    // ------------------------------------------------------------ the board

    @Test
    fun everyRouteIsOneUnbrokenWalk() {
        for (seat in 0 until SEATS) {
            for (p in 1 until HOME) {
                val a = Board.cell(seat, p - 1)
                val b = Board.cell(seat, p)
                val far = maxOf(abs(a.col - b.col), abs(a.row - b.row))
                assertEquals("seat $seat step $p", 1, far)
            }
            assertEquals(7, Board.cell(seat, HOME).col)
        }
    }

    @Test
    fun sameLoopSquareMeansSameCellForEverySeat() {
        val cells = HashMap<Int, Any>()
        for (seat in 0 until SEATS) for (p in 0..LAST_LOOP) {
            val i = Board.loopIndex(seat, p)
            assertEquals(cells.getOrPut(i) { Board.cell(seat, p) }, Board.cell(seat, p))
            assertEquals(Board.loopCell(i), Board.cell(seat, p))
        }
        assertEquals(LOOP, cells.values.toSet().size)
        assertEquals(8, (0 until LOOP).count { Board.isSafe(it) })
        assertEquals("seat 0 starts bottom left", 6 to 13, Board.cell(0, 0).let { it.col to it.row })
    }

    // ------------------------------------------------------------ the rules

    @Test
    fun seatsAndFirstTurn() {
        assertEquals(listOf(0, 2), Rules.seatsFor(2))
        assertEquals(listOf(0, 1, 2), Rules.seatsFor(3))
        val s = match(2)
        assertEquals(0, s.toMove)
        assertEquals(List(4) { YARD }, s.tokens.take(4))
        assertEquals(OFF, s.token(1, 0))
    }

    @Test
    fun onlyASixLeavesTheYard() {
        for (die in 1..5) {
            val out = match().rolls(die)
            assertEquals(1, out.state.toMove)
            assertTrue(Effect.NoMove(0) in out.effects)
        }
        val s = match().rolls(6).state
        assertEquals(Phase.MOVE, s.phase)
        val after = s.moves(2).state
        assertEquals(0, after.token(0, 2))
        assertEquals("a six rolls again", 0, after.toMove)
        assertEquals(Phase.ROLL, after.phase)
    }

    @Test
    fun aPlainMoveEndsTheTurn() {
        val s = match { put(0, 3, -1, -1, -1) }.rolls(4).state.moves(0).state
        assertEquals(7, s.token(0, 0))
        assertEquals(1, s.toMove)
    }

    @Test
    fun landingSendsEveryOpposingTokenBack() {
        // Seat 1's square 5 is seat 0's square 18.
        val s = match { put(0, 14, -1, -1, -1); put(1, 5, 5, 6, -1) }
        val out = s.rolls(4).state.moves(0)
        assertEquals(listOf(YARD, YARD, 6, YARD), out.state.tokens.slice(4..7))
        assertEquals(2, out.effects.count { it is Effect.Captured })
        assertEquals("a capture rolls again", 0, out.state.toMove)
    }

    @Test
    fun passingOverATokenLeavesItAlone() {
        val s = match { put(0, 14, -1, -1, -1); put(1, 5, -1, -1, -1) }.rolls(5).state.moves(0).state
        assertEquals(5, s.token(1, 0))
        assertEquals(1, s.toMove)
    }

    @Test
    fun nothingIsCapturedOnStartsAndStars() {
        for ((mine, theirs) in listOf(13 to 0, 21 to 8)) {
            val s = match { put(0, mine - 3, -1, -1, -1); put(1, theirs, -1, -1, -1) }
            val after = s.rolls(3).state.moves(0).state
            assertEquals(theirs, after.token(1, 0))
            assertEquals(1, after.toMove)
        }
        // Coming out onto a start square captures nothing either.
        val out = match { put(1, 39, -1, -1, -1) }.also { assertEquals(Board.loopIndex(0, 0), Board.loopIndex(1, 39)) }
        assertEquals(39, out.rolls(6).state.moves(0).state.token(1, 0))
    }

    @Test
    fun ownTokensShareASquare() {
        val s = match { put(0, 3, 5, -1, -1) }.rolls(2).state.moves(0).state
        assertEquals(listOf(5, 5), s.tokens.take(2))
    }

    @Test
    fun homeColumnsAreOutOfReach() {
        val s = match { put(0, 50, -1, -1, -1); put(1, 40, -1, -1, -1) }.rolls(3).state.moves(0).state
        assertEquals(53, s.token(0, 0))
        assertEquals(40, s.token(1, 0))
    }

    @Test
    fun homeNeedsTheExactNumber() {
        val near = match { put(0, 53, 10, -1, -1) }
        assertEquals(listOf(1), Rules.movable(near.rolls(4).state))
        val out = near.rolls(3).state.moves(0)
        assertEquals(HOME, out.state.token(0, 0))
        assertEquals("a token home rolls again", 0, out.state.toMove)
        assertNull(Rules.destination(out.state, 0, 0, 1))
    }

    @Test
    fun aSixThatCapturesEarnsOneRollNotTwo() {
        val s = match { put(0, 12, -1, -1, -1); put(1, 5, -1, -1, -1) }.rolls(6).state.moves(0).state
        assertEquals(YARD, s.token(1, 0))
        assertEquals(0, s.toMove)
        val next = s.rolls(2).state.moves(0).state
        assertEquals(1, next.toMove)
    }

    @Test
    fun theThirdSixInARowIsVoid() {
        var s = match()
        repeat(2) { s = s.rolls(6).state.moves(0).state }
        assertEquals(6, s.token(0, 0))
        val out = s.rolls(6)
        assertTrue(Effect.RollVoid(0) in out.effects)
        assertEquals(6, out.state.token(0, 0))
        assertEquals(1, out.state.toMove)
        assertEquals(0, out.state.sixes)
    }

    @Test
    fun aNumberBetweenSixesBreaksTheRow() {
        var s = match { put(0, 0, -1, -1, -1); put(1, 5, -1, -1, -1) }
        s = s.rolls(6).state.moves(0).state
        s = s.rolls(6).state.moves(0).state
        // 12 to 18 would be a void six; a four and a two get there instead, and the capture rolls again.
        s = s.copy().apply { put(0, 14, -1, -1, -1) }
        s = s.rolls(4).state.moves(0).state
        assertEquals(0, s.toMove)
        assertEquals(Phase.MOVE, s.rolls(6).state.phase)
    }

    @Test
    fun aSixWithNothingToMovePasses() {
        val s = match { put(0, HOME, HOME, HOME, 52) }.rolls(6)
        assertEquals(1, s.state.toMove)
    }

    @Test
    fun aForcedMoveIsRecognised() {
        assertEquals(0, Rules.onlyMove(match { put(0, 3, -1, -1, -1) }.rolls(2).state))
        assertEquals("tokens together are no choice", 0, Rules.onlyMove(match { put(0, 3, 3, -1, -1) }.rolls(2).state))
        assertNull(Rules.onlyMove(match { put(0, 3, 9, -1, -1) }.rolls(2).state))
        assertNotNull(Rules.onlyMove(match().rolls(6).state))
    }

    @Test
    fun illegalMovesChangeNothing() {
        val s = match { put(0, 3, -1, -1, -1) }.rolls(2).state
        val before = s.hash()
        assertNull(Rules.apply(s, Event.Move(0, 1)))
        assertNull(Rules.apply(s, Event.Move(1, 0)))
        assertNull(Rules.apply(s, Event.Move(0, 7)))
        assertNull(Rules.rollHere(s, 3))
        assertNull(Rules.apply(s, Event.NewGame))
        assertEquals(before, s.hash())
    }

    private fun almostHome(seat: Int): GameState.() -> Unit = { put(seat, HOME, HOME, HOME, 55) }

    @Test
    fun twoPlayersEndWhenTheFirstFinishes() {
        val out = match(2, almostHome(0)).rolls(1).state.moves(3)
        assertTrue(out.state.isOver)
        assertEquals(listOf(1, 0, 2, 0), out.state.place.toList())
    }

    @Test
    fun fourPlayersPlayOnForThePlaces() {
        var s = match(4) { for (seat in 0..3) almostHome(seat)(this) }
        s = s.rolls(1).state.moves(3).state
        assertEquals("finishing does not roll again", 1, s.toMove)
        s = s.rolls(2).state
        s = s.rolls(1).state.moves(3).state
        assertEquals(3, s.toMove)
        s = s.rolls(3).state
        assertEquals("seats 0 and 2 are skipped", 1, s.toMove)
        s = s.rolls(1).state.moves(3).state
        assertTrue(s.isOver)
        assertEquals(listOf(1, 3, 2, 4), s.place.toList())
    }

    @Test
    fun threePlayersFinishInOrder() {
        var s = match(3) { for (seat in 0..2) almostHome(seat)(this) }
        s = s.rolls(1).state.moves(3).state
        s = s.rolls(1).state.moves(3).state
        assertTrue(s.isOver)
        assertEquals(listOf(1, 2, 3, 0), s.place.toList())
    }

    @Test
    fun leaversTakeTheLastPlacesAndAreSkipped() {
        var s = match(4) { put(1, 5, -1, -1, -1) }
        s = Rules.apply(s, Event.Retire(1))!!.state
        assertEquals(4, s.place[1])
        assertEquals(OFF, s.token(1, 0))
        assertEquals(0, s.toMove)
        s = s.rolls(1).state
        assertEquals("the empty seat is skipped", 2, s.toMove)
        s = Rules.apply(s, Event.Retire(2))!!.state
        assertEquals("their turn passes on", 3, s.toMove)
        assertEquals(3, s.place[2])
        assertNull(Rules.apply(s, Event.Retire(2)))
        s = Rules.apply(s, Event.Retire(3))!!.state
        assertTrue(s.isOver)
        assertEquals("the last one sitting wins", listOf(1, 4, 3, 2), s.place.toList())
        assertNull("nobody to play again with", Rules.apply(s, Event.NewGame))
    }

    @Test
    fun someoneWhoFinishedKeepsTheirPlaceWhenTheyLeave() {
        var s = match(3, almostHome(0)).rolls(1).state.moves(3).state
        s = Rules.apply(s, Event.Retire(0))!!.state
        assertEquals(1, s.place[0])
        assertEquals(1, s.toMove)
    }

    @Test
    fun theNextGameStartsOneSeatOnWithoutTheLeavers() {
        var s = match(3) { for (seat in 0..2) almostHome(seat)(this) }
        s = s.rolls(1).state.moves(3).state.rolls(1).state.moves(3).state
        val all = Rules.apply(s, Event.NewGame)!!.state
        assertEquals(1, all.toMove)
        assertEquals(2, all.game)
        assertEquals(YARD, all.token(0, 0))
        val fewer = Rules.apply(Rules.apply(s, Event.Retire(1))!!.state, Event.NewGame)!!.state
        assertEquals(2, fewer.toMove)
        assertEquals(OFF, fewer.token(1, 0))
    }

    // --------------------------------------------------------- whole games

    @Test
    fun thousandsOfGamesFinishWithEverythingInOrder() {
        val rng = Rng(5)
        var longest = 0
        repeat(3000) { n ->
            val players = 2 + n % 3
            var s = match(players)
            var steps = 0
            while (!s.isOver) {
                s = (if (s.phase == Phase.ROLL) Rules.rollHere(s, 1 + rng.nextInt(6)) else Rules.apply(s, Event.Move(s.toMove, Bot.pick(s, rng))))!!.state
                check(++steps < 20_000) { "game $n never ends" }
                // Two colours never share a square that is not safe.
                val owners = HashMap<Int, Int>()
                for (seat in 0 until SEATS) for (t in 0 until TOKENS) {
                    val i = Board.loopIndex(seat, s.token(seat, t))
                    if (i >= 0 && !Board.isSafe(i)) assertEquals(seat, owners.getOrPut(i) { seat })
                }
                if (steps % 50 == 0) assertEquals(s.hash(), s.toDto().toState()!!.hash())
            }
            longest = maxOf(longest, steps)
            assertEquals((1..players).toList(), s.place.filter { it > 0 }.sorted())
        }
        println("3000 games, the longest $longest events")
    }

    @Test
    fun theFixedRunGivesTheGoldenValue() {
        val value = DeterminismCheck.run()
        assertEquals("rules changed? new GOLDEN = ${value}L", DeterminismCheck.GOLDEN, value)
    }

    @Test
    fun theHashSeesEveryField() {
        val base = match()
        val changes = listOf<GameState.() -> Unit>(
            { seq++ }, { game++ }, { firstSeat = 1 }, { left[1] = true }, { place[1] = 1 }, { tokens[3] = 4 }, { toMove = 1 },
            { sixes = 1 }, { roll = 1 }, { die = 1 }, { commit = "a" }, { witness = 1 }, { nonce = "a" }, { secret = "a" }, { phase = Phase.OVER },
        )
        assertEquals(changes.size, changes.map { base.copy().apply(it).hash() }.toSet().also { assertTrue(base.hash() !in it) }.size)
        assertNotEquals(base.hash(), Rules.newMatch(2L, Rules.seatsFor(4)).hash())
    }

    // ------------------------------------------------------------- the dice

    @Test
    fun theDieIsEven() {
        val rng = Rng(9)
        val counts = IntArray(7)
        val n = 60_000
        repeat(n) { i ->
            fun half() = FairDice.hex(ByteArray(32) { rng.nextInt(256).toByte() })
            counts[FairDice.die(half(), half(), 77L, i)]++
        }
        // Chi-squared with 5 degrees of freedom: over 20.5 happens once in a thousand.
        val chi = (1..6).sumOf { (counts[it] - n / 6.0).let { d -> d * d } / (n / 6.0) }
        println("die spread ${counts.drop(1)}, chi-squared $chi")
        assertTrue(chi < 20.5)
    }
}

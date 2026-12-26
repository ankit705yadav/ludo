package ludo.core

import ludo.core.dice.FairDice
import ludo.core.match.Bot
import ludo.core.match.GuestSession
import ludo.core.match.Half
import ludo.core.match.HalfKind
import ludo.core.match.Halves
import ludo.core.match.HostSession
import ludo.core.match.LocalSession
import ludo.core.match.MemoryKeeper
import ludo.core.match.Rng
import ludo.core.match.SavedTable
import ludo.core.match.TableSession
import ludo.core.net.Chat
import ludo.core.net.ChatLine
import ludo.core.net.Emoji
import ludo.core.net.MemoryHub
import ludo.core.net.Msg
import ludo.core.net.Names
import ludo.core.net.Piece
import ludo.core.net.Pieces
import ludo.core.net.Protocol
import ludo.core.net.Refusal
import ludo.core.net.Transport
import ludo.core.net.VoiceNote
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.Phase
import ludo.core.rules.RULES_VERSION
import ludo.core.rules.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The conversation between phones, over a network that does as it is told. */
class TableTest {

    private class Phone(val id: String) {
        val keeper = MemoryKeeper()
        lateinit var line: Transport
        lateinit var session: GuestSession
    }

    /** Writes down what a phone would show. */
    private class Ear(session: TableSession) : TableSession.Listener {
        val heard = ArrayList<String>()

        init {
            session.listener = this
        }

        override fun onSaid(line: ChatLine) {
            heard += "${line.seat}: ${line.text}"
        }

        override fun onReacted(seat: Int, emoji: String) {
            heard += "$seat $emoji"
        }
    }

    private class Table(guests: Int, start: Boolean = true, crookedHost: Boolean = false, hostVoice: Boolean = true, hostEmoji: Boolean = true, private val mute: Set<String> = emptySet(), private val old: Set<String> = emptySet()) {
        val net = MemoryHub()
        val hostKeeper = MemoryKeeper()
        var now = 0L
        var host = HostSession(
            net.host, "host", "Hana", 42L, null, hostKeeper, forgery = if (crookedHost) Halves.SIXES else null, voice = hostVoice, emoji = hostEmoji, clock = { now },
        )
        val phones = (1..guests).map { Phone("g$it") }
        val rng = Rng(3)

        init {
            net.host.connect()
            for (p in phones) sitDown(p)
            net.pump()
            if (start) {
                assertTrue(host.start())
                net.pump()
            }
        }

        fun sitDown(p: Phone, version: Int = RULES_VERSION, cheat: Boolean = false) {
            p.line = net.guest(p.id)
            p.session = GuestSession(p.line, "Name ${p.id}", p.keeper.saved, p.keeper, version, if (cheat) Halves.SIXES else null, voice = p.id !in mute, emoji = p.id !in old) { now }
            p.line.connect()
        }

        fun restartHost() {
            val end = net.replaceHost()
            host = HostSession(end, "host", "Hana", 99L, SavedTable.decode(hostKeeper.saved!!.encode()), hostKeeper)
            end.connect()
        }

        fun restart(p: Phone) {
            net.drop(p.id)
            p.line.listener = null
            sitDown(p)
        }

        val sessions: List<TableSession> get() = listOf<TableSession>(host) + phones.map { it.session }

        /** Whoever can act does. Returns false if nobody can. */
        fun act(): Boolean {
            for (s in sessions) {
                if (s.canRoll()) return s.roll()
                if (s.canMove()) return s.move(Bot.pick(s.state!!, rng))
            }
            return false
        }

        fun play(actions: Int) {
            repeat(actions) {
                if (host.state!!.isOver) return
                assertTrue("nobody can act in ${host.state!!.phase}", act())
                net.pump()
            }
        }

        fun assertInStep(among: List<TableSession> = sessions) {
            for (s in among) {
                assertEquals(host.state!!.seq, s.state!!.seq)
                assertEquals(host.state!!.hash(), s.state!!.hash())
            }
        }

        fun assertClean() {
            assertInStep()
            for (s in sessions) assertEquals("repairs, refused, dice", Triple(0, 0, 0), Triple(s.repairs, s.refused, s.diceFailures))
        }

        /** Put a position on the table as if it had been played, on every phone at once. */
        fun arrange(change: GameState.() -> Unit) {
            val s = host.state!!.copy().apply(change)
            hostKeeper.save(SavedTable.of(s).let { SavedTable(it.matchId, 0, hostKeeper.saved!!.players, it.state) })
            for (p in phones) p.keeper.saved = p.keeper.saved!!.let { SavedTable(it.matchId, it.mySeat, it.players, SavedTable.of(s).state) }
            restartHost()
            for (p in phones) restart(p)
            net.pump()
            assertInStep()
        }
    }

    // ------------------------------------------------------------- sitting down

    @Test
    fun theLobbyFillsAndTheHostStarts() {
        val t = Table(3, start = false)
        assertEquals(listOf("Hana", "Name g1", "Name g2", "Name g3"), t.phones[0].session.players.map { it.name })
        assertNull(t.phones[0].session.state)
        assertTrue(t.host.start())
        t.net.pump()
        assertEquals(listOf(1, 2, 3), t.phones.map { it.session.mySeat })
        t.assertClean()
    }

    @Test
    fun twoSitOpposite() = assertEquals(2, Table(1).phones[0].session.mySeat)

    @Test
    fun oneIsNotEnough() = assertFalse(Table(0, start = false).host.start())

    @Test
    fun aFifthIsTurnedAwayUnlessAChairIsEmpty() {
        val t = Table(3, start = false)
        val late = Phone("late")
        t.sitDown(late)
        t.net.pump()
        assertEquals(Refusal.FULL, late.session.refusal)
        t.net.drop("g2")
        val later = Phone("later")
        t.sitDown(later)
        t.net.pump()
        assertNull(later.session.refusal)
        assertEquals(4, t.host.players.size)
    }

    @Test
    fun aStrangerIsTurnedAwayOnceStarted() {
        val t = Table(1)
        val stranger = Phone("stranger")
        t.sitDown(stranger)
        t.net.pump()
        assertEquals(Refusal.STARTED, stranger.session.refusal)
        t.play(20)
        t.assertClean()
    }

    @Test
    fun differentRulesDoNotPlay() {
        val t = Table(1, start = false)
        val odd = Phone("odd")
        t.sitDown(odd, version = RULES_VERSION - 1)
        t.net.pump()
        assertEquals(Refusal.VERSION, odd.session.refusal)
        assertEquals("Name odd", t.host.versionClash)
        assertEquals(2, t.host.players.size)
    }

    // ------------------------------------------------------------------ playing

    @Test
    fun wholeGamesStayInStep() {
        for (guests in 1..3) {
            val t = Table(guests)
            var n = 0
            while (!t.host.state!!.isOver) {
                assertTrue(t.act())
                t.net.pump()
                t.assertClean()
                check(++n < 5000)
            }
        }
    }

    @Test
    fun aDropAtAnyMomentLosesNothing() {
        for (guests in 1..3) {
            for (who in 0..guests) {
                val phases = HashSet<Phase>()
                // Stop the traffic after k messages, for enough k to land in every phase.
                for (k in 0 until 60) {
                    val t = Table(guests)
                    t.play(k % 7)
                    t.act()
                    repeat(k % 12) { t.net.step() }
                    phases += t.host.state!!.phase
                    if (who == 0) t.restartHost() else if (k % 2 == 0) t.restart(t.phones[who - 1]) else {
                        t.net.drop(t.phones[who - 1].id)
                        t.net.pump()
                        t.net.restore(t.phones[who - 1].id)
                    }
                    t.net.pump()
                    t.assertInStep()
                    t.play(30)
                    t.assertClean()
                }
                assertTrue("guests=$guests who=$who saw only $phases", phases.containsAll(listOf(Phase.ROLL, Phase.NONCE, Phase.REVEAL)))
            }
        }
    }

    @Test
    fun theSameRollComesBackAfterARestart() {
        val t = Table(1)
        while (t.host.state!!.toMove != 2 || t.host.state!!.phase != Phase.ROLL) t.play(1)
        val g = t.phones[0]
        assertTrue(g.session.roll())
        while (t.host.state!!.phase != Phase.REVEAL) t.net.step()
        val s = t.host.state!!
        val secret = g.keeper.half(HalfKind.SECRET)!!
        val expected = FairDice.die(secret.half, s.nonce, s.matchId, s.roll)
        t.restart(g)
        t.net.pump()
        assertEquals(secret.half, t.host.state!!.secret)
        assertEquals(expected, t.host.state!!.die)
        t.assertClean()
    }

    @Test
    fun theTableWaitsForWhoeverIsAway() {
        val t = Table(2)
        t.net.drop("g1")
        while (t.host.state!!.toMove != 1) t.play(1)
        assertFalse(t.act())
        assertEquals(1, t.host.waitingFor())
        assertEquals(1, t.phones[1].session.waitingFor())
        assertEquals(0, t.phones[0].session.waitingFor())
        t.net.restore("g1")
        t.net.pump()
        assertNull(t.host.waitingFor())
        t.play(20)
        t.assertClean()
    }

    @Test
    fun theHostCannotRollAlone() {
        val t = Table(1)
        t.net.drop("g1")
        assertFalse(t.host.canRoll())
        assertEquals(2, t.host.waitingFor())
    }

    @Test
    fun aWitnessWhoLeavesBeforeAnsweringIsReplaced() {
        val t = Table(2)
        assertTrue(t.host.roll())
        assertEquals(1, t.host.state!!.witness)
        t.net.drop("g1")
        assertEquals(2, t.host.state!!.witness)
        t.net.pump()
        t.net.restore("g1")
        t.net.pump()
        t.play(20)
        t.assertClean()
    }

    // ----------------------------------------------------------- refusing things

    @Test
    fun outOfTurnAndIllegalRequestsAreRefused() {
        val t = Table(2)
        val before = t.host.state!!.hash()
        val g = t.phones[0].line
        val half = "ab".repeat(32)
        val asks = listOf(
            Msg.AskCommit(1, half), Msg.AskCommit(7, half), Msg.AskNonce(0, half), Msg.AskReveal(0, half), Msg.AskMove(0, 0),
        )
        for (m in asks) g.send(Protocol.encode(m))
        t.net.pump()
        assertEquals(before, t.host.state!!.hash())
        assertEquals(asks.size, t.host.refused)
    }

    @Test
    fun garbageIsIgnored() {
        val t = Table(2)
        val junk = listOf("", "{", "[]", "{\"t\":\"nope\"}", "{\"t\":\"move?\",\"seq\":\"x\"}", "\u0000\u0001", "{\"t\":\"hello\"}")
        for (j in junk) t.phones[0].line.send(j.toByteArray())
        t.net.pump()
        for (j in junk) t.net.host.send("g1", j.toByteArray())
        t.net.pump()
        assertEquals(junk.size, t.host.refused)
        assertEquals(junk.size, t.phones[0].session.refused)
        t.play(30)
        t.assertInStep()
    }

    @Test
    fun aGuestRefusesAnEventThatBreaksTheRules() {
        val t = Table(1)
        val s = t.host.state!!
        t.net.host.send("g1", Protocol.encode(Msg.Happened(s.seq + 1, Event.Move(0, 0), 0L)))
        t.net.pump()
        assertEquals(1, t.phones[0].session.refused)
        t.assertInStep()
        t.play(10)
        t.assertInStep()
    }

    @Test
    fun aDifferentHashTakesTheHostsStateAndCountsARepair() {
        val t = Table(1)
        val s = t.host.state!!
        val e = Event.Commit(0, s.roll + 1, "ab".repeat(32), 2)
        t.net.host.send("g1", Protocol.encode(Msg.Happened(s.seq + 1, e, 5L)))
        t.net.pump()
        assertEquals(1, t.phones[0].session.repairs)
        t.assertInStep()
    }

    @Test
    fun aLostEventIsNoticedAndMadeGood() {
        val t = Table(2)
        var lost = false
        t.net.tamper = { peer, f ->
            if (!lost && peer == "g2" && Protocol.decode(f) is Msg.Happened) null.also { lost = true } else f
        }
        t.play(10)
        assertTrue(lost)
        t.assertClean()
    }

    @Test
    fun impossiblePositionsAreNotTaken() {
        val good = Table(1).host.state!!
        fun bad(change: GameState.() -> Unit) = SavedTable.decode(SavedTable.of(good.copy().apply(change)).encode())
        assertNotNull(bad {})
        assertNull(bad { tokens[0] = 57 })
        assertNull(bad { tokens[0] = -2 })
        assertNull(bad { tokens[4] = 3 })
        assertNull(bad { toMove = 1 })
        assertNull(bad { place[0] = 9 })
        assertNull(bad { phase = Phase.MOVE; die = 3 })
        assertNull(bad { phase = Phase.OVER })
        assertNull(bad { commit = "zz" })
    }

    // ----------------------------------------------------------------- cheating

    private fun Table.untilTurnOf(seat: Int) {
        while (host.state!!.toMove != seat || host.state!!.phase != Phase.ROLL) play(1)
    }

    @Test
    fun aGuestWhoChangesItsHalfIsCaught() {
        val t = Table(2, start = false)
        t.net.drop("g1")
        t.phones[0].line.listener = null
        t.sitDown(t.phones[0], cheat = true)
        t.net.pump()
        assertTrue(t.host.start())
        t.net.pump()
        t.untilTurnOf(1)
        assertTrue(t.phones[0].session.roll())
        t.net.pump()
        // One time in six its lie would have been a six anyway; it is still a different half.
        assertEquals(1, t.host.diceFailures)
        assertEquals(1, t.host.suspect)
        assertEquals(1, t.phones[1].session.suspect)
        assertFalse(t.act())
        // Removing them lets the honest players go on.
        assertTrue(t.host.remove(1))
        t.net.pump()
        assertEquals(Refusal.REMOVED, t.phones[0].session.refusal)
        assertNull(t.host.diceAlarm)
        repeat(20) {
            assertTrue(t.act())
            t.net.pump()
        }
        t.assertInStep(listOf(t.phones[1].session))
    }

    @Test
    fun aSecondCommitForTheSameRollIsCaught() {
        val t = Table(1)
        t.untilTurnOf(2)
        t.phones[0].session.roll()
        t.net.step()
        t.phones[0].line.send(Protocol.encode(Msg.AskCommit(t.host.state!!.roll, "cd".repeat(32))))
        t.net.pump()
        assertEquals(2, t.host.suspect)
        assertEquals(1, t.host.diceFailures)
    }

    @Test
    fun aHostWhoChangesItsHalfIsCaughtByEveryone() {
        val t = Table(2, crookedHost = true)
        assertTrue(t.host.roll())
        t.net.pump()
        for (p in t.phones) {
            assertEquals(1, p.session.diceFailures)
            assertNotNull(p.session.diceAlarm)
            assertFalse(p.session.canRoll())
        }
    }

    @Test
    fun aHostWhoSwapsTheWitnesssHalfIsCaught() {
        val t = Table(1)
        t.net.tamper = { _, f ->
            val m = Protocol.decode(f)
            if (m is Msg.Happened && m.event is Event.Nonce) {
                Protocol.encode(Msg.Happened(m.seq, Event.Nonce(1, "ef".repeat(32)), m.hash))
            } else f
        }
        t.host.roll()
        t.net.pump()
        assertEquals(1, t.phones[0].session.diceFailures)
    }

    @Test
    fun aHostWhoReplacesAConnectedWitnessIsCaught() {
        val t = Table(2)
        t.net.tamper = { _, f ->
            val m = Protocol.decode(f)
            if (m is Msg.Happened && m.event is Event.Nonce) {
                Protocol.encode(Msg.Happened(m.seq, Event.Witness(1, 2), m.hash))
            } else f
        }
        t.host.roll()
        t.net.pump()
        assertEquals(1, t.phones[0].session.diceFailures)
    }

    @Test
    fun aHostWhoAsksForASecondTryAfterADropIsCaught() {
        val t = Table(1)
        t.host.roll()
        t.net.pump()
        val g = t.phones[0]
        val given = g.keeper.half(HalfKind.NONCE)!!
        // The host says the roll is a different one with the same number.
        g.keeper.keep(HalfKind.NONCE, Half(given.matchId, given.roll, "ab".repeat(32), given.half))
        assertEquals(given.roll, t.host.state!!.roll)
        t.restart(g)
        t.net.pump()
        assertEquals(1, g.session.diceFailures)
    }

    @Test
    fun theDieDependsOnBothHalves() {
        val t = Table(1)
        t.host.roll()
        t.net.pump()
        val s = t.host.state!!
        assertEquals(FairDice.die(s.secret, s.nonce, s.matchId, s.roll), s.die)
        assertEquals(t.phones[0].keeper.half(HalfKind.NONCE)!!.half, s.nonce)
        assertNotEquals(s.secret, s.nonce)
    }

    // ------------------------------------------------------------------ leaving

    @Test
    fun aGuestWhoLeavesIsRetired() {
        val t = Table(2)
        t.play(5)
        t.phones[0].session.leave()
        t.phones[0].line.close()
        t.net.pump()
        assertTrue(t.host.state!!.left[1])
        assertEquals(3, t.host.state!!.place[1])
        t.restart(t.phones[0])
        t.net.pump()
        assertEquals(Refusal.REMOVED, t.phones[0].session.refusal)
        repeat(20) { t.act(); t.net.pump() }
        t.assertInStep(listOf(t.phones[1].session))
        assertEquals(0, t.host.refused)
    }

    @Test
    fun theHostMayRemoveOnlySomeoneAway() {
        val t = Table(2)
        assertFalse(t.host.remove(1))
        t.net.drop("g1")
        assertTrue(t.host.remove(1))
        assertFalse(t.host.remove(0))
        t.net.drop("g2")
        assertTrue(t.host.remove(2))
        assertTrue(t.host.state!!.isOver)
        assertEquals(1, t.host.state!!.place[0])
    }

    @Test
    fun theHostLeavingEndsItForAll() {
        val t = Table(3)
        t.host.closeTable()
        t.net.host.close()
        assertEquals(List(3) { Refusal.HOST_LEFT }, t.phones.map { it.session.refusal })
    }

    @Test
    fun leavingTheLobbyFreesTheChair() {
        val t = Table(2, start = false)
        t.phones[0].session.leave()
        t.net.pump()
        assertEquals(2, t.host.players.size)
    }

    // --------------------------------------------------------------- play again

    @Test
    fun anotherGameNeedsEveryoneAndSurvivesADrop() {
        val t = Table(2)
        t.arrange { for (seat in 0..1) for (i in 0..3) tokens[seat * 4 + i] = HOME; place[0] = 1; place[1] = 2; place[2] = 3; phase = Phase.OVER }
        t.host.askAgain()
        t.phones[0].session.askAgain()
        t.net.pump()
        assertTrue(t.host.state!!.isOver)
        assertEquals(setOf(0, 1), t.phones[1].session.again)
        // The last request is lost with the line, and made again on its own.
        t.phones[1].session.askAgain()
        t.net.drop("g2")
        t.net.pump()
        assertTrue(t.host.state!!.isOver)
        t.net.restore("g2")
        t.net.pump()
        assertEquals(2, t.host.state!!.game)
        assertEquals(1, t.host.state!!.toMove)
        t.play(30)
        t.assertClean()
    }

    // ------------------------------------------------------------------ talking

    @Test
    fun everyoneHearsWhatIsSaidInTheSameOrder() {
        val t = Table(2)
        val ears = t.sessions.map(::Ear)
        assertTrue(t.phones[0].session.say("  shabash,\n yaar "))
        assertTrue(t.phones[0].session.isSending(t.phones[0].session.chat.single()))
        t.net.pump()
        assertTrue(t.host.say("Nice"))
        assertTrue(t.phones[1].session.react("\uD83D\uDE4F"))
        t.net.pump()
        for (e in ears) assertEquals(listOf("1: shabash, yaar", "0: Nice", "2 \uD83D\uDE4F"), e.heard)
        for (s in t.sessions) assertEquals(t.host.chat, s.chat)
        assertFalse(t.phones[0].session.isSending(t.phones[0].session.chat.first()))
        t.play(20)
        t.assertClean()
    }

    @Test
    fun whoeverWasAwayCatchesUpOnce() {
        val t = Table(2)
        val away = t.phones[0]
        val ear = Ear(away.session)
        t.host.say("before")
        t.net.pump()
        t.net.drop(away.id)
        t.host.say("while you were gone")
        t.phones[1].session.react("\uD83D\uDE2E")
        t.net.pump()
        away.line.connect()
        t.net.pump()
        // A face is of the moment and is not kept; words are.
        assertEquals(listOf("0: before", "0: while you were gone"), ear.heard)
        assertEquals(t.host.chat, away.session.chat)
        // An app that was closed gets the record too, but nothing in it is news.
        away.line.listener = null
        t.net.drop(away.id)
        t.sitDown(away)
        val again = Ear(away.session)
        t.net.pump()
        assertEquals(emptyList<String>(), again.heard)
        assertEquals(2, away.session.chat.size)
        t.assertClean()
    }

    @Test
    fun wordsLostWithTheConnectionAreSentAgainAndHeardOnce() {
        val t = Table(2)
        val p = t.phones[0]
        val ears = t.sessions.map(::Ear)
        // Said into a connection that then drops, at each point the words could be lost.
        for (carried in 0..3) {
            t.now += Chat.WINDOW_NANOS
            assertTrue(p.session.say("try $carried"))
            repeat(carried) { t.net.step() }
            t.net.drop(p.id)
            p.line.connect()
            t.net.pump()
            for (e in ears) assertEquals("try $carried", 1, e.heard.count { it == "1: try $carried" })
            assertFalse(p.session.chat.any(p.session::isSending))
        }
        t.assertClean()
    }

    @Test
    fun nobodyCanDrownOutTheTable() {
        val t = Table(2)
        val p = t.phones[0].session
        repeat(Chat.MOST) { assertTrue(p.say("$it")) }
        t.net.pump()
        assertFalse(p.say("too much"))
        assertFalse(p.react("\uD83D\uDE21"))
        t.now += Chat.WINDOW_NANOS
        assertTrue(p.say("better"))
        t.net.pump()
        // A changed app that does not hold back is held back by the host.
        repeat(100) { t.phones[1].line.send(Protocol.encode(Msg.AskSay(it, "spam"))) }
        t.net.pump()
        assertEquals(Chat.MOST * 2, t.host.chat.count { it.text == "spam" })
        for (round in 1..20) {
            t.now += Chat.WINDOW_NANOS
            repeat(Chat.MOST) { assertTrue(t.host.say("$round $it")) }
        }
        t.net.pump()
        assertEquals(Chat.KEEP, t.host.chat.size)
        for (s in t.sessions) assertEquals(t.host.chat, s.chat)
        t.assertClean()
    }

    @Test
    fun improperTalkIsRefused() {
        val t = Table(2)
        val g = t.phones[0]
        val bad = listOf(Msg.AskSay(1, ""), Msg.AskSay(2, "x".repeat(Chat.MAX + 1)), Msg.AskSay(3, "\u202Eevil"), Msg.AskReact(99), Msg.AskReact(-1), Msg.AskReact(-1, "hi"), Msg.AskReact(0, "$SMIRK$SMIRK"))
        for (m in bad) g.line.send(Protocol.encode(m))
        t.net.pump()
        assertEquals(bad.size, t.host.refused)
        // Nor does a guest take it from a host. Seat 3 is empty.
        val worse = listOf(Msg.Said(ChatLine(3, 1, "ghost")), Msg.Said(ChatLine(0, 1, "a\nb")), Msg.Reacted(3, 0), Msg.Reacted(0, 99), Msg.Reacted(0, -1, "x"))
        for (m in worse) t.net.host.send(g.id, Protocol.encode(m))
        t.net.pump()
        assertEquals(worse.size, g.session.refused)
        for (s in t.sessions) assertEquals(emptyList<ChatLine>(), s.chat)
        assertFalse("no table yet", Table(1, start = false).host.say("hello"))
    }

    @Test
    fun anyEmojiGoesRoundTheTable() {
        val t = Table(3)
        val ears = t.sessions.map(::Ear)
        assertTrue(t.host.react(SMIRK))
        assertTrue(t.phones[0].session.react(FAMILY))
        for (wrong in listOf("", "hi", SMIRK + SMIRK, " $SMIRK")) for (s in t.sessions) assertFalse(wrong, s.react(wrong))
        t.net.pump()
        for (e in ears) assertEquals(listOf("0 $SMIRK", "1 $FAMILY"), e.heard)
        for (s in t.sessions) assertEquals("a reaction is of the moment", emptyList<ChatLine>(), s.chat)
        t.play(20)
        t.assertClean()
    }

    @Test
    fun anOlderAppHearsAnEmojiItCannotShow() {
        val t = Table(2, old = setOf("g2"))
        val (host, new, older) = t.sessions.map(::Ear)
        t.host.react(SMIRK)
        t.phones[0].session.react(SMIRK)
        t.phones[0].session.react(Emoji.OLD[4])
        t.net.pump()
        for (e in listOf(host, new)) assertEquals(listOf("0 $SMIRK", "1 $SMIRK", "1 ${Emoji.OLD[4]}"), e.heard)
        assertEquals(listOf("0: $SMIRK", "1: $SMIRK", "1 ${Emoji.OLD[4]}"), older.heard)
        // Only on that phone, and only until it hears the whole record again.
        assertEquals(emptyList<ChatLine>(), t.host.chat)
        t.phones[1].let { p ->
            t.net.drop(p.id)
            p.line.connect()
            t.net.pump()
            assertEquals(emptyList<ChatLine>(), p.session.chat)
        }
        t.play(20)
        t.assertClean()
    }

    @Test
    fun anOlderHostPassesAnEmojiOnAsWords() {
        val t = Table(2, hostEmoji = false, old = setOf("g2"))
        val ears = t.sessions.map(::Ear)
        t.phones[0].session.react(SMIRK)
        t.phones[0].session.react(Emoji.OLD[2])
        t.net.pump()
        for (e in ears) assertEquals(listOf("1: $SMIRK", "1 ${Emoji.OLD[2]}"), e.heard)
        t.play(20)
        t.assertClean()
    }

    @Test
    fun oneEmojiIsToldFromAnythingElse() {
        val each = listOf(
            SMIRK, FAMILY, "\uD83D\uDC4D\uD83C\uDFFD", "\u2764\uFE0F", "\u2764\uFE0F\u200D\uD83D\uDD25", "\uD83C\uDDEE\uD83C\uDDF3", "1\uFE0F\u20E3", "\u2B50",
            // England, and two people kissing, each with a skin tone.
            "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F",
            "\uD83D\uDC69\uD83C\uDFFD\u200D\u2764\uFE0F\u200D\uD83D\uDC8B\u200D\uD83D\uDC68\uD83C\uDFFE",
        ) + Emoji.OLD
        for (e in each) {
            assertTrue(e, Emoji.isOne(e))
            assertEquals(e, Chat.clean(e))
            assertEquals(e, Emoji.first("so $e$SMIRK"))
            for (not in listOf("$e$e", "$e ", "a$e", e + "a")) assertFalse(not, Emoji.isOne(not))
        }
        for (none in listOf("", " ", "a", "7", "#", "\u0928\u092E", "\uD83C\uDDEE", "\uD83D", "\uDE0F", "\u200D", "\uFE0F")) {
            assertNull(none, Emoji.first(none))
            assertFalse(none, Emoji.isOne(none))
        }
        assertEquals("a joiner with nothing after it", SMIRK, Emoji.first("$SMIRK\u200D"))
        assertNull("no end to it", Emoji.first(List(30) { SMIRK }.joinToString("\u200D")))
    }

    @Test
    fun wordsAreMadeFitToShow() {
        assertEquals("a b", Chat.clean(" a\t\n  b "))
        assertNull(Chat.clean(" \u200B\u200D\n"))
        assertEquals("evil", Chat.clean("\u202Eevil"))
        // Joiners are part of the spelling in Hindi and in family emoji.
        for (kept in listOf("\u0915\u094D\u200D\u0937", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67")) assertEquals(kept, Chat.clean(kept))
        val long = "x".repeat(Chat.MAX - 1) + "\uD83D\uDE00"
        assertEquals(Chat.MAX - 1, Chat.clean(long)!!.length)
        for (s in listOf(long, "x".repeat(Chat.MAX - 1) + " y", " a\n")) assertEquals(Chat.clean(s), Chat.clean(Chat.clean(s)!!))
    }

    // ------------------------------------------------------------- voice notes

    /** As a recorder would write it: a header on every 64 ms, and something in between. */
    private fun note(ms: Int, seed: Int = 1, body: Int = 185, rate: Int = 8, channels: Int = 1, profile: Int = 1): ByteArray {
        val size = body + 7
        val random = java.util.Random(seed.toLong())
        return ByteArray(size * (ms / 64)).also { out ->
            random.nextBytes(out)
            for (at in out.indices step size) {
                val head = intArrayOf(
                    0xff, 0xf1, profile shl 6 or (rate shl 2) or (channels shr 2), channels and 3 shl 6 or (size shr 11), size shr 3 and 255, size and 7 shl 5 or 0x1f, 0xfc,
                )
                head.forEachIndexed { i, b -> out[at + i] = b.toByte() }
            }
        }
    }

    private fun Table.hold(line: ChatLine) = sessions.map { it.soundOf(line)?.toList() }

    @Test
    fun aVoiceNoteReachesEveryoneWhole() {
        val t = Table(3)
        val ears = t.sessions.map(::Ear)
        val long = note(15_000)
        assertTrue("more than one piece", Pieces.of(long).size > 4)
        assertTrue(t.phones[1].session.speak(long))
        assertTrue(t.phones[1].session.isSending(t.phones[1].session.chat.single()))
        t.net.pump()
        val short = note(1_280, seed = 2)
        assertTrue(t.host.speak(short))
        t.net.pump()
        for (e in ears) assertEquals(listOf("2: \uD83C\uDFA4 Voice note, 15 s", "0: \uD83C\uDFA4 Voice note, 1 s"), e.heard)
        val (a, b) = t.host.chat
        assertEquals(listOf(14_976, 1_280), listOf(a.note, b.note))
        for (s in t.sessions) assertEquals(t.host.chat, s.chat)
        for (held in t.hold(a)) assertEquals(long.toList(), held)
        for (held in t.hold(b)) assertEquals(short.toList(), held)
        assertFalse(t.phones[1].session.isSending(a))
        t.play(20)
        t.assertClean()
    }

    @Test
    fun aNoteIsWholeWhenItIsAnnounced() {
        val t = Table(2)
        val early = ArrayList<String>()
        for (s in t.sessions) s.listener = object : TableSession.Listener {
            override fun onSaid(line: ChatLine) {
                if (s.soundOf(line) == null) early += "${s.mySeat}"
            }
        }
        t.phones[0].session.speak(note(9_000))
        t.net.pump()
        assertEquals(emptyList<String>(), early)
    }

    @Test
    fun aNoteLostWithTheConnectionIsSentAgainAndHeardOnce() {
        val sound = note(6_000)
        val messages = Pieces.of(sound).size * 2 + 6
        for (carried in 0..messages) {
            val t = Table(2)
            val p = t.phones[0]
            val ears = t.sessions.map(::Ear)
            assertTrue(p.session.speak(sound))
            repeat(carried) { t.net.step() }
            t.net.drop(p.id)
            p.line.connect()
            t.net.pump()
            for (e in ears) assertEquals("cut after $carried", 1, e.heard.size)
            val line = t.host.chat.single()
            for (held in t.hold(line)) assertEquals("cut after $carried", sound.toList(), held)
            assertFalse(p.session.isSending(line))
            // And for someone who was only listening.
            t.now += VoiceNote.WINDOW_NANOS
            val q = t.phones[1]
            p.session.speak(sound)
            repeat(carried) { t.net.step() }
            t.net.drop(q.id)
            q.line.connect()
            t.net.pump()
            assertEquals("cut after $carried", 2, ears[2].heard.size)
            t.assertClean()
        }
    }

    @Test
    fun aMissedNoteCanBeFetched() {
        val t = Table(2)
        val away = t.phones[0]
        t.net.drop(away.id)
        val sound = note(4_000)
        t.host.speak(sound)
        t.net.pump()
        away.line.connect()
        t.net.pump()
        val line = away.session.chat.single()
        assertNull("only that there was one", away.session.soundOf(line))
        away.session.fetch(line)
        t.net.pump()
        assertEquals(sound.toList(), away.session.soundOf(line)!!.toList())
        // One that is too old to be had is no trouble to anyone.
        away.line.send(Protocol.encode(Msg.AskFetch(0, 12345)))
        t.net.pump()
        t.assertClean()
    }

    @Test
    fun anOlderAppIsToldInWords() {
        val t = Table(2, mute = setOf("g1"))
        val ears = t.sessions.map(::Ear)
        var sentSound = 0
        t.net.tamper = { peer, frame ->
            if (peer == "g1" && Protocol.decode(frame) is Msg.Note) sentSound++
            frame
        }
        t.phones[1].session.speak(note(6_000))
        t.net.pump()
        assertEquals("nothing it could not use", 0, sentSound)
        for (e in ears) assertEquals(listOf("2: \uD83C\uDFA4 Voice note, 6 s"), e.heard)
        t.play(20)
        t.assertClean()
        // What an app from before notes makes of the line itself.
        val line = Protocol.encode(Msg.Said(t.host.chat.single())).decodeToString()
        assertTrue(line, "\"text\":\"" in line && "\"note\":" in line)
        assertFalse("words are sent just as they were", "note" in Protocol.encode(Msg.Said(ChatLine(0, 1, "hi"))).decodeToString())
    }

    @Test
    fun anOlderHostIsNeverSentANote() {
        val t = Table(1, hostVoice = false)
        val g = t.phones[0].session
        assertTrue(g.canTalk())
        assertFalse(g.canSpeak())
        assertTrue(g.hostIsOlder)
        assertFalse(g.speak(note(3_000)))
        assertFalse(t.host.canSpeak())
        t.net.pump()
        t.assertClean()
        assertFalse(Table(1).phones[0].session.hostIsOlder)
    }

    @Test
    fun onlyAProperNoteIsPassedOn() {
        assertEquals(4_992, VoiceNote.lengthMs(note(5_000)))
        assertEquals(VoiceNote.MAX_MS, VoiceNote.lengthMs(note(15_000 + 64)).let { it!! / 1000 * 1000 })
        val good = note(5_000)
        val bad = mapOf(
            "empty" to ByteArray(0),
            "noise" to ByteArray(5_000) { it.toByte() },
            "cut short" to good.copyOf(good.size - 1),
            "a tail" to good + 1,
            "too long" to note(17_000),
            "too heavy" to note(15_000, body = 600),
            "44.1 kHz" to note(5_000, rate = 4),
            "stereo" to note(5_000, channels = 2),
            "another profile" to note(5_000, profile = 0),
        )
        for ((what, sound) in bad) assertNull(what, VoiceNote.lengthMs(sound))

        val t = Table(2)
        val g = t.phones[0]
        assertFalse(g.session.speak(bad.getValue("noise")))
        // A changed app that sends it all the same.
        var refused = 0
        for ((what, sound) in bad - "empty" - "too heavy") {
            for (p in Pieces.of(sound)) g.line.send(Protocol.encode(Msg.AskNote(1, p)))
            t.net.pump()
            assertEquals(what, ++refused, t.host.refused)
        }
        val fine = Pieces.of(note(15_000))
        val broken = listOf(
            listOf(Piece(0, 1, "not base 64!")), listOf(Piece(0, 0, "")), listOf(Piece(0, 1000, fine[0].data)), listOf(Piece(-1, 2, fine[0].data)), listOf(fine[1]),
            listOf(fine[0], fine[2]), listOf(Piece(0, 1, "A".repeat(12 * 1024))),
        )
        for (pieces in broken) {
            for (p in pieces) g.line.send(Protocol.encode(Msg.AskNote(2, p)))
            t.net.pump()
            assertEquals(++refused, t.host.refused)
        }
        assertEquals(emptyList<ChatLine>(), t.host.chat)
        // None of it gets in the way of the next.
        assertTrue(g.session.speak(good))
        t.net.pump()
        assertEquals(1, t.host.chat.size)
        assertEquals(refused, t.host.refused)
    }

    @Test
    fun aGuestIsAsCarefulWithTheHost() {
        val t = Table(1)
        val g = t.phones[0]
        val sound = note(2_000)
        val worse = listOf(Msg.Note(3, 1, Pieces.of(sound)[0]), Msg.Note(0, 1, Piece(0, 1, "AAAA")), Msg.Said(ChatLine(0, 1, "x", -1)), Msg.Said(ChatLine(0, 1, "x", 60_000)))
        for (m in worse) t.net.host.send(g.id, Protocol.encode(m))
        t.net.pump()
        assertEquals(worse.size, g.session.refused)
        // Sound that is never announced does not pile up.
        for (ref in 1..50) for (p in Pieces.of(sound)) t.net.host.send(g.id, Protocol.encode(Msg.Note(0, ref, p)))
        t.net.pump()
        assertEquals(1, (1..50).count { g.session.soundOf(ChatLine(0, it, "")) != null })
    }

    @Test
    fun notesAreRationed() {
        val t = Table(1)
        val g = t.phones[0]
        val sound = note(1_000)
        repeat(VoiceNote.MOST) {
            assertTrue(g.session.speak(sound))
            assertTrue(t.host.speak(sound))
        }
        assertFalse(g.session.speak(sound))
        assertFalse(t.host.speak(sound))
        assertTrue("words are counted apart", g.session.say("still here"))
        t.net.pump()
        repeat(30) { n -> for (p in Pieces.of(sound)) g.line.send(Protocol.encode(Msg.AskNote(n, p))) }
        t.net.pump()
        assertEquals(VoiceNote.MOST * 2, t.host.chat.count { it.seat == 2 && it.note > 0 })
        // The sound goes when the line does.
        val first = t.host.chat.first()
        for (round in 1..10) {
            t.now += Chat.WINDOW_NANOS
            repeat(Chat.MOST) { t.host.say("$round $it") }
        }
        t.net.pump()
        assertEquals(listOf(null, null), t.hold(first))
        t.assertClean()
    }

    @Test
    fun aFullRecordFitsInOneMessage() {
        val t = Table(3)
        // Three bytes a letter, the most a line this long can take.
        repeat(Chat.KEEP) {
            t.now += Chat.WINDOW_NANOS
            assertTrue(t.host.say("\u0915".repeat(Chat.MAX)))
        }
        val s = t.host.state!!
        val full = Msg.Full(RULES_VERSION, s.matchId, 1, ludo.core.net.TableDto(emptyList()), SavedTable.of(s).state, s.hash(), t.host.chat)
        assertTrue(Protocol.encode(full).size < 32 * 1024)
        // Nor may a piece of a note come near the longest frame there can be.
        for (p in Pieces.of(note(15_000))) assertTrue(Protocol.encode(Msg.Note(3, Int.MIN_VALUE, p)).size < 9 * 1024)
    }

    // -------------------------------------------------------------------- other

    @Test
    fun passAndPlayNeedsNoNetwork() {
        val rng = Rng(8)
        val keeper = MemoryKeeper()
        var s = LocalSession(Rules.newMatch(1, listOf(0, 1, 2)), List(4) { "P$it" }, keeper) { 1 + rng.nextInt(6) }
        var n = 0
        while (!s.state!!.isOver) {
            if (s.canRoll()) assertTrue(s.roll()) else assertTrue(s.move(Bot.pick(s.state!!, rng)))
            if (++n % 100 == 0) {
                val before = s.state!!.hash()
                s = LocalSession(SavedTable.decode(keeper.saved!!.encode())!!, List(4) { "P$it" }, keeper) { 1 + rng.nextInt(6) }
                assertEquals(before, s.state!!.hash())
            }
        }
        s.askAgain()
        assertEquals(2, s.state!!.game)
    }

    @Test
    fun namesAreMadeFitToShow() {
        assertEquals("Asha", Names.clean("  Asha\n"))
        assertEquals("Player", Names.clean(" \u0000\t"))
        assertEquals("abcdefghijkl", Names.clean("abcdefghijklmnop"))
        assertEquals("evil", Names.clean("\u202Eevil"))
        assertEquals("abcdefghijk", Names.clean("abcdefghijk\uD83D\uDE00"))
        assertEquals(Names.clean("abcdefghijk\uD83D\uDE00"), Names.clean(Names.clean("abcdefghijk\uD83D\uDE00")))
    }

    private companion object {
        const val SMIRK = "\uD83D\uDE0F"
        const val FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
    }
}

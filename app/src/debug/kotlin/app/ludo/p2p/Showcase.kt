package app.ludo.p2p

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.ludo.p2p.data.Reactions
import ludo.core.match.GuestSession
import ludo.core.match.HostSession
import ludo.core.match.LocalSession
import ludo.core.match.MemoryKeeper
import ludo.core.match.SavedPlayer
import ludo.core.match.SavedTable
import ludo.core.match.TableSession
import ludo.core.net.MemoryHub
import ludo.core.net.toDto
import ludo.core.rules.GameState
import ludo.core.rules.HOME
import ludo.core.rules.OFF
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS
import ludo.core.rules.TOKENS
import ludo.core.rules.YARD

/** Whether the app listens to the test scripts. Never in a release. */
const val TESTING = true

/**
 * Tables stopped at a chosen moment, so that every state of the screen can be
 * photographed and compared. The other players are real sessions in this same
 * process, joined by a pretend network.
 *
 *     adb shell am start -n app.ludo.p2p/.MainActivity --es show NAME
 *
 * See scripts/look.sh for the names.
 */
object Showcase {
    private const val MATCH = 20261225L
    private val plain = listOf("Ankit", "Meera", "Sly", "Ravi")
    private val awkward = listOf("मीरा शर्मा", "WWWWWWWWWWWW", "Jo", "Maximilian J")

    fun session(context: Context, name: String): TableSession? = when (name) {
        "mid" -> online(3) { play(die = 4, mover = 1) }
        "theirs", "lesson", "lessonlines" -> online(3) { play(die = 0, mover = 2) }
        "myroll" -> online(3) { play(die = 0, mover = 1) }
        "two" -> online(1) {
            seat(0, 20, 33, YARD, YARD)
            seat(2, 4, YARD, YARD, HOME)
            roll(2)
        }
        "crowd" -> online(3) {
            // The star square 8 steps on from seat 1's start, seen from each seat, and piles of every height.
            seat(0, 21, 21, 40, YARD)
            seat(1, 8, 8, 8, 24)
            seat(2, 47, 47, 47, 12)
            seat(3, 34, 5, 5, YARD)
            choose(1, 3)
        }
        "capture" -> online(3) {
            seat(0, 19, 30, YARD, YARD)
            seat(1, 2, 10, 24, YARD)
            seat(2, 44, 12, YARD, HOME)
            seat(3, 34, 51, YARD, HOME)
            choose(1, 4)
        }
        "nearly" -> online(3) {
            seat(0, HOME, HOME, HOME, 50)
            seat(1, HOME, HOME, HOME, 52)
            seat(2, HOME, HOME, 33, 14)
            seat(3, HOME, 45, 20, YARD)
            roll(0)
        }
        "names" -> online(3, awkward) { play(die = 0, mover = 0) }
        "away" -> online(3, away = 2) { play(die = 0, mover = 2) }
        "win", "chat" -> online(3) {
            if (name == "chat") return@online play(die = 0, mover = 2)
            seat(0, HOME, HOME, HOME, HOME)
            seat(1, HOME, HOME, HOME, HOME)
            seat(2, HOME, HOME, HOME, 41)
            seat(3, HOME, 30, 12, YARD)
            place[1] = 1
            place[0] = 2
            place[2] = 3
            place[3] = 4
            phase = Phase.OVER
        }.also { if (name == "chat") talk(it) }
        "faces" -> online(3) { play(die = 0, mover = 1) }.also(::react)
        "bubble" -> online(3) { play(die = 0, mover = 1) }.also(::talk)
        "notes" -> online(3) { play(die = 0, mover = 1) }.also(::speak)
        // Every kind of company there can be on a safe square, and beside it.
        "safe" -> online(3) {
            seat(0, 0, 8, 26, YARD)
            seat(1, 8, 8, 13, 1)
            seat(2, 47, 21, 34, HOME)
            seat(3, 34, 8, 9, YARD)
            choose(1, 5)
        }
        "joining" -> GuestSession(MemoryHub().guest("g1"), "Meera", null, MemoryKeeper())
        "refused" -> {
            hub = MemoryHub()
            HostSession(hub.host, "host", plain[0], MATCH, null, MemoryKeeper())
            hub.host.connect()
            val line = hub.guest("g1")
            GuestSession(line, "Meera", null, MemoryKeeper(), rulesVersion = 1).also {
                line.connect()
                hub.pump()
            }
        }
        "dicefail" -> SavedTable(
            MATCH, 1, listOf(SavedPlayer(0, "host", plain[0]), SavedPlayer(1, "", plain[1])), null, 1, "The roll was changed after both halves were fixed.",
        ).let { GuestSession(MemoryHub().guest("g1"), "Meera", it, MemoryKeeper()) }
        "lobbyhost" -> lobby(host = true)
        "lobbyguest" -> lobby(host = false)
        "pass2" -> local(2) {
            seat(0, 14, YARD, YARD, YARD)
            seat(2, 6, 22, YARD, YARD)
            roll(2)
        }
        // These play themselves on: the only move is made after a moment.
        "winning" -> local(2) {
            seat(0, HOME, HOME, HOME, 53)
            seat(2, HOME, 22, 30, YARD)
            choose(0, 3)
        }
        "gethome" -> local(4) {
            seat(0, HOME, 53, YARD, YARD)
            seat(1, 12, YARD, YARD, YARD)
            seat(2, 30, YARD, YARD, YARD)
            seat(3, 8, YARD, YARD, YARD)
            choose(0, 3)
        }
        "takes" -> local(2) {
            seat(0, 19, YARD, YARD, YARD)
            seat(2, 49, YARD, YARD, 3)
            choose(0, 4)
        }
        "pass4" -> local(4) { play(die = 5, mover = 0) }
        else -> null
    }

    // --------------------------------------------------------- positions

    private fun GameState.seat(seat: Int, vararg at: Int) {
        for (t in 0 until TOKENS) tokens[seat * TOKENS + t] = at[t]
    }

    private fun GameState.roll(seat: Int) {
        phase = Phase.ROLL
        toMove = seat
        die = 3
    }

    private fun GameState.choose(seat: Int, rolled: Int) {
        phase = Phase.MOVE
        toMove = seat
        die = rolled
    }

    /** The middle of a match: everyone has something out and something at stake. */
    private fun GameState.play(die: Int, mover: Int) {
        seat(0, 27, 3, YARD, HOME)
        seat(1, 15, 38, 53, YARD)
        seat(2, 9, 9, 31, YARD)
        seat(3, 22, YARD, HOME, HOME)
        if (die == 0) roll(mover) else choose(mover, die)
    }

    private fun position(players: Int, set: GameState.() -> Unit): GameState {
        val s = Rules.newMatch(MATCH, Rules.seatsFor(players))
        s.seq = 100
        s.roll = 40
        s.apply(set)
        for (seat in 0 until SEATS) if (!s.inGame[seat]) s.seat(seat, OFF, OFF, OFF, OFF)
        return s
    }

    // ------------------------------------------------------------ tables

    private fun local(players: Int, set: GameState.() -> Unit): TableSession =
        LocalSession(position(players, set), listOf("Red", "Green", "Yellow", "Blue"), MemoryKeeper()) { 4 }

    private var hub = MemoryHub()
    private var others: List<TableSession> = emptyList()

    /** This phone is the first guest, so with four players it holds seat 1. */
    private fun online(guests: Int, names: List<String> = plain, away: Int = -1, set: GameState.() -> Unit): TableSession {
        val state = position(guests + 1, set)
        val seats = Rules.seatsFor(guests + 1)
        hub = MemoryHub()
        val saved = SavedTable(MATCH, 0, seats.mapIndexed { i, s -> SavedPlayer(s, if (i == 0) "host" else "g$i", names[s]) }, state.toDto())
        val host = HostSession(hub.host, "host", names[0], MATCH, saved, MemoryKeeper())
        hub.host.connect()
        val all = (1..guests).map { i ->
            val line = hub.guest("g$i")
            GuestSession(line, names[seats[i]], null, MemoryKeeper()).also { if (seats[i] != away) line.connect() }
        }
        others = listOf<TableSession>(host) + all.drop(1)
        hub.pump()
        keepPumping()
        return all.first()
    }

    private fun lobby(host: Boolean): TableSession {
        hub = MemoryHub()
        val table = HostSession(hub.host, "host", plain[0], MATCH, null, MemoryKeeper())
        hub.host.connect()
        val all = (1..2).map { i ->
            val line = hub.guest("g$i")
            GuestSession(line, plain[i], null, MemoryKeeper()).also { line.connect() }
        }
        others = all + table
        hub.pump()
        keepPumping()
        return if (host) table else all.first()
    }

    private fun talk(mine: TableSession) = later {
        others[0].say("Good luck, everyone")
        others[1].say("नमस्ते 👋")
        hub.pump()
        mine.say("You will need it more than I do")
        hub.pump()
        others[0].say("We will see about that. I have two home already.")
    }

    /** Seconds of nothing, in frames as a recorder writes them: enough to be sent, shown and played. */
    private fun hush(seconds: Int): ByteArray {
        val frame = byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0x60, 0x40, 0x01, 0x7f, 0xfc.toByte(), 0x01, 0x18, 0x20, 0x07)
        return ByteArray(frame.size * (seconds * 1000 / 64)) { frame[it % frame.size] }
    }

    private fun speak(mine: TableSession) = later {
        others[0].say("Sun rahe ho?")
        others[1].speak(hush(6))
        hub.pump()
        mine.speak(hush(3))
    }

    private fun react(mine: TableSession) = later {
        others[0].react(Reactions.FIRST[0])
        others[1].react(Reactions.FIRST[2])
        others[2].react(Reactions.FIRST[1])
        mine.react(Reactions.FIRST[3])
    }

    private val handler = Handler(Looper.getMainLooper())

    private fun later(what: () -> Unit) {
        handler.postDelayed({
            what()
            hub.pump()
        }, 1_500)
    }

    /** Carry messages for as long as this table is the one being shown. */
    private fun keepPumping() {
        val mine = hub
        val step = object : Runnable {
            override fun run() {
                if (mine !== hub) return
                mine.pump()
                handler.postDelayed(this, 50)
            }
        }
        handler.post(step)
    }
}

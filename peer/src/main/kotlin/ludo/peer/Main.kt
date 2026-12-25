package ludo.peer

import ludo.core.match.Bot
import ludo.core.match.GuestSession
import ludo.core.match.Half
import ludo.core.match.HalfKind
import ludo.core.match.Halves
import ludo.core.match.HostSession
import ludo.core.match.Keeper
import ludo.core.match.MemoryKeeper
import ludo.core.match.Rng
import ludo.core.match.SavedTable
import ludo.core.match.TableSession
import ludo.core.net.ChatLine
import ludo.core.net.Face
import ludo.core.net.Protocol
import ludo.core.rules.Effect
import ludo.core.rules.GameState
import ludo.core.rules.RULES_VERSION
import ludo.net.Iroh
import ludo.net.IrohGuestTransport
import ludo.net.IrohHubTransport
import ludo.net.IrohTransport
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import kotlin.random.Random
import kotlin.system.exitProcess

/**
 * A Ludo player with no screen, for testing network play from a terminal. It
 * speaks the same protocol as the app over the same transport, picks its moves
 * with the test bot, and prints the sequence number and hash after every event
 * so that phones can be compared line by line.
 *
 *     peer host [--players N] [options]
 *     peer join <invite> [options]
 *
 *     --players N        host: start once N people are seated (default 2)
 *     --events N         stop acting once the match has seen N events (default: never)
 *     --games N          ask for another game until N have been played (default 1)
 *     --name NAME, --seed S
 *     --pace MS          wait this long before each action (default 0)
 *     --key-file FILE    keep the identity in FILE, and the table beside it, so
 *                        that a restarted player returns to its own seat
 *     --rules-version N  claim to play by version N of the rules
 *     --log LEVEL        print the network library's own log, for example debug
 *     --cheat-dice       change its half of a roll after seeing the other half
 *
 * Typing `events N` moves the stopping point, `say WORDS` speaks, `react N`
 * pulls the Nth face, `leave` leaves the game for good and `quit` just goes away.
 */
fun main(args: Array<String>) {
    val command = args.firstOrNull()
    val invite = if (command == "join") args.getOrNull(1) ?: usage() else null
    if (command != "host" && command != "join") usage()
    val options = args.drop(if (command == "join") 2 else 1)
    fun option(name: String): String? = options.indexOf(name).takeIf { it >= 0 }?.let { options.getOrNull(it + 1) }

    // What the network library itself has to say, on standard output: debug, trace, ...
    option("--log")?.let { computer.iroh.setLogLevel(computer.iroh.LogLevel.valueOf(it.uppercase())) }

    val player = Player(
        invite = invite,
        seats = option("--players")?.toInt() ?: 2,
        stopAt = option("--events")?.toInt() ?: Int.MAX_VALUE,
        games = option("--games")?.toInt() ?: 1,
        name = option("--name") ?: "Terminal",
        seed = option("--seed")?.toLong() ?: 1L,
        paceMs = option("--pace")?.toLong() ?: 0L,
        keyFile = option("--key-file")?.let(::File),
        rulesVersion = option("--rules-version")?.toInt() ?: RULES_VERSION,
        cheat = "--cheat-dice" in options,
    )
    player.start()
    while (true) {
        val words = (readlnOrNull() ?: break).trim().split(' ')
        when (words[0]) {
            "events" -> words.getOrNull(1)?.toIntOrNull()?.let { player.stopAt = it }
            "say" -> player.speak(words.drop(1).joinToString(" "))
            // A file of AAC in ADTS frames, as VoiceNote describes it.
            "note" -> words.getOrNull(1)?.let(::File)?.takeIf { it.exists() }?.let { player.note(it.readBytes()) }
            "react" -> words.getOrNull(1)?.toIntOrNull()?.let(Face.entries::getOrNull)?.let(player::react)
            "leave" -> {
                player.leave()
                Thread.sleep(2_000)
                exitProcess(0)
            }
            "quit" -> exitProcess(0)
        }
    }
    // Input closed, as it is under a script: keep playing.
    Thread.currentThread().join()
}

private fun usage(): Nothing {
    System.err.println(
        "usage: peer host|join <invite> [--players N] [--events N] [--games N] [--name NAME] [--seed S] [--pace MS]\n" +
            "            [--key-file FILE] [--rules-version N] [--cheat-dice]",
    )
    exitProcess(2)
}

private fun say(line: String) {
    println("LUDO_TEST $line")
    System.out.flush()
}

/** Keeps the table and the dice halves next to the key. */
private class FileKeeper(private val base: File) : Keeper {
    private fun beside(what: String) = File(base.path + "." + what)
    private fun write(what: String, text: String) {
        val part = beside("$what.part")
        part.writeText(text)
        check(part.renameTo(beside(what)))
    }

    fun load(): SavedTable? = beside("table").takeIf { it.exists() }?.let { SavedTable.decode(it.readText()) }
    override fun save(table: SavedTable) = write("table", table.encode())
    override fun half(kind: HalfKind): Half? =
        beside(kind.name.lowercase()).takeIf { it.exists() }?.let { Protocol.json.decodeFromString(Half.serializer(), it.readText()) }

    override fun keep(kind: HalfKind, half: Half) = write(kind.name.lowercase(), Protocol.json.encodeToString(Half.serializer(), half))
}

private class Player(
    invite: String?,
    private val seats: Int,
    @Volatile var stopAt: Int,
    private val games: Int,
    name: String,
    seed: Long,
    private val paceMs: Long,
    keyFile: File?,
    rulesVersion: Int,
    cheat: Boolean,
) {
    // Everything that touches the session runs on this one thread.
    private val table = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "table").apply { isDaemon = true } }
    private val rng = Rng(seed)
    private val key: ByteArray = keyFile?.takeIf { it.exists() }?.readBytes()
        ?: Iroh.newSecretKey().also { keyFile?.writeBytes(it) }
    private val keeper: Keeper = keyFile?.let { FileKeeper(it) } ?: MemoryKeeper()
    private val saved = (keeper as? FileKeeper)?.load()
    private val forgery = if (cheat) Halves.SIXES else null

    private val hub = if (invite == null) IrohHubTransport(key, table) { say("log $it") } else null
    private val line = if (invite != null) IrohGuestTransport(key, invite, table) { say("log $it") } else null
    private val transport: IrohTransport = hub ?: line!!

    private val host = hub?.let {
        HostSession(it, Iroh.endpointIdOf(key), name, Random.nextLong(1, Long.MAX_VALUE), saved, keeper, rulesVersion, forgery)
    }
    private val guest = line?.let { GuestSession(it, name, saved, keeper, rulesVersion, forgery) }
    private val session: TableSession = host ?: guest!!

    private var saidTicket: String? = null
    private var saidStatus: String? = null
    private var saidSynced = false
    private var saidEnd = false
    private var saidAlarm = false
    private var restedSince = System.nanoTime()

    fun start() {
        session.listener = object : TableSession.Listener {
            override fun onEffects(effects: List<Effect>, state: GameState) {
                restedSince = System.nanoTime()
                sayState(state)
            }

            override fun onSaid(line: ChatLine) {
                say("said seat=${line.seat} text=${line.text}")
                session.soundOf(line)?.let { say("noted seat=${line.seat} ms=${line.note} sum=${CRC32().apply { update(it) }.value}") }
            }

            override fun onReacted(seat: Int, face: Face) = say("reacted seat=$seat face=$face")
            override fun onChanged() = report()
        }
        table.execute { transport.connect() }
        table.scheduleWithFixedDelay(::tick, 20, 20, TimeUnit.MILLISECONDS)
    }

    fun speak(text: String) = table.execute { if (!session.say(text)) say("not said") }

    fun note(sound: ByteArray) = table.execute { if (!session.speak(sound)) say("not said") }

    fun react(face: Face) = table.execute { if (!session.react(face)) say("not said") }

    fun leave() = table.execute {
        guest?.leave()
        host?.closeTable()
        transport.close()
    }

    private fun tick() {
        try {
            report()
            if (host != null) {
                host.setLinks(hub!!.paths.value)
                if (host.state == null && host.players.count { it.here } >= seats) host.start()
            }
            val s = session.state ?: return
            if (s.isOver) {
                if (s.game < games && (host == null || 0 !in host.again) && guest?.wantsAgain != true) session.askAgain()
                return
            }
            if (s.seq >= stopAt || System.nanoTime() - restedSince < paceMs * 1_000_000L) return
            if (session.canRoll()) session.roll() else if (session.canMove()) session.move(Bot.pick(s, rng))
        } catch (t: Throwable) {
            say("error $t")
        }
    }

    private fun report() {
        val ticket = hub?.ticket?.value
        if (ticket != null && ticket != saidTicket) {
            saidTicket = ticket
            say("ticket=$ticket")
        }
        val status = transport.status.value.toString().substringBefore("(")
        if (status != saidStatus) {
            saidStatus = status
            say("status=$status")
        }
        val alarm = session.diceAlarm
        if (alarm != null && !saidAlarm) say("dice-alarm $alarm")
        saidAlarm = alarm != null
        if (!saidEnd && guest?.refusal != null) {
            saidEnd = true
            say("refused=${guest.refusal}")
        }
        val s = session.state
        val synced = s != null && (guest == null || guest.synced)
        if (synced && !saidSynced) say("synced seq=${s.seq} hash=${s.hash()}")
        saidSynced = synced
    }

    private fun sayState(s: GameState) = say(
        "state seq=${s.seq} hash=${s.hash()} game=${s.game} repairs=${session.repairs} refused=${session.refused} " +
            "dice=${session.diceFailures} over=${s.isOver}",
    )
}

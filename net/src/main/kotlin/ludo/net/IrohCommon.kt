package ludo.net

import computer.iroh.BiStream
import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointOptions
import computer.iroh.EndpointTicket
import computer.iroh.SecretKey
import computer.iroh.presetN0
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong

/** What a transport is doing, for the screen. */
sealed interface Status {
    /** Not running: before connecting, while paused, or after closing. */
    data object Idle : Status
    data object Starting : Status

    /** Host: reachable, and the invite works. */
    data object Open : Status

    /** Guest: trying to reach the host. */
    data class Dialing(val attempt: Int) : Status

    /** Guest: talking to the host. [path] says whether directly or through a relay. */
    data class Connected(val path: String) : Status
    data class Failed(val reason: String) : Status
}

/** Keys and invites. */
object Iroh {
    fun newSecretKey(): ByteArray = SecretKey.generate().toBytes()

    fun endpointIdOf(secretKey: ByteArray): String = SecretKey.fromBytes(secretKey).public().toString()

    fun isValidInvite(text: String): Boolean = runCatching { EndpointTicket.fromString(text.trim()) }.isSuccess

    /** The endpoint ID an invite points at, or null if it does not parse. */
    fun hostIdOf(invite: String): String? =
        runCatching { EndpointTicket.fromString(invite.trim()).endpointAddr().id().toString() }.getOrNull()
}

internal val ALPN: ByteArray = "ludo-p2p/1".toByteArray(Charsets.UTF_8)

/** A zero length: tells the other side a stream exists, or that this side is still alive. */
internal val GREETING = byteArrayOf(0, 0, 0, 0)
private val EMPTY = ByteArray(0)

/** Largest message accepted. The whole table is about 1 KB. */
private const val MAX_FRAME = 64 * 1024

internal const val CLOSE_NORMAL = 0L
private const val PATH_POLL_MS = 1_000L
private const val HEARTBEAT_MS = 2_500L
private const val SILENCE_MS = 8_000L
private const val SHUTDOWN_TIMEOUT_MS = 3_000L

/** How long a finished line stays open so that its last messages arrive. */
internal const val LINGER_MS = 800L

/**
 * One key, one endpoint. Leaving a game and starting another at once would
 * otherwise put two endpoints with the same identity on the network.
 */
private val keyLocks = ConcurrentHashMap<String, Mutex>()
internal fun lockFor(secretKey: ByteArray): Mutex = keyLocks.getOrPut(Iroh.endpointIdOf(secretKey)) { Mutex() }

/** Bind, retrying while the device is offline. */
internal suspend fun bindEndpoint(secretKey: ByteArray, log: (String) -> Unit): Endpoint {
    var attempt = 0
    while (true) {
        try {
            return Endpoint.bind(EndpointOptions(preset = presetN0(), secretKey = secretKey, alpns = listOf(ALPN)))
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            attempt++
            log("bind failed (attempt $attempt): ${describe(t)}")
            delay(backoffMs(attempt))
        }
    }
}

internal suspend fun shutDown(ep: Endpoint?) {
    ep ?: return
    withContext(NonCancellable) {
        withTimeoutOrNull(SHUTDOWN_TIMEOUT_MS) {
            try {
                ep.shutdown()
            } catch (_: Throwable) {
                // Already closed.
            }
        }
    }
}

/**
 * One live connection carrying messages both ways on one stream, each as a
 * 4-byte big-endian length and then the payload.
 */
internal class Line(private val conn: Connection, private val stream: BiStream, private val log: (String) -> Unit) {
    private val out = Channel<ByteArray>(Channel.UNLIMITED)

    fun send(frame: ByteArray) {
        out.trySend(frame)
    }

    /** Send what is queued, then hang up. */
    fun finish() {
        out.close()
    }

    /** Pump until the connection ends or [finish] has run its course. */
    suspend fun run(onPath: (String) -> Unit, onMessage: (ByteArray) -> Unit) {
        val send = stream.send()
        val recv = stream.recv()
        try {
            coroutineScope {
                onPath(describePath(conn))
                val writer = launch {
                    for (frame in out) send.writeAll(lengthPrefixed(frame))
                    delay(LINGER_MS)
                    hangUp("bye")
                }
                // QUIC alone takes half a minute to give up on a phone that has
                // vanished. An empty frame every couple of seconds lets each
                // side notice within a few.
                val lastHeard = AtomicLong(System.nanoTime())
                val heartbeat = launch {
                    while (isActive) {
                        delay(HEARTBEAT_MS)
                        out.trySend(EMPTY)
                    }
                }
                val monitor = launch {
                    while (isActive) {
                        delay(PATH_POLL_MS)
                        onPath(describePath(conn))
                        if (System.nanoTime() - lastHeard.get() > SILENCE_MS * 1_000_000L) {
                            log("nothing heard for ${SILENCE_MS}ms, dropping the connection")
                            // Closing makes the read below fail, which ends the line.
                            hangUp("silent")
                            break
                        }
                    }
                }
                try {
                    while (isActive) {
                        val length = readInt(recv.readExact(4u))
                        lastHeard.set(System.nanoTime())
                        if (length == 0) continue
                        if (length < 0 || length > MAX_FRAME) error("bad frame length $length")
                        onMessage(recv.readExact(length.toUInt()))
                    }
                } finally {
                    writer.cancel()
                    heartbeat.cancel()
                    monitor.cancel()
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            log("line ended: ${describe(t)}")
        } finally {
            out.close()
            hangUp("bye")
        }
    }

    private fun hangUp(why: String) {
        try {
            conn.close(CLOSE_NORMAL, why.toByteArray())
        } catch (_: Throwable) {
            // Already closed.
        }
    }
}

internal fun Executor.post(block: () -> Unit) {
    try {
        execute(block)
    } catch (_: Throwable) {
        // The executor was shut down while a callback was in flight.
    }
}

private fun describePath(conn: Connection): String = try {
    val paths = conn.paths()
    val selected = paths.firstOrNull { it.isSelected } ?: paths.firstOrNull()
    when {
        selected == null -> "connecting"
        selected.isRelay -> "relayed ${selected.rttMs}ms"
        selected.isIp -> "direct ${selected.rttMs}ms"
        else -> "unknown"
    }
} catch (_: Throwable) {
    "unknown"
}

internal fun backoffMs(attempt: Int): Long = when {
    attempt <= 1 -> 300L
    attempt == 2 -> 600L
    attempt == 3 -> 1_200L
    attempt == 4 -> 2_000L
    else -> 3_000L
}

internal fun describe(t: Throwable): String = t.message ?: t.toString()

private fun lengthPrefixed(frame: ByteArray): ByteArray {
    val n = frame.size
    val out = ByteArray(4 + n)
    for (i in 0 until 4) out[i] = (n ushr (24 - 8 * i)).toByte()
    frame.copyInto(out, 4)
    return out
}

private fun readInt(b: ByteArray): Int = b.fold(0) { n, x -> (n shl 8) or (x.toInt() and 0xff) }

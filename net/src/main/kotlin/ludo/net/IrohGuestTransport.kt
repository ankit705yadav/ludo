package ludo.net

import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointTicket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import ludo.core.net.Transport
import java.util.concurrent.Executor

/** A guest's side: dials the host named in the [invite], and again with backoff whenever the line drops. */
class IrohGuestTransport(
    secretKey: ByteArray,
    private val invite: String,
    callbacks: Executor,
    log: (String) -> Unit = {},
) : IrohTransport(secretKey, callbacks, log), Transport {

    override var listener: Transport.Listener? = null

    @Volatile
    private var line: Line? = null

    /** Tries in a row that came to nothing. */
    @Volatile
    private var attempt = 0

    override fun connect() {
        attempt = 0
        super.connect()
    }

    override fun send(frame: ByteArray) {
        line?.send(frame)
    }

    override suspend fun finishLines() {
        val open = line ?: return
        open.finish()
        status.first { it !is Status.Connected }
    }

    internal override suspend fun serve(ep: Endpoint): Boolean {
        val ticketAddr = EndpointTicket.fromString(invite).endpointAddr()
        val hostId = ticketAddr.id()
        while (!closed) {
            mutableStatus.value = Status.Dialing(attempt)
            // The relay named in a ticket goes stale if the host moves to a
            // different one, so every fourth try looks the host up by ID alone.
            // Tries are kept short: a dial begun while the host's app is in
            // the background never completes, and the sooner it is given up,
            // the sooner the next one finds the host back.
            val lookup = attempt % 4 == 3
            val addr = if (lookup) EndpointAddr(hostId, null, emptyList()) else ticketAddr
            val lasted = try {
                withTimeoutOrNull(if (lookup) LOOKUP_TIMEOUT_MS else DIAL_TIMEOUT_MS) { ep.connect(addr, ALPN) }?.let { conn ->
                    val stream = conn.openBi()
                    // A stream only exists for the other side once it carries data.
                    stream.send().writeAll(GREETING)
                    val since = System.nanoTime()
                    talk(Line(conn, stream, log))
                    (System.nanoTime() - since) / 1_000_000
                } ?: 0L.also { log("no answer (attempt $attempt${if (lookup) ", by lookup" else ""})") }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                log("dial failed (attempt $attempt): ${describe(t)}")
                0L
            }
            // A line that lasted is a fresh start; one that died at once is another failed try.
            attempt = if (lasted > STABLE_MS) 0 else attempt + 1
            if (!closed) delay(backoffMs(attempt))
            // A run of failures may be this end's doing: an endpoint can hold on
            // to a way to the host that no longer works. A new one starts clean.
            if (attempt > 0 && attempt % TRIES_PER_ENDPOINT == 0) {
                log("starting over after $attempt tries")
                return true
            }
        }
        return false
    }

    private suspend fun talk(open: Line) {
        line = open
        callbacks.post { listener?.onConnected() }
        try {
            open.run(
                onPath = { mutableStatus.value = Status.Connected(it) },
                onMessage = { body -> callbacks.post { listener?.onMessage(body) } },
            )
        } finally {
            line = null
            mutableStatus.value = Status.Dialing(0)
            callbacks.post { listener?.onDisconnected() }
        }
    }

    private companion object {
        const val DIAL_TIMEOUT_MS = 4_000L
        const val LOOKUP_TIMEOUT_MS = 8_000L
        const val TRIES_PER_ENDPOINT = 4
        const val STABLE_MS = 5_000L
    }
}

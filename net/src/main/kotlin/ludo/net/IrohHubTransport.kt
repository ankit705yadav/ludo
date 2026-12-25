package ludo.net

import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointTicket
import computer.iroh.Incoming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import ludo.core.net.HubTransport
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/**
 * The host's side: an endpoint that waits for guests and keeps one line to
 * each, known by the endpoint ID its connection has proved. Who may stay is
 * decided above; this only limits how many can knock at once.
 */
class IrohHubTransport(
    secretKey: ByteArray,
    callbacks: Executor,
    log: (String) -> Unit = {},
) : IrohTransport(secretKey, callbacks, log), HubTransport {

    private class Guest(val line: Line, val job: Job)

    override var listener: HubTransport.Listener? = null

    private val mutableTicket = MutableStateFlow<String?>(null)

    /** The invite to share, available once the endpoint is online. */
    val ticket: StateFlow<String?> = mutableTicket

    private val mutablePaths = MutableStateFlow<Map<String, String>>(emptyMap())

    /** How each connected guest is reached. */
    val paths: StateFlow<Map<String, String>> = mutablePaths

    private val guests = ConcurrentHashMap<String, Guest>()

    override fun send(peer: String, frame: ByteArray) {
        guests[peer]?.line?.send(frame)
    }

    override fun drop(peer: String) {
        guests[peer]?.line?.finish()
    }

    override suspend fun finishLines() {
        val all = guests.values.toList()
        for (g in all) g.line.finish()
        for (g in all) g.job.join()
    }

    internal override suspend fun serve(ep: Endpoint): Boolean = coroutineScope {
        // The ticket is only dialable from elsewhere once the endpoint has a
        // home relay. Do not wait forever: on a network with no relay access a
        // phone on the same network can still connect by direct address.
        if (withTimeoutOrNull(ONLINE_TIMEOUT_MS) { ep.online() } == null) {
            log("no relay after ${ONLINE_TIMEOUT_MS}ms, continuing with direct addresses only")
        }
        mutableTicket.value = inviteFor(ep)
        mutableStatus.value = Status.Open

        val seating = Mutex()
        val knocking = Semaphore(MAX_KNOCKING)
        while (isActive) {
            val incoming = ep.acceptNext() ?: break
            knocking.acquire()
            // On its own, so that one slow guest does not hold up the rest.
            launch {
                try {
                    admit(incoming, seating, this@coroutineScope)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    // "authentication failed" is usually not a guest at all: relay
                    // servers measure the network, and their late packets land here.
                    log("knock came to nothing, often only a relay's late probe: ${describe(t)}")
                } finally {
                    knocking.release()
                }
            }
        }
        false
    }

    private suspend fun admit(incoming: Incoming, seating: Mutex, scope: CoroutineScope) {
        val conn = withTimeoutOrNull(STREAM_TIMEOUT_MS) { incoming.accept().connect() } ?: return
        val peer = conn.remoteId().toString()
        // Resolves once the guest has written its greeting.
        val stream = withTimeoutOrNull(STREAM_TIMEOUT_MS) { conn.acceptBi() }
        if (stream == null) {
            conn.close(CLOSE_NORMAL, "no stream".toByteArray())
            return
        }
        seating.withLock {
            // The same player reconnecting replaces their old line, which is
            // over and reported so before the new one is.
            guests[peer]?.job?.cancelAndJoin()
            if (guests.size >= MAX_LINES) {
                conn.close(CLOSE_NORMAL, "busy".toByteArray())
                return
            }
            val line = Line(conn, stream, log)
            val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    line.run(
                        onPath = { path -> mutablePaths.update { it + (peer to path) } },
                        onMessage = { body -> callbacks.post { listener?.onMessage(peer, body) } },
                    )
                } finally {
                    guests.remove(peer)
                    mutablePaths.update { it - peer }
                    callbacks.post { listener?.onDisconnected(peer) }
                }
            }
            guests[peer] = Guest(line, job)
            callbacks.post { listener?.onConnected(peer) }
            job.start()
        }
    }

    /**
     * The invite carries the endpoint ID and home relay but not the direct
     * addresses. Those are exchanged through the relay while a connection is
     * being set up, and leaving them out keeps private network addresses out
     * of chat apps and the invite short.
     */
    private fun inviteFor(ep: Endpoint): String {
        val full = ep.addr()
        val relay = full.relayUrl()
        val shared = if (relay != null) EndpointAddr(full.id(), relay, emptyList()) else full
        return EndpointTicket.fromAddr(shared).toString()
    }

    private companion object {
        const val ONLINE_TIMEOUT_MS = 10_000L
        const val STREAM_TIMEOUT_MS = 15_000L

        /** Three guests, and room for a few to be told the game is full. */
        const val MAX_LINES = 8
        const val MAX_KNOCKING = 8
    }
}

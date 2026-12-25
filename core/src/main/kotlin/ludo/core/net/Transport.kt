package ludo.core.net

/**
 * A guest's line to the host: whole messages, in order, without loss, for as
 * long as it is connected.
 *
 * An implementation keeps trying to reach the host from [connect] until
 * [close], including after a drop, so the layer above only reacts to
 * [Listener.onConnected] and [Listener.onDisconnected]. All listener calls
 * arrive on one thread.
 */
interface Transport {
    var listener: Listener?

    fun connect()

    /** Queue a message. Dropped without error while disconnected. */
    fun send(frame: ByteArray)

    /** Stop for good. What was already queued is given a moment to go out. */
    fun close()

    interface Listener {
        fun onConnected()
        fun onMessage(frame: ByteArray)
        fun onDisconnected()
    }
}

/**
 * The host's side of the same thing: one line per guest, told apart by the
 * guest's ID, which the connection itself has proved. A guest that comes back
 * replaces its own old line and nobody else's; the layer above hears the old
 * one end before the new one begins.
 */
interface HubTransport {
    var listener: Listener?

    fun connect()

    fun send(peer: String, frame: ByteArray)

    /** End one guest's line, once what was queued for it has had a moment to go out. */
    fun drop(peer: String)

    fun close()

    interface Listener {
        fun onConnected(peer: String)
        fun onMessage(peer: String, frame: ByteArray)
        fun onDisconnected(peer: String)
    }
}

package ludo.core.net

/**
 * A host and its guests joined inside one process, for tests. Nothing moves
 * until [pump] or [step] is called, so a test decides exactly when messages
 * arrive, and [drop] and [restore] stand in for lost and regained connections.
 */
class MemoryHub {
    private class Mail(val peer: String, val toHost: Boolean, val frame: ByteArray)

    private val mail = ArrayDeque<Mail>()
    private val guests = LinkedHashMap<String, GuestEnd>()
    private val up = LinkedHashSet<String>()

    /** Changes a message from the host on its way to a guest, as a crooked host might. Null loses it. */
    var tamper: ((peer: String, frame: ByteArray) -> ByteArray?)? = null

    var host: HubTransport = HostEnd()
        private set

    private inner class HostEnd : HubTransport {
        override var listener: HubTransport.Listener? = null
        var open = false

        override fun connect() {
            open = true
            for ((id, g) in guests) if (g.wanted) restore(id)
        }

        override fun send(peer: String, frame: ByteArray) {
            if (peer in up) mail.addLast(Mail(peer, false, frame.copyOf()))
        }

        override fun drop(peer: String) {
            // Whatever was queued still arrives first, as on the real thing.
            val left = mail.filter { it.peer == peer && !it.toHost }
            mail.removeAll { it.peer == peer }
            for (m in left) guests[peer]?.listener?.onMessage(m.frame)
            this@MemoryHub.drop(peer)
        }

        override fun close() {
            open = false
            for (id in up.toList()) drop(id)
        }
    }

    private inner class GuestEnd(val id: String) : Transport {
        override var listener: Transport.Listener? = null
        var wanted = false

        override fun connect() {
            wanted = true
            restore(id)
        }

        override fun send(frame: ByteArray) {
            if (id in up) mail.addLast(Mail(id, true, frame.copyOf()))
        }

        override fun close() {
            if (!wanted) return
            wanted = false
            val left = mail.filter { it.peer == id && it.toHost }
            mail.removeAll { it.peer == id }
            for (m in left) host.listener?.onMessage(id, m.frame)
            this@MemoryHub.drop(id)
        }
    }

    fun guest(id: String): Transport = GuestEnd(id).also { guests[id] = it }

    /** The host's phone went away with everything it had not saved. Returns the end its next run uses. */
    fun replaceHost(): HubTransport {
        host.listener = null
        for (id in up.toList()) drop(id)
        return HostEnd().also { host = it }
    }

    fun isUp(id: String): Boolean = id in up

    fun restore(id: String) {
        val g = guests[id] ?: return
        if (!g.wanted || !(host as HostEnd).open || !up.add(id)) return
        host.listener?.onConnected(id)
        g.listener?.onConnected()
    }

    /** Lose one line, and anything still on it. */
    fun drop(id: String) {
        if (!up.remove(id)) return
        mail.removeAll { it.peer == id }
        host.listener?.onDisconnected(id)
        guests[id]?.listener?.onDisconnected()
    }

    /** Deliver one message. False when there is none. */
    fun step(): Boolean {
        val m = mail.removeFirstOrNull() ?: return false
        if (m.toHost) {
            host.listener?.onMessage(m.peer, m.frame)
        } else {
            val change = tamper
            val frame = if (change == null) m.frame else change(m.peer, m.frame) ?: return true
            guests[m.peer]?.listener?.onMessage(frame)
        }
        return true
    }

    fun pump() {
        var n = 0
        while (step()) check(++n < 100_000) { "the two sides never stop talking" }
    }
}

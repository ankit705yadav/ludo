package app.ludo.p2p.data

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import ludo.core.match.Half
import ludo.core.match.HalfKind
import ludo.core.match.Keeper
import ludo.core.match.SavedTable
import ludo.core.net.Names
import ludo.core.net.Protocol
import ludo.net.Iroh

/** How a match is being played on this device. */
enum class Mode { LOCAL, HOST, GUEST }

/**
 * Who this install is: an iroh secret key, created once and kept, and the name
 * the player typed. The endpoint ID comes from the key, so an invite keeps
 * working across restarts and a player gets their own seat back.
 */
class IdentityStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("identity", Context.MODE_PRIVATE)

    val secretKey: ByteArray by lazy {
        val saved = prefs.getString("secret", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
        if (saved != null && saved.size == 32) {
            saved
        } else {
            Iroh.newSecretKey().also { prefs.edit().putString("secret", Base64.encodeToString(it, Base64.NO_WRAP)).commit() }
        }
    }

    val endpointId: String by lazy { Iroh.endpointIdOf(secretKey) }

    var name: String?
        get() = prefs.getString("name", null)
        set(value) = prefs.edit().putString("name", value?.let(Names::clean)).apply()
}

class SavedMatch(
    val mode: Mode,
    val table: SavedTable,
    /** Guest only: the host's invite, to dial again. */
    val invite: String?,
)

/**
 * The match in progress and this phone's dice halves.
 *
 * Everything is written with commit(), which returns once it is on disk. That
 * costs the main thread a few milliseconds, and it is the point: what is sent
 * next depends on it, and a phone killed in between must not come back having
 * forgotten a half it has already promised.
 */
@SuppressLint("ApplySharedPref")
class MatchStore(context: Context) {
    private val table = context.applicationContext.getSharedPreferences("match", Context.MODE_PRIVATE)
    private val halves = context.applicationContext.getSharedPreferences("halves", Context.MODE_PRIVATE)

    inner class MatchKeeper(private val mode: Mode, private val invite: String?) : Keeper {
        private var last: String? = null
        private var stopped = false

        /** The player left. A message still on its way in must not bring the match back. */
        fun stop() {
            stopped = true
        }

        override fun save(table: SavedTable) {
            if (stopped) return
            // A guest has nothing worth keeping until the host has let it in.
            if (mode == Mode.GUEST && table.matchId == 0L) return
            val text = table.encode()
            if (text == last) return
            last = text
            this@MatchStore.table.edit()
                .putString("mode", mode.name)
                .putString("invite", invite)
                .putString("table", text)
                .commit()
        }

        override fun half(kind: HalfKind): Half? = halves.getString(kind.name, null)?.let {
            runCatching { Protocol.json.decodeFromString(Half.serializer(), it) }.getOrNull()
        }

        override fun keep(kind: HalfKind, half: Half) {
            halves.edit().putString(kind.name, Protocol.json.encodeToString(Half.serializer(), half)).commit()
        }
    }

    fun load(): SavedMatch? {
        val mode = table.getString("mode", null)?.let { name -> Mode.entries.firstOrNull { it.name == name } } ?: return null
        val saved = table.getString("table", null)?.let { SavedTable.decode(it) } ?: return null
        val invite = table.getString("invite", null)
        if (mode == Mode.GUEST && invite == null) return null
        if (mode == Mode.LOCAL && saved.state == null) return null
        return SavedMatch(mode, saved, invite)
    }

    /** Forget the match. The halves stay: they are tied to their match and do no harm. */
    fun clear() {
        table.edit().clear().commit()
    }
}

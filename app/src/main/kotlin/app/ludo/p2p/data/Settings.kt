package app.ludo.p2p.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import ludo.core.net.Chat
import ludo.core.net.Protocol

/** What the player has chosen for this phone. Nobody else at the table can tell. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The game may be heard: the die, the pieces, somebody talking. */
    var sounds by mutableStateOf(prefs.getBoolean(SOUNDS, true))
        private set

    /** Voice notes play as they come. Otherwise they wait to be tapped. */
    var aloud by mutableStateOf(prefs.getBoolean(ALOUD, true))
        private set

    /** The lines that open when the chat is held, the one nearest the thumb first. */
    var lines by mutableStateOf(prefs.getString(LINES, null)?.let(Lines::read) ?: Lines.FIRST)
        private set

    fun chooseSounds(on: Boolean) {
        sounds = on
        prefs.edit { putBoolean(SOUNDS, on) }
    }

    fun chooseAloud(on: Boolean) {
        aloud = on
        prefs.edit { putBoolean(ALOUD, on) }
    }

    /** Line [n] says [text] from now on, or is gone if that is nothing. One past the last adds a line. */
    fun changeLine(n: Int, text: String) {
        lines = Lines.changed(lines, n, text)
        prefs.edit { putString(LINES, Lines.write(lines)) }
    }

    fun firstLines() {
        lines = Lines.FIRST
        prefs.edit { remove(LINES) }
    }

    private companion object {
        const val SOUNDS = "sounds"
        const val ALOUD = "aloud"
        const val LINES = "lines"
    }
}

/**
 * The ready-made lines of the chat. They go out as ordinary words, so any
 * version of the app shows them and they can change freely.
 */
object Lines {
    /** As many as there is room for over the thumb. */
    const val MOST = 8

    /** Longer ones would not fit across the screen. */
    const val LONGEST = 40

    val FIRST = listOf(
        "Jaldi karo yaar!",
        "Shabash!",
        "Arre yaar!",
        "Bach gaye!",
        "Ab dekho mera kamaal",
        "Chhakka chahiye!",
        "Sorry, kaatna pada",
        "Ek aur game?",
    )

    private val list = ListSerializer(String.serializer())

    /** Fit to be sent as it stands, or null if nothing is left. */
    fun clean(text: String): String? = Chat.clean(text.take(LONGEST))

    fun changed(lines: List<String>, n: Int, text: String): List<String> {
        val line = clean(text)
        return when {
            n in lines.indices -> if (line == null) lines.filterIndexed { i, _ -> i != n } else lines.mapIndexed { i, old -> if (i == n) line else old }
            line != null && lines.size < MOST -> lines + line
            else -> lines
        }
    }

    fun write(lines: List<String>): String = Protocol.json.encodeToString(list, lines)

    /** Null if it cannot be read. An empty list is a choice like any other. */
    fun read(text: String): List<String>? = try {
        Protocol.json.decodeFromString(list, text).mapNotNull(::clean).take(MOST)
    } catch (_: IllegalArgumentException) {
        null
    }
}

package app.ludo.p2p

import android.content.Context
import ludo.core.match.TableSession

/**
 * Whether the app listens to the test scripts. It is a constant so that a
 * release does not only ignore them: the code that would answer is left out.
 */
const val TESTING = false

/** Fixed states for photographing the app live in debug builds only. Here there are none. */
object Showcase {
    @Suppress("UNUSED_PARAMETER")
    fun session(context: Context, name: String): TableSession? = null
}

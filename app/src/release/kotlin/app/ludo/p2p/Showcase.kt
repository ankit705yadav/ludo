package app.ludo.p2p

import android.content.Context
import ludo.core.match.TableSession

/** Fixed states for photographing the app live in debug builds only. Here there are none. */
object Showcase {
    @Suppress("UNUSED_PARAMETER")
    fun session(context: Context, name: String): TableSession? = null
}

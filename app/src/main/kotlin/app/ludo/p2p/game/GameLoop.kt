package app.ludo.p2p.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos

/**
 * Drives a match from the display's frame clock while its screen is showing.
 * The rules never see the frame rate; only the stage does.
 */
@Composable
fun GameLoop(controller: GameController) {
    LaunchedEffect(controller) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val elapsed = if (last == 0L) 0L else now - last
                last = now
                controller.onFrame(elapsed)
            }
        }
    }
}

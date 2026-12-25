package app.ludo.p2p.ui

import android.content.Intent
import android.graphics.Typeface
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.content.res.ResourcesCompat
import androidx.core.net.toUri
import app.ludo.p2p.R
import app.ludo.p2p.data.Releases
import app.ludo.p2p.data.Update
import app.ludo.p2p.data.Updater
import app.ludo.p2p.game.StillCloth
import app.ludo.p2p.game.drawLoose
import app.ludo.p2p.look.ClothPlan
import app.ludo.p2p.look.Studio
import app.ludo.p2p.look.rememberKit
import ludo.core.rules.Board
import ludo.core.rules.Rules

@Composable
fun HomeScreen(
    name: String?,
    updater: Updater,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onLocal: (Int) -> Unit,
    onHowTo: () -> Unit,
    onName: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    var counting by rememberSaveable { mutableStateOf(false) }
    var players by rememberSaveable { mutableIntStateOf(2) }
    BackHandler(counting) { counting = false }

    Halves(
        picture = { w, h -> if (counting) Dyed(players, w, h) else PutAway(w, h) },
        corner = if (counting) null else { ->
            IconButton("Settings", onSettings) { gear(it) }
            IconButton("Ludo on GitHub", onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Releases.REPO.toUri())) }) { github(it) }
        },
    ) {
        if (counting) {
            Text("How many players?", style = Type.Heading, color = Ink.Ivory, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            Text("Lay the phone between you. Everyone has a die by their own corner.", style = Type.Body, color = Ink.Quiet)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (n in 2..4) {
                    val chosen = Modifier.weight(1f).semantics { stateDescription = if (n == players) "Chosen" else "" }
                    if (n == players) MainButton("$n players", onClick = {}, modifier = chosen) else OtherButton("$n players", onClick = { players = n }, modifier = chosen.heightIn(min = 60.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            MainButton("Start game", onClick = {
                counting = false
                onLocal(players)
            })
            LinkButton("Back", onClick = { counting = false })
        } else {
            // News takes the place of the welcome, so that nothing else has to move.
            val update = updater.update
            if (update != null) UpdateLine(updater, update)
            else Text("Two to four friends, phone to phone, wherever you are. No account to make.", style = Type.Body, color = Ink.Quiet)
            Spacer(Modifier.height(if (update != null) 10.dp else 18.dp))
            MainButton("Create game", onCreate)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OtherButton("Join game", onJoin, Modifier.weight(1f))
                OtherButton("Pass and play", onClick = { counting = true }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkButton("How to play", onHowTo)
                LinkButton(if (name == null) "Set your name" else "Playing as $name", onName)
            }
        }
    }
}

/** That there is a new version, and what has become of it since. */
@Composable
private fun UpdateLine(updater: Updater, update: Update) {
    val context = LocalContext.current
    val begin = {
        if (!updater.start()) context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (update) {
                is Update.Offered -> "Ludo ${update.release.version} is out."
                is Update.Coming -> "Getting Ludo ${update.release.version}: ${update.done}%"
                is Update.Ready -> "Ludo ${update.release.version} is here. Say yes when your phone asks."
                is Update.Failed -> update.why
            },
            style = Type.Body,
            color = Ink.Ivory,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.width(14.dp))
        when (update) {
            is Update.Offered -> LinkButton("Update", begin)
            is Update.Coming -> LinkButton("Stop", updater::stop)
            is Update.Ready, is Update.Failed -> LinkButton("Try again", begin)
        }
        if (update !is Update.Coming) {
            Spacer(Modifier.width(14.dp))
            LinkButton("Later", updater::later)
        }
    }
}

/** A picture and what there is to do about it: one above the other on a phone, side by side when there is more width than height. */
@Composable
private fun Halves(picture: @Composable (Dp, Dp) -> Unit, corner: (@Composable () -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().table())
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val large = LocalDensity.current.fontScale > 1.5f
        val wide = maxWidth
        val high = maxHeight
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { picture(wide * 0.48f, high - 24.dp) }
                Column(Modifier.weight(1f).widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), content = content)
            }
            if (corner != null) Row(Modifier.align(Alignment.TopEnd).padding(horizontal = 8.dp)) { corner() }
        } else {
            // The words and buttons take what they need, and the cloth has the rest.
            val top = (maxHeight - if (large) 430.dp else 300.dp).coerceAtLeast(190.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                // A strip of the table above the cloth, so that nothing in the corner lies on it.
                val strip = if (corner != null) 48.dp else 0.dp
                if (corner != null) Row(Modifier.fillMaxWidth().height(strip).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) { corner() }
                Box(Modifier.fillMaxWidth().height(top - strip), contentAlignment = Alignment.Center) { picture(min(wide, 560.dp), top - strip) }
                Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 22.dp).padding(bottom = 8.dp), content = content)
            }
        }
    }
}

/** The cloth folded, with the pieces and the die put down on it after the last game. */
@Composable
private fun PutAway(w: Dp, h: Dp) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val wide = density.run { (w - 20.dp).roundToPx() }
    val high = density.run { min(h, w * 1.06f).roundToPx() }
    val cell = wide / 14.5f
    val image by produceState<ImageBitmap?>(null, wide, high) {
        value = Studio.folded("Ludo", ResourcesCompat.getFont(context, R.font.khand_bold) ?: Typeface.DEFAULT_BOLD, wide, high, cell)
    }
    val kit by rememberKit(cell)
    Box(Modifier.size(density.run { wide.toDp() }, density.run { high.toDp() }).semantics { contentDescription = "Ludo" }) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
        Canvas(Modifier.fillMaxSize()) { if (image != null) kit?.let { drawLoose(it, cell) } }
    }
}

/** The cloth laid flat, with as many corners dyed as there are players. */
@Composable
private fun Dyed(players: Int, w: Dp, h: Dp) {
    val density = LocalDensity.current
    val rest = Board.GRID + 2 * (ClothPlan.END + ClothPlan.FRINGE + 0.5f)
    val cell = density.run { minOf((w - 24.dp).toPx() / ClothPlan.ACROSS, (h - 12.dp).toPx() / rest) }.toInt().toFloat()
    StillCloth(ClothPlan(cell, 0.5f, 0), Rules.seatsFor(players).toSet())
}

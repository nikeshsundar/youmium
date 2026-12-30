package app.tubehaus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tubehaus.data.Settings
import app.tubehaus.engine.Net
import app.tubehaus.engine.Vtt
import app.tubehaus.engine.YouTube
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// ------------------------------------------------------------------ Auto speed

/** how many words [text] has; a sign such as [Music] is none, and Chinese, Japanese and Korean count by letters */
internal fun wordsIn(text: String): Float {
    val t = text.replace(Regex("""\[[^\]]*]|\([^)]*\)|♪"""), " ")
    val dense = t.count { it in '\u3040'..'\u30FF' || it in '\u3400'..'\u9FFF' || it in '\uAC00'..'\uD7A3' }
    if (dense > 0) return dense / 2f
    return t.split(' ', '\n').count { w -> w.any(Char::isLetterOrDigit) }.toFloat()
}

/** the speech rate Auto speed aims at, in words a second: brisk, still easy to follow */
private const val BRISK = 3.5f
/** never faster than this by itself */
internal const val AUTO_TOP = 1.75f
/** where nobody talks */
private const val AUTO_QUIET = 1.5f

/**
 * The speed for the place [posMs] from its captions: how fast people talk around it (a little before to
 * ten seconds after), brought up to a brisk pace. Fast talkers stay as they are, slow ones and silences
 * go quicker. Null when there is nothing to go by.
 */
internal fun autoSpeedAt(lines: List<Vtt.Line>, posMs: Long): Float? {
    if (lines.isEmpty()) return null
    val from = posMs - 2_000; val to = posMs + 10_000
    var words = 0f; var talk = 0f; var covered = from
    for (l in lines) {
        if (l.startMs >= to) break
        val len = (l.endMs - l.startMs).coerceAtLeast(1)
        val a = maxOf(l.startMs, from); val b = minOf(l.endMs, to)
        if (b <= a) continue
        val n = wordsIn(l.text)
        if (n == 0f) continue
        words += n * (b - a) / len
        // automatic captions overlap (two lines at once): the time is counted once
        val s = maxOf(a, covered)
        if (b > s) { talk += (b - s) / 1000f; covered = b }
    }
    if (words < 1f || talk < 1f) return AUTO_QUIET
    // the pauses between the words count half: they are what makes slow talk slow
    val time = talk + ((to - from) / 1000f - talk) * 0.5f
    val x = BRISK / (words / time)
    return ((x.coerceIn(1f, AUTO_TOP) * 20).roundToInt() / 20f)
}

/** one step from [now] toward [want]: never a jump that can be heard */
internal fun autoStep(now: Float, want: Float): Float =
    if (abs(want - now) <= 0.05f) want else now + if (want > now) 0.05f else -0.05f

/** what Auto speed is doing, for its button: the speed it set, 0 when it isn't running */
internal object AutoSpeed { var now by mutableStateOf(0f) }

/**
 * YouTube Premium's Auto speed: follows the video's captions and plays slow talk and silences faster.
 * A speed picked by hand (or held down) wins: it waits until the speed is back where it left it. Not
 * for live videos, and nothing for Shorts.
 */
@Composable
internal fun AutoSpeedRunner(app: AppState) {
    val on = app.store.settings.state.collectAsState().value.autoSpeed
    val pb = app.playback
    val v = pb.video
    val s = pb.stream?.takeIf { it.id == v?.id }
    if (!on || v == null || v.live || pb.music || app.current is Screen.Shorts || s == null) return
    LaunchedEffect(s.id) {
        val base = startSpeed(app.store.settings.value, v.channelId, v.id, null)
        val cap = pb.captionChoice(s)?.first
        if (cap == null) { app.toast(tr("Auto speed needs captions, and this video has none")); return@LaunchedEffect }
        val url = YouTube.captionUrl(cap)
        val lines = transcripts[url] ?: runCatching { Vtt.lines(Net.get(url)) }.getOrNull()?.also { transcripts[url] = it }
        if (lines.isNullOrEmpty()) return@LaunchedEffect
        // what it set last (none before this video plays: until then the player still has the last one's speed);
        // a player whose speed is another one was set by hand
        var mine = -1f
        try {
            while (true) {
                delay(500)
                val st = app.player.state.value
                if (st.videoId != s.id || !st.playing) continue
                if (mine < 0f) mine = st.speed
                if (abs(st.speed - mine) > 0.011f) { AutoSpeed.now = 0f; continue }
                val to = autoStep(mine, maxOf(base, autoSpeedAt(lines, st.positionMs) ?: base))
                if (to != mine) { app.player.setSpeed(to); mine = to }
                AutoSpeed.now = mine
            }
        } finally {
            AutoSpeed.now = 0f
            // switched off: back to the speed the video would have
            if (mine > 0f && app.player.state.value.let { it.videoId == s.id && abs(it.speed - mine) <= 0.011f }) app.player.setSpeed(base)
        }
    }
}

// ------------------------------------------------------------------ On the go

/** On-the-go mode: a screen of a few very large buttons for listening while walking; the video plays on behind it */
@Composable
internal fun OnTheGo(app: AppState) {
    val v = app.playback.video
    val open = app.onTheGo && v != null && app.current is Screen.Watch && !app.fullscreen
    if (app.onTheGo && v == null) LaunchedEffect(Unit) { app.onTheGo = false }
    BackHook(app, open) { app.onTheGo = false }
    AnimatedVisibility(open, enter = slideInVertically(spring(0.86f, 320f)) { it } + fadeIn(tween(120)),
        exit = slideOutVertically(tween(260, easing = Motion.emphasizedOut)) { it } + fadeOut(tween(260))) {
        if (v != null) Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }) {
            val tone = pictureTone(v.thumb, null) ?: Color(0xFF3A1016)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tone.copy(alpha = 0.85f), Color.Transparent))))
            val st by app.player.state.calmState()
            val saved = app.store.lib.state.collectAsState().value.wl.any { it.id == v.id }
            Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { app.onTheGo = false }) { Icon(Sym.KeyboardArrowDown.fill, tr("Close"), Modifier.size(30.dp), tint = Color.White) }
                    Text(tr("On the go"), color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Img(v.thumb, Modifier.width(112.dp).aspectRatio(16f / 9f).clip(Round(16.dp)))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(titleOf(v, app), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(v.author, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    }
                }
                TimeLtr {
                    PlayedLine(app, Modifier.fillMaxWidth().padding(top = 22.dp).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)), Red)
                    val sec by app.player.state.atPosition { it / 1000 }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(durationMs(sec * 1000), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        if (st.durationMs > 0) Text(durationMs(st.durationMs), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                    }
                }
                // play: most of the screen, so a thumb finds it without looking
                Row(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
                    GoButton(if (st.playing) Color.White else Red, 48.dp, tr(if (st.playing) "Pause" else "Play"), { if (st.playing) app.player.pause() else app.player.play() }) {
                        AnimatedContent(st.playing, transitionSpec = { (scaleIn(spring(0.45f, 420f), initialScale = 0.4f) + fadeIn(tween(80))).togetherWith(fadeOut(tween(60))) }, label = "play") { on ->
                            Icon(if (on) Sym.Pause.fill else Sym.PlayArrow.fill, null, Modifier.size(128.dp), tint = if (on) Color(0xFF0B0B0C) else Color.White)
                        }
                    }
                }
                val grey = Color.White.copy(alpha = 0.14f)
                fun seek(by: Long) { val x = app.player.state.value; app.player.seekTo((x.positionMs + by).coerceIn(0, maxOf(0L, x.durationMs - 500))) }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(104.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoButton(grey, 34.dp, tr("Back 10 seconds"), { seek(-10_000) }) { Icon(Sym.Replay10.outline, null, Modifier.size(48.dp), tint = Color.White) }
                    GoButton(grey, 34.dp, tr("Forward 10 seconds"), { seek(10_000) }) { Icon(Sym.Forward10.outline, null, Modifier.size(48.dp), tint = Color.White) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp).height(78.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoButton(grey, 28.dp, tr("Speed"), {
                        val steps = listOf(1f, 1.25f, 1.5f, 1.75f, 2f)
                        app.playback.setSpeed(steps.firstOrNull { it > st.speed + 0.01f } ?: 1f)
                    }) { Text(speedText(st.speed), color = Color.White, style = MaterialTheme.typography.titleLarge) }
                    GoButton(if (saved) Color.White else grey, 28.dp, tr("Watch later"), { app.store.setInList("wl", v, !saved) }) {
                        Icon(if (saved) Sym.WatchLater.fill else Sym.WatchLater.outline, null, Modifier.size(32.dp), tint = if (saved) Color(0xFF0B0B0C) else Color.White)
                    }
                    GoButton(grey, 28.dp, tr("Next"), { app.playback.nextVideo() }) { Icon(Sym.SkipNext.fill, null, Modifier.size(38.dp), tint = Color.White) }
                }
            }
        }
    }
}

/** one of its buttons: it gives under the thumb, its corners drawing in, and springs back */
@Composable
private fun RowScope.GoButton(color: Color, round: Dp, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val k by animateFloatAsState(if (down) 1f else 0f, spring(0.5f, 600f), label = "give")
    val bg by animateColorAsState(color, tween(180), label = "bg")
    Box(Modifier.weight(1f).fillMaxSize().graphicsLayer {
        val s = 1f - 0.05f * k; scaleX = s; scaleY = s
        shape = Round(round * (1f + 0.5f * k).coerceAtLeast(0.2f)); clip = true
    }.background(bg).clickable(touch, null, onClickLabel = label, role = Role.Button) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm); onClick()
    }, contentAlignment = Alignment.Center) { content() }
}

// ------------------------------------------------------------------ the page

/** one thing the page shows; [on] null: always there, or a page to open with [go] */
private class Extra(val icon: ImageVector, val title: String, val sub: String, val on: Boolean? = null, val go: (() -> Unit)? = null, val always: Boolean = false, val set: ((Boolean) -> Unit)? = null)

/** Premium on a phone: every benefit as a tile, red while it is on */
@Composable
internal fun PremiumPage(app: AppState) {
    val s by app.store.settings.state.collectAsState()
    fun set(f: (Settings) -> Settings) = app.store.settings.update(f)
    val c = MaterialTheme.colorScheme
    val android = app.platform.name == "android"
    val tiles = buildList {
        add(Extra(Sym.Check.outline, tr("No ads"), tr("Before, during or after a video"), always = true))
        if (android) add(Extra(Sym.PlayCircle.outline, tr("Background play"), tr("Screen off or in other apps"), s.backgroundPlay, set = { b -> set { it.copy(backgroundPlay = b) } }))
        if (android) add(Extra(Sym.Pip.outline, tr("Picture-in-picture"), tr("Videos and Shorts in a small window"), s.pipOnLeave, set = { b -> set { it.copy(pipOnLeave = b) } }))
        if (app.platform.canDownload) add(Extra(Sym.Download.outline, tr("Downloads"), tr("Watch without internet"), go = { app.go(Screen.Downloads) }))
        add(Extra(Sym.Speed.outline, tr("Auto speed"), tr("Slow talk and silences play faster"), s.autoSpeed, set = { b -> set { it.copy(autoSpeed = b) } }))
        add(Extra(Sym.SkipNext.outline, tr("Jump ahead"), tr("Double tap, then skip to the best part"), s.jumpAhead, set = { b -> set { it.copy(jumpAhead = b) } }))
        add(Extra(Sym.VolumeUp.outline, tr("On the go"), tr("Big buttons, under any video")))
        add(Extra(Sym.HighQuality.outline, tr("Best picture"), tr("Up to 4K"), go = { app.go(Screen.SettingsPage("quality")) }))
        add(Extra(Sym.Bolt.outline, tr("Skip sponsors"), tr("Not even in Premium"), s.sponsor, set = { b -> set { it.copy(sponsor = b) } }))
        add(Extra(Sym.BarChart.outline, tr("Most replayed"), tr("The graph over the seek bar"), s.heatmap, set = { b -> set { it.copy(heatmap = b) } }))
        add(Extra(Sym.Tune.outline, tr("Even loudness"), tr("No sudden loud videos"), s.soundNorm, set = { b -> set { it.copy(soundNorm = b) } }))
        add(Extra(Sym.PlaylistPlay.outline, tr("Queue"), tr("Play next, from any video's menu")))
        add(Extra(Sym.Timer.outline, tr("Sleep timer"), tr("In the player's settings")))
        add(Extra(Sym.Lock.outline, tr("Lock screen"), tr("In full screen, player settings")))
        if (app.near.available) add(Extra(Sym.Cast.outline, tr("Other devices"), tr("Go on watching on another one"), s.nearby, set = { b -> set { it.copy(nearby = b) } }))
        add(Extra(Sym.Wellbeing.outline, tr("Bedtime"), if (s.bedStart < 0) tr("Off") else bedText(s.bedStart, s.bedEnd), go = { app.go(Screen.SettingsPage("wellbeing")) }))
    }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp + LocalUnderBar.current),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 12.dp)) {
                Text(tr("Premium,"), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, modifier = Modifier.inTurn("premium", 0))
                Text(tr("built in."), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, color = Red, modifier = Modifier.inTurn("premium", 1))
                Text(tr("Free, with no account. Red tiles are on."), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).inTurn("premium", 2))
            }
        }
        items(tiles.size, key = { tiles[it].title }) { i -> PremiumTile(tiles[i], Modifier.inTurn("premium", 2 + minOf(i / 2, 5))) }
        if (app.platform.canDownload) item(span = { GridItemSpan(maxLineSpan) }) { SmartDownloadsCard(app) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(tr("Not possible here: YouTube sends its \"1080p Premium\" picture and its higher sound quality only to paying accounts."),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun PremiumTile(x: Extra, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val on = x.on == true || x.always
    val bg by animateColorAsState(if (on) Red else c.onSurface.copy(alpha = 0.08f), spring(1f, 300f), label = "tile")
    val ink by animateColorAsState(if (on) Color.White else c.onSurface, tween(180), label = "ink")
    // switched: the icon turns over once
    val turn = remember { Animatable(0f) }
    var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on != was && Moving.extras) { turn.snapTo(if (on) -180f else 180f); turn.animateTo(0f, spring(0.55f, 220f)) }
        was = on
    }
    val act: (() -> Unit)? = x.go ?: x.set?.let { f -> { haptic.performHapticFeedback(if (on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn); f(!on) } }
    Column(modifier.fillMaxWidth().burst(on, Red, count = 10, reach = 0.9f)
        .let { if (act != null) it.tvClickable(Round(26.dp), sink = 0.95f, onClick = act) else it }
        .clip(Round(26.dp)).background(bg).heightIn(min = 138.dp).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(x.icon, null, Modifier.size(28.dp).graphicsLayer { rotationY = turn.value; cameraDistance = 10f * density }, tint = ink)
            Spacer(Modifier.weight(1f))
            when {
                x.always -> Text(tr("Always"), color = ink.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
                x.on != null -> Text(tr(if (on) "On" else "Off"), color = ink.copy(alpha = if (on) 0.9f else 0.6f), style = MaterialTheme.typography.labelLarge)
                x.go != null -> Icon(Sym.ChevronRight.outline, null, Modifier.size(22.dp), tint = ink.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.height(22.dp).weight(1f, fill = false))
        Text(x.title, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(x.sub, color = ink.copy(alpha = if (on) 0.88f else 0.65f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
    }
}

/** the way to it from the You page */
@Composable
internal fun PremiumBanner(app: AppState) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (Moving.extras) { delay(500); sweep.animateTo(1f, tween(1100, easing = Motion.standard)) } }
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().tvClickable(Round(26.dp)) { app.go(Screen.Perks) }.clip(Round(26.dp)).background(Red)
        // a light runs over it once as the page opens
        .drawSweep { sweep.value }.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Premium, built in"), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(tr("Background play, downloads, Auto speed and more"), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
        }
        Icon(Sym.ChevronRight.outline, null, tint = Color.White)
    }
}

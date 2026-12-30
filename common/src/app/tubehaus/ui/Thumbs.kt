package app.tubehaus.ui

import androidx.compose.animation.core.spring
import kotlinx.coroutines.launch
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.blur
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import app.tubehaus.data.Watched
import app.tubehaus.engine.YouTube
import app.tubehaus.engine.Sys
import app.tubehaus.engine.DeArrow
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tubehaus.engine.Video
import coil3.compose.AsyncImage

/** which of a video's pictures ([Video.pictures]) it turned out to have: one YouTube doesn't have isn't asked for again */
internal object Pics {
    private val at = Sys.concurrentMap<String, Int>()
    fun step(v: Video): Int = (at[v.id] ?: 0).coerceAtMost(v.pictures.size - 1)
    fun missing(v: Video, step: Int) { at[v.id] = maxOf(at[v.id] ?: 0, step + 1) }
    fun url(v: Video): String = v.pictures[step(v)]
}

/** a video's picture, sharp; where YouTube has no sharp one the next best takes its place */
@Composable
internal fun Pic(v: Video, modifier: Modifier = Modifier, plain: String = v.thumb) {
    if (!Stages.polish || LocalPlatform.current.weak || v.id.isEmpty()) { Img(plain, modifier); return }
    val all = v.pictures
    var i by remember(v.id) { mutableStateOf(Pics.step(v)) }
    Img(all[i.coerceAtMost(all.size - 1)], modifier) { e ->
        if (i < all.size - 1) {
            // no connection is no answer: only YouTube's own "there is none" is remembered
            if (e is coil3.network.HttpException) Pics.missing(v, i)
            i++
        }
    }
}

@Composable
fun Img(url: String, modifier: Modifier = Modifier, crop: Boolean = true, onFail: (Throwable) -> Unit = {}) {
    // a new address starts afresh: Coil otherwise keeps showing the last picture until the new one arrives,
    // and the next video's page showed the previous video's picture for a second or two
    androidx.compose.runtime.key(url) {
        // a picture that had to be fetched fades in (and settles from a touch larger) over the grey; one already
        // in memory is simply there, so scrolling back up never flickers
        val shown = remember { androidx.compose.animation.core.Animatable(1f) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val still = LocalPlatform.current.tv || !Moving.extras
        AsyncImage(
            model = app.tubehaus.engine.imageUrl(url).ifEmpty { null },
            contentDescription = null,
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                .graphicsLayer { alpha = shown.value; val k = 1f + (1f - shown.value) * 0.04f; scaleX = k; scaleY = k },
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            onLoading = { if (!still) scope.launch { shown.snapTo(0f) } },
            onSuccess = { st ->
                if (st.result.dataSource == coil3.decode.DataSource.MEMORY_CACHE || still) scope.launch { shown.snapTo(1f) }
                else scope.launch { shown.animateTo(1f, androidx.compose.animation.core.tween(380, easing = Motion.out)) }
            },
            onError = { scope.launch { shown.snapTo(1f) }; onFail(it.result.throwable) },
        )
    }
}

@Composable
fun Avatar(url: String, size: Int = 36, modifier: Modifier = Modifier) {
    Img(url, modifier.size(size.dp).clip(CircleShape))
}

/** LIVE, SHORTS or the length: on the thumbnail, or before the details when thumbnails are off */
@Composable
fun Video.badge(): String {
    // a subscription feed video comes without its length: its channel is asked for it (#131)
    if (lengthSec <= 0 && !live && !short) LaunchedEffect(id, app.tubehaus.rec.Lengths.round) { app.tubehaus.rec.Lengths.want(this@badge) }
    return when {
        live -> tr("LIVE")
        short -> tr("SHORTS")
        else -> duration(app.tubehaus.rec.Lengths.of(this))
    }
}

/** The line under a title; with thumbnails switched off it starts with the length they would show. */
@Composable
fun Video.details(app: AppState, calm: Boolean, withAuthor: Boolean = true): String =
    listOf(if (aiMarked(app, channelId)) tr("AI-made") else "", badge().takeIf { app.store.settings.value.hideThumbs } ?: "", subline(calm, withAuthor)).filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * A channel's picture for a card whose list came without one (YouTube leaves it out of many lists):
 * a subscription's, else the one its channel page shows, asked once and kept on the device.
 */
@Composable
fun channelAvatar(app: AppState, channelId: String, given: String): String {
    if (given.isNotEmpty() || channelId.isEmpty()) return given
    app.store.lib.value.subs[channelId]?.thumb?.takeIf { it.isNotEmpty() }?.let { return it }
    val known = app.store.avatars.state.collectAsState().value[channelId]
    if (known != null) return known
    LaunchedEffect(channelId) { ChannelAvatars.fetch(app, channelId) }
    return ""
}

private object ChannelAvatars {
    private val asking = Sys.concurrentMap<String, Boolean>()
    /** a home page of 40 cards asks a few channels at a time */
    private val gate = Semaphore(3)

    suspend fun fetch(app: AppState, id: String) {
        if (asking.containsKey(id)) return
        asking[id] = true
        try {
            val url = gate.withPermit { YouTube.channel(id).avatar }
            if (url.isNotEmpty()) app.store.avatars.update { m -> (if (m.size > 3000) m.entries.drop(500).associate { it.key to it.value } else m) + (id to url) }
        } catch (e: CancellationException) {
            asking.remove(id)      // the card went away: the next one showing this channel asks again
            throw e
        } catch (_: Exception) {
            // offline or YouTube said no: leave the circle empty until the app opens again
        }
    }
}

/** DeArrow's title and thumbnail for [v] while switched on: asked once per video, then kept */
@Composable
fun branded(v: Video, app: AppState): DeArrow.Brand? {
    if (!app.store.settings.value.dearrow || v.short || v.id.isEmpty()) return null
    var b by remember(v.id) { mutableStateOf(DeArrow.cached(v.id)) }
    LaunchedEffect(v.id) { if (b == null) b = DeArrow.brand(v.id) }
    return b
}

/** the title to show: DeArrow's when it has one */
@Composable
fun titleOf(v: Video, app: AppState): String = branded(v, app)?.title?.ifEmpty { null } ?: v.title

internal fun watchedMenuLabel(watched: Boolean): String = tr(if (watched) "Mark as not watched" else "Mark as watched")

@Composable
internal fun rememberWatchUi(app: AppState, videoId: String): Pair<Float?, Boolean> =
    remember(videoId, app.store) {
        app.store.lib.state.map { lib ->
            Watched.progressFraction(lib.pos[videoId]) to Watched.isWatched(lib, videoId)
        }.distinctUntilChanged()
    }.collectAsState(
        initial = app.store.lib.value.let { lib ->
            Watched.progressFraction(lib.pos[videoId]) to Watched.isWatched(lib, videoId)
        },
    ).value

@Composable
internal fun BoxScope.WatchedBadge(tv: Boolean, compact: Boolean = false) {
    Row(
        Modifier.align(Alignment.TopStart)
            .padding(if (tv) 8.dp else if (compact) 4.dp else 8.dp)
            .background(Color(0xC7000000), Round(if (tv) 8.dp else 6.dp))
            .padding(horizontal = if (tv) 7.dp else 6.dp, vertical = if (tv) 3.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Sym.Check.fill, null, tint = Color.White, modifier = Modifier.size(if (tv) 15.dp else 13.dp))
        Spacer(Modifier.width(3.dp))
        Text(tr("Watched"), color = Color.White, fontSize = if (tv) 13.sp else 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** laid out [k] times its room and centred over it: a picture is then loaded at that size, where scaling it up would blur it */
private fun Modifier.larger(k: Float) = layout { m, c ->
    val w = c.maxWidth; val h = c.maxHeight
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed((w * k).toInt(), (h * k).toInt()))
    layout(w, h) { p.place((w - p.width) / 2, (h - p.height) / 2) }
}

/** Thumbnail with the length badge and a red bar for how much you've watched. */
@Composable
fun Thumb(v: Video, app: AppState, modifier: Modifier = Modifier, rounded: Int = 16, shape: androidx.compose.ui.graphics.Shape = Round(rounded.dp), bar: Boolean = true) {
    val (progress, watched) = rememberWatchUi(app, v.id)
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(modifier.aspectRatio(16f / 9f).clip(shape).hoverable(hover)) {
        if (v.author.endsWith("- Topic") || v.author.endsWith("- 주제")) {
            // a song's picture is its square cover in grey bars: the cover sharp in the middle, a blur of it behind
            // (YouTube's 16:9 picture of it: the cover is its middle square; the 4:3 one has bars all round)
            val art = "https://i.ytimg.com/vi/" + v.id + "/mqdefault.jpg"
            // the blur is a layer of its own each frame: a small TV's GPU draws the cover on plain grey instead (#142)
            if (!app.platform.weak) Img(art, Modifier.fillMaxSize().graphicsLayer { scaleX = 2.2f; scaleY = 2.2f }.blur(28.dp))
            Box(Modifier.fillMaxSize().background(Color(0x33000000)))
            Img(art, Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.Center))
        } else {
            // in Youmium's list the picture lags a little behind its frame, as something further away
            val drift = LocalDrift.current?.takeIf { Moving.extras }
            Pic(v, if (drift == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().then(if (Stages.polish) Modifier.larger(1.12f) else Modifier).graphicsLayer {
                if (!Stages.polish) { scaleX = 1.12f; scaleY = 1.12f }
                translationY = -drift().coerceIn(-0.6f, 0.6f) * size.height * 0.1f
            })
        }
        // DeArrow's frame laid over YouTube's picture: it shows once it has loaded, and not at all if it can't
        val sec = branded(v, app)?.timeSec?.takeIf { app.store.settings.value.dearrowThumbs && !v.live }
        if (sec != null) AsyncImage(DeArrow.thumbUrl(v.id, sec), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        HoverPreview(v, app, hovered)
        if (watched) WatchedBadge(tv = LocalPlatform.current.tv, compact = rounded < 12)
        val label = v.badge()
        if (label.isNotEmpty()) {
            // a live video: a pulsing white dot before the word, as YouTube's
            Row(
                Modifier.align(Alignment.BottomEnd).padding(if (!bar) 11.dp else if (rounded >= 12) 8.dp else 4.dp)
                    .background(if (v.live) Red else Color(0xCC000000), Round(if (ytPhone) 50.dp else 8.dp))
                    .padding(horizontal = if (!bar) 9.dp else if (ytPhone) 6.dp else 7.dp, vertical = if (!bar) 4.dp else if (ytPhone) 2.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (v.live) LiveDot()
                Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
            }
        }
        // how much was watched fills from the left in every language, as the player's bar and the time beside it (#390)
        if (progress != null && bar) TimeLtr {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x59FFFFFF))) {
                // it fills to where you stopped as the card comes in, rather than being drawn there
                val grow = remember { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(progress) { grow.animateTo(progress, spring(0.9f, 120f)) }
                Box(Modifier.fillMaxWidth(grow.value.coerceIn(0f, 1f)).height(4.dp).clip(Round(topEnd = 2.dp, bottomEnd = 2.dp)).background(Red))
            }
        }
    }
}

/** the small white dot before LIVE, breathing slowly */
@Composable
internal fun LiveDot() {
    val a by androidx.compose.animation.core.rememberInfiniteTransition().animateFloat(
        1f, 0.35f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
    )
    Box(Modifier.padding(end = 5.dp).size(6.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(Color.White))
}

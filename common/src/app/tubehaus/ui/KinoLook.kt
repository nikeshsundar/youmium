package app.tubehaus.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tubehaus.engine.Video
import androidx.compose.ui.text.drawText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

// Youmium's own look on a phone. The page is lit by the video in the middle of the screen, the list turns
// like a wheel past it, and what you touch moves to where it is going. Everything here moves only when
// something happens (a scroll, a tap): nothing keeps drawing while the phone lies still.

/** what the page is lit by, and the picture on its way from a card to the player */
internal object Stage {
    /** the picture of the video in the middle of the list */
    var url by mutableStateOf("")
    var flight by mutableStateOf<Flight?>(null)
    /** its colour, kept from page to page */
    var tone by mutableStateOf(Red)
    /** the opening is on its way to the logo: the bar's own waits for it */
    var opening by mutableStateOf(false)
    /** where the app's own area starts in the window (under the status bar) */
    var origin = Offset.Zero
}

/** a card's picture, [from] its place in the window when it was tapped */
internal class Flight(val url: String, val from: Rect)

/** the room the floating bar takes over the end of a list that runs on under it */
internal val LocalUnderBar = compositionLocalOf { 0.dp }

/** how far a card is from the middle of the screen (-1..1), for the picture inside it to drift by */
internal val LocalDrift = compositionLocalOf<(() -> Float)?> { null }

/** the page's background: lit softly from above by the colour of the picture in the middle of the list */
@Composable
internal fun Modifier.stageLight(on: Boolean, overTop: Boolean, url: String = Stage.url): Modifier {
    val c = MaterialTheme.colorScheme
    if (!on) return background(c.background)
    val night = c.background.luminance() < 0.5f
    val now = pictureTone(url, null)
    LaunchedEffect(now) { if (now != null) Stage.tone = now }
    val t by animateColorAsState(Stage.tone, if (Moving.any) tween(900, easing = Motion.out) else snap(), label = "light")
    return background(c.background).drawBehind {
        val up = if (overTop) 120.dp.toPx() else 0f
        val a = if (night) 0.9f else 0.42f
        val whole = Size(size.width, size.height + up)
        drawRect(Brush.radialGradient(listOf(t.copy(alpha = a), t.copy(alpha = a * 0.5f), t.copy(alpha = 0f)),
            center = Offset(size.width * 0.2f, -up * 0.3f), radius = size.height * 0.66f), Offset(0f, -up), whole)
        drawRect(Brush.radialGradient(listOf(t.copy(alpha = a * 0.45f), t.copy(alpha = 0f)),
            center = Offset(size.width * 1.1f, size.height * 0.62f), radius = size.width * 0.95f), Offset(0f, -up), whole)
    }
}

/** how far the item [key] of the list is from the middle of what can be seen, in screens (0 in the middle) */
internal fun LazyGridState.offCentre(key: Any): Float {
    val info = layoutInfo
    val it = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return 0f
    val end = info.viewportEndOffset - info.afterContentPadding
    val h = (end - info.viewportStartOffset).coerceAtLeast(1)
    return (it.offset.y + it.size.height / 2f - (info.viewportStartOffset + end) / 2f) / h
}

/** 0 for a card in the middle or near it, up to 1 for one leaving the screen */
internal fun leaving(d: Float): Float = ((abs(d) - 0.3f) / 0.45f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** the list as a wheel: the cards in the middle flat and bright, those going out over the edge tilt back and dim */
internal fun Modifier.wheel(state: LazyGridState, key: Any): Modifier = if (!Moving.extras) this else graphicsLayer {
    val d = state.offCentre(key)
    val k = leaving(d)
    if (k > 0f) {
        val s = 1f - 0.1f * k
        scaleX = s; scaleY = s
        alpha = 1f - 0.5f * k
        rotationX = (if (d < 0f) 22f else -22f) * k
        cameraDistance = 9f * density
        transformOrigin = TransformOrigin(0.5f, if (d < 0f) 1f else 0f)
    }
}

/** the same for a row that goes sideways (Shorts): the cards turn like the pages of a fan */
internal fun Modifier.fan(state: LazyListState, key: Any): Modifier = if (!Moving.extras) this else graphicsLayer {
    val info = state.layoutInfo
    val it = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
    val w = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val d = ((it.offset + it.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f) / w).coerceIn(-0.8f, 0.8f)
    rotationY = -34f * d
    val s = 1f - 0.16f * abs(d)
    scaleX = s; scaleY = s
    cameraDistance = 11f * density
}

/** the size of the corner cut out of a card's picture: the channel's name sits in it */
internal class Cut { var w = 0f; var h = 0f }

/** a rounded picture with its bottom left corner stepped in for [cut], every edge of the step rounded */
internal class NotchShape(private val cut: Cut) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val k = Corners.k.coerceIn(0f, 1.3f)
        val R = with(density) { 26.dp.toPx() } * k
        val w = cut.w.coerceAtMost(size.width - 2 * R - 1f)
        val h = cut.h
        if (w <= 0f || h <= 0f) return Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(R)))
        val rtl = layoutDirection == LayoutDirection.Rtl
        val f = minOf(with(density) { 18.dp.toPx() } * k, h / 2f, w / 2f)
        val W = size.width; val H = size.height
        val p = Path().apply {
            moveTo(R, 0f)
            lineTo(W - R, 0f); arcTo(Rect(W - 2 * R, 0f, W, 2 * R), -90f, 90f, false)
            lineTo(W, H - R); arcTo(Rect(W - 2 * R, H - 2 * R, W, H), 0f, 90f, false)
            // the bottom edge, up into the step, along it and out to the left edge
            lineTo(w + f, H); arcTo(Rect(w, H - 2 * f, w + 2 * f, H), 90f, 90f, false)
            lineTo(w, H - h + f); arcTo(Rect(w - 2 * f, H - h, w, H - h + 2 * f), 0f, -90f, false)
            lineTo(f, H - h); arcTo(Rect(0f, H - h - 2 * f, 2 * f, H - h), 90f, 90f, false)
            lineTo(0f, R); arcTo(Rect(0f, 0f, 2 * R, 2 * R), 180f, 90f, false)
            close()
        }
        if (rtl) p.transform(androidx.compose.ui.graphics.Matrix().apply { translate(W, 0f); scale(-1f, 1f) })
        return Outline.Generic(p)
    }
}

/** a video in the list: its picture with the channel set into the corner, and a large title under it */
@Composable
internal fun KinoCard(v: Video, app: AppState, queue: List<Video>, earlier: List<Video>) {
    val calm = app.store.settings.value.calm
    val hide = app.store.settings.value.hideThumbs
    val menu = remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val wide = MaterialTheme.typography.headlineSmall.fontFamily
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val progress = rememberWatchUi(app, v.id).first
    fun open() {
        // where the picture is now, tilt and all: it flies from there into the player
        spot[0]?.takeIf { it.isAttached && !hide && Moving.any }?.let {
            Stage.flight = Flight(if (Stages.polish) Pics.url(v) else v.thumb, Rect(it.localToWindow(Offset.Zero), it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat()))))
        }
        app.watch(v, queue, before = earlier)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).warmOnPress(app, v)
        .tvClickable(Round(26.dp), onLongClick = { menu.value = true }) { open() }.padding(bottom = 28.dp)) {
        val channel: @Composable () -> Unit = {
            Row(Modifier.let { if (v.channelId.isNotEmpty()) it.clip(Round(16.dp)).clickable { app.go(Screen.Channel(v.channelId, v.author)) } else it }
                .padding(start = 2.dp, top = 8.dp, end = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (v.channelId.isNotEmpty()) Avatar(channelAvatar(app, v.channelId, v.avatar), 28)
                Text(v.author, fontFamily = wide, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (hide) { if (v.author.isNotEmpty()) channel() }
        else {
            val d = LocalDensity.current
            val cut = remember(v.id, v.author, d.density, d.fontScale) { Cut() }
            val shape = remember(cut, Corners.k) { NotchShape(cut) }
            Layout({
                Thumb(v, app, Modifier.onGloballyPositioned { spot[0] = it }.graphicsLayer { this.shape = shape; clip = true }, shape = RectangleShape, bar = false)
                if (v.author.isNotEmpty()) channel()
            }) { ms, cons ->
                val tag = ms.getOrNull(1)?.measure(Constraints(maxWidth = (cons.maxWidth * 0.68f).toInt()))
                cut.w = tag?.width?.toFloat() ?: 0f; cut.h = tag?.height?.toFloat() ?: 0f
                val pic = ms[0].measure(Constraints.fixedWidth(cons.maxWidth))
                layout(pic.width, pic.height) { pic.placeRelative(0, 0); tag?.placeRelative(0, pic.height - tag.height) }
            }
        }
        // how much was watched, under the picture: its corner is taken
        if (progress != null && !hide) TimeLtr {
            val grow = remember { Animatable(0f) }
            LaunchedEffect(progress) { grow.animateTo(progress, spring(0.9f, 120f)) }
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(c.onSurface.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(grow.value.coerceIn(0f, 1f)).height(3.dp).clip(CircleShape).background(Red))
            }
        }
        Row(Modifier.padding(top = 10.dp, start = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(titleOf(v, app), fontFamily = wide, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = v.details(app, calm, withAuthor = false)
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            }
            VideoMenu(v, app, openState = menu)
        }
    }
}

/** the tapped card's picture on its way into the player's place; it goes once the video itself is there */
@Composable
internal fun FlyingPicture(app: AppState) {
    val f = Stage.flight ?: return
    if (app.current !is Screen.Watch || app.fullscreen) { LaunchedEffect(f) { Stage.flight = null }; return }
    val go = remember(f) { Animatable(0f) }
    val fade = remember(f) { Animatable(1f) }
    LaunchedEffect(f) {
        go.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 300f))
        val id = app.playback.video?.id
        withTimeoutOrNull(600) { app.player.state.first { it.videoId == id && it.playing && it.positionMs > 0 } }
        fade.animateTo(0f, tween(220))
        if (Stage.flight === f) Stage.flight = null
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // a phone on its side opens the video full screen: nothing to fly to
        if (maxWidth > maxHeight) return@BoxWithConstraints
        val w = constraints.maxWidth.toFloat()
        Img(f.url, Modifier.fillMaxWidth().height(maxWidth * 9f / 16f).graphicsLayer {
            val k = go.value
            val s = (f.from.width / w).let { it + (1f - it) * k }
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = s; scaleY = s
            translationX = (f.from.left - Stage.origin.x) * (1f - k)
            // up in a slight arc rather than a straight line
            translationY = (f.from.top - Stage.origin.y) * (1f - k)
            rotationZ = -5f * k * (1f - k) * 4f * 0.5f
            alpha = fade.value
            shadowElevation = 18.dp.toPx() * (1f - k).coerceIn(0f, 1f)
            shape = Round(26.dp * (1f - k).coerceIn(0f, 1f)); clip = true
        })
    }
}

/** parts of a page that come up one after another: [n] is the place in the line */
@Composable
internal fun Modifier.inTurn(key: Any, n: Int): Modifier {
    if (!Moving.extras) return this
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { delay(90L + n * 65L); p.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 260f)) }
    return graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * 30.dp.toPx() }
}

/** the open tab's share of the bar; the others have 1 each */
private const val OPEN_TAB = 2.15f

/** where the red drop starts and ends for the tab [i] of [n], as parts of the bar's width */
internal fun dropEnds(i: Int, n: Int): Pair<Float, Float> { val all = n - 1 + OPEN_TAB; return i / all to (i + OPEN_TAB) / all }

/**
 * The phone's bar: a capsule floating over the page with one red drop in it. Going to another tab the
 * drop's front runs ahead and its tail catches up, so it stretches thin and pulls itself together again.
 */
@Composable
internal fun KinoBar(app: AppState, page: Screen?, shorts: Boolean = false) {
    // a Short opened from another page: its own tab is the lit one
    val root = if (shorts) Screen.Shorts else page
    val c = MaterialTheme.colorScheme
    val night = c.background.luminance() < 0.5f
    val list = tabs(app, phone = true)
    val at = list.indexOfFirst { it.screen.lit(root) }
    val start = remember { Animatable(dropEnds(at.coerceAtLeast(0), list.size).first) }
    val end = remember { Animatable(dropEnds(at.coerceAtLeast(0), list.size).second) }
    val there by animateFloatAsState(if (at >= 0) 1f else 0f, tween(Motion.MEDIUM), label = "drop")
    LaunchedEffect(at, list.size) {
        if (at < 0) return@LaunchedEffect
        val (l, r) = dropEnds(at, list.size)
        if (!Moving.any) { start.snapTo(l); end.snapTo(r); return@LaunchedEffect }
        val front = spring<Float>(dampingRatio = 0.72f, stiffness = 620f)
        val tail = spring<Float>(dampingRatio = 0.68f, stiffness = 190f)
        val onward = l > start.value
        launch { start.animateTo(l, if (onward) tail else front) }
        launch { end.animateTo(r, if (onward) front else tail) }
    }
    val shape = Round(31.dp)
    val under = if (root == Screen.Shorts) Color.Black else c.background
    // Shorts: nothing floats over the video. The bar is a plain black strip under it, slimmer, and hides the page below
    Column((if (shorts) Modifier.fillMaxWidth().background(Color.Black) else Modifier.fillMaxWidth().drawBehind {
        // the list fades out under the bar
        drawRect(Brush.verticalGradient(listOf(under.copy(alpha = 0f), under.copy(alpha = 0.85f))))
    }).windowInsetsPadding(NavigationBarDefaults.windowInsets).padding(start = 16.dp, end = 16.dp, top = if (shorts) 6.dp else 10.dp, bottom = if (shorts) 4.dp else 10.dp)) {
        Row((if (shorts) Modifier.fillMaxWidth().height(44.dp) else Modifier.fillMaxWidth().height(62.dp)
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
            .clip(shape).background(if (night) Color(0xFF1D1D20) else Color.White)
            .border(0.7.dp, c.onSurface.copy(alpha = if (night) 0.1f else 0.06f), shape)
            .padding(7.dp))
            .drawBehind {
                val rtl = layoutDirection == LayoutDirection.Rtl
                val l = start.value.coerceIn(-0.03f, 1f) * size.width
                val r = end.value.coerceIn(0f, 1.03f) * size.width
                val home = OPEN_TAB / (list.size - 1 + OPEN_TAB) * size.width
                val w = (r - l).coerceAtLeast(size.height)
                // the longer it is pulled, the thinner it gets
                val h = size.height * (1f - 0.34f * ((w - home) / home).coerceIn(0f, 1f))
                drawRoundRect(Red.copy(alpha = there), Offset(if (rtl) size.width - l - w else l, (size.height - h) / 2f), Size(w, h), CornerRadius(h / 2f))
            },
            verticalAlignment = Alignment.CenterVertically) {
            for ((i, t) in list.withIndex()) {
                val sel = i == at
                val share by animateFloatAsState(if (sel) OPEN_TAB else 1f, if (Moving.any) spring(0.8f, 330f) else snap(), label = "share")
                KinoTab(t, sel, Modifier.weight(share.coerceAtLeast(0.5f)), black = shorts) { app.go(t.screen) }
            }
        }
    }
}

@Composable
private fun KinoTab(t: Tab, sel: Boolean, modifier: Modifier, black: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val dip by animateFloatAsState(if (pressed) 0.8f else 1f, spring(dampingRatio = 0.42f, stiffness = 520f), label = "dip")
    val ink by animateColorAsState(if (sel) Color.White else if (black) Color(0xFFB4B4B8) else c.onSurfaceVariant, tween(Motion.MEDIUM), label = "ink")
    // the open tab's icon hops as the drop comes in under it
    val hop = remember { Animatable(0f) }
    var was by remember { mutableStateOf(sel) }
    LaunchedEffect(sel) {
        if (sel && !was && Moving.extras) { hop.animateTo(1f, tween(130, easing = Motion.out)); hop.animateTo(0f, spring(0.38f, 420f)) }
        was = sel
    }
    Row(modifier.fillMaxHeight().selectable(sel, interactionSource = touch, indication = null, role = Role.Tab, onClick = {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick); onClick()
    }), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(if (sel) t.on else t.off, t.label, Modifier.size(24.dp).graphicsLayer {
            scaleX = dip; scaleY = dip; translationY = -5.dp.toPx() * hop.value; rotationZ = -9f * hop.value
        }, tint = ink)
        AnimatedVisibility(sel, enter = if (Moving.any) fadeIn(tween(200, 90)) + expandHorizontally(spring(0.8f, 330f)) else fadeIn(snap()),
            exit = if (Moving.any) fadeOut(tween(90)) + shrinkHorizontally(spring(0.9f, 420f)) else fadeOut(snap())) {
            Text(t.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** pulled down at the top: the app's own disc rolls in with the finger and spins like a coin while the list loads */
@Composable
internal fun KinoPull(far: Float, busy: Boolean, modifier: Modifier) {
    val shown = if (busy) 1f else far.coerceIn(0f, 1.4f)
    if (shown <= 0.01f) return
    val spin = if (busy && Moving.any) rememberInfiniteTransition(label = "coin").animateFloat(0f, 360f,
        infiniteRepeatable(tween(850, easing = LinearEasing)), label = "turn").value else 0f
    val pop by animateFloatAsState(if (busy || far >= 1f) 1f else 0.8f, spring(0.4f, 500f), label = "pop")
    HouseMark(modifier.graphicsLayer {
        translationY = (if (busy) 1f else far.coerceAtMost(1.6f)) * 74.dp.toPx() - 48.dp.toPx()
        alpha = shown.coerceAtMost(1f)
        scaleX = pop; scaleY = pop
        rotationZ = if (busy) 0f else far * 300f
        rotationY = spin
        cameraDistance = 8f * density
    }.size(44.dp))
}

/** shown once per start of the app */
private var opened = false

/**
 * The opening: a red screen with a big Y draws itself together into the round mark, the name slides out of it,
 * and the two fly up to where the logo sits in the top bar, over the page that is already there.
 */
@Composable
internal fun KinoIntro(app: AppState) {
    if (opened || app.store.settings.value.noIntro || !Moving.any) return
    val ball = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    val away = remember { Animatable(0f) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(140)
        launch { ball.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 190f)) }
        delay(360)
        launch { name.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }
        delay(460)
        away.animateTo(1f, tween(440, easing = Motion.standard))
        opened = true; gone = true
    }
    if (gone) return
    androidx.compose.runtime.DisposableEffect(Unit) { Stage.opening = true; onDispose { Stage.opening = false } }
    val c = MaterialTheme.colorScheme
    val k = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString("M24 28h15L50 44L61 28h15L56 55v17H44V55z").toPath() }
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.headlineSmall
    // as large as fits the width with the mark beside it, whatever the phone's text size
    val wide = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val (text, times) = remember(style, c.onBackground, wide, dens) {
        fun at(k: Float) = measure.measure(APP_NAME, androidx.compose.ui.text.TextStyle(color = c.onBackground, fontFamily = style.fontFamily,
            fontWeight = FontWeight.ExtraBold, fontSize = LOGO_TEXT * k, letterSpacing = LOGO_SPACING * k), softWrap = false, maxLines = 1)
        val k = with(dens) { ((wide - 48.dp.toPx()) / (32.dp.toPx() + at(1f).size.width)).coerceIn(1f, BIG) }
        at(k) to k
    }
    Box(Modifier.fillMaxSize().drawBehind {
        val b = ball.value
        val a = away.value
        val big = 26.dp.toPx() * times / 2f
        // the page shows through as the mark leaves for the top bar
        drawRect(c.background.copy(alpha = (1f - a * 1.2f).coerceIn(0f, 1f)))
        val gap = 6.dp.toPx() * times
        val whole = big * 2 + gap + text.size.width
        val n = name.value
        // in the middle at first, then aside as the name comes out
        val restX = size.width / 2f - (whole / 2f - big) * n
        val toX = 14.dp.toPx() + 13.dp.toPx()
        val toY = 24.dp.toPx()
        val s = 1f + (1f / times - 1f) * a
        val x = restX + (toX - restX) * a
        val y = size.height * 0.46f + (toY - size.height * 0.46f) * a
        val far = kotlin.math.hypot(size.width, size.height) * 0.62f
        val r = (big + (far - big) * (1f - b)).coerceAtLeast(big * 0.86f) * s
        if (n > 0.01f) drawContext.canvas.let {
            it.save()
            it.clipRect(Rect(x, y - big * 2 * s, size.width * 2, y + big * 2 * s))
            it.translate(x + (big + gap) * s - (1f - n) * text.size.width * 0.7f, y - text.size.height * s / 2f)
            it.scale(s, s)
            drawText(text, alpha = n.coerceIn(0f, 1f))
            it.restore()
        }
        drawCircle(Red, r, Offset(x, y))
        // the letter: larger than the screen's middle at first, in step with the red
        val ks = (big / 50f) * (1f + 1.5f * (1f - b)) * s
        drawContext.canvas.let {
            it.save(); it.translate(x - 50f * ks, y - 50f * ks); it.scale(ks, ks)
            drawPath(k, Color.White)
            it.restore()
        }
    }.clickable(interactionSource = null, indication = null) {})
}

/** the logo's own type (Logo in the top bar), and how much larger the opening draws it at most */
internal val LOGO_TEXT = 22.sp
internal val LOGO_SPACING = (-0.6).sp
private const val BIG = 3.1f

/** a band of light crossing from left to right as [at] goes from 0 to 1 */
internal fun Modifier.drawSweep(at: () -> Float): Modifier = drawBehind {
    val p = at()
    if (p <= 0f || p >= 1f) return@drawBehind
    val w = size.width * 0.35f
    val x = -w + (size.width + 2 * w) * p
    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0f)), Offset(x - w, 0f), Offset(x + w, size.height)))
}

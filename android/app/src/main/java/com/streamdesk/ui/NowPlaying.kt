package com.streamdesk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.AppChannel
import com.streamdesk.PcLink
import com.streamdesk.sourceName
import com.streamdesk.PlayStatus
import com.streamdesk.Thumbs
import com.streamdesk.Track
import com.streamdesk.YtmPos
import kotlin.math.roundToInt

/** true khi đang gõ tìm kiếm: tạm không chuyển sang đồng hồ (bàn phím không báo chạm cho app). */
val holdIdle = mutableStateOf(false)

private enum class Tab(val label: String) { Queue("Tiếp theo"), Playlists("Playlist"), Search("Tìm kiếm") }

/**
 * Màn "Đang phát" kiểu iOS: bên trái ảnh bìa lớn, thanh tua, nút điều khiển;
 * bên phải 3 tab: hàng chờ, playlist, tìm kiếm (YouTube Music qua extension Chrome).
 */
@Composable
fun NowPlaying(link: PcLink, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val sys by link.system.collectAsState()
    val art by link.art.collectAsState()
    val ytm by link.ytm.collectAsState()
    val pos by link.ytmPos.collectAsState()
    val mixer by link.mixer.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Queue) }
    val focus = LocalFocusManager.current
    // Rời tab Tìm kiếm hoặc đóng màn này: bỏ từ khóa và kết quả cũ.
    val selectTab: (Tab) -> Unit = { t ->
        if (t != tab && tab == Tab.Search) link.clearSearch()
        focus.clearFocus()
        tab = t
    }
    DisposableEffect(Unit) { onDispose { link.clearSearch() } }
    val chrome = mixer.apps.firstOrNull { it.name.contains("chrome", ignoreCase = true) }

    // Kéo xuống để về màn điều khiển: kéo ở chỗ trống, hoặc kéo tiếp khi danh sách đã cuộn lên đầu.
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val density = LocalDensity.current
    val closeAt = with(density) { 120.dp.toPx() }
    val close by rememberUpdatedState(onClose)
    fun release(velocity: Float) {
        if (pull.value > closeAt || (velocity > 1500f && pull.value > closeAt / 4)) close()
        else scope.launch { pull.animateTo(0f, Ios.bouncy()) }
    }
    val pullConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Đang kéo màn xuống mà đẩy ngược lên: thu màn về trước, chưa cuộn danh sách.
                if (source == NestedScrollSource.UserInput && pull.value > 0f && available.y < 0f) {
                    val used = maxOf(available.y, -pull.value)
                    scope.launch { pull.snapTo(pull.value + used) }
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    scope.launch { pull.snapTo(pull.value + available.y * 0.6f) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull.value > 0f) {
                    release(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0C0C0E))
            .graphicsLayer {
                val p = pull.value
                translationY = p
                val k = 1f - (p / (size.height * 4f)).coerceIn(0f, 0.08f)
                scaleX = k
                scaleY = k
                shape = RoundedCornerShape(28.dp)
                clip = p > 0f
            }
            .nestedScroll(pullConnection)
            // Không cho chạm lọt xuống lưới phía sau; chạm chỗ trống thì ẩn bàn phím.
            .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { release(tracker.calculateVelocity().y) },
                    onDragCancel = { release(0f) },
                ) { c, dy ->
                    c.consume()
                    tracker.addPosition(c.uptimeMillis, c.position)
                    scope.launch { pull.snapTo((pull.value + dy * 0.7f).coerceAtLeast(0f)) }
                }
            },
    ) {
        val screenW = maxWidth
        val landscape = maxWidth > maxHeight
        val playing = if (ytm.available) !pos.paused else sys.status == PlayStatus.PLAYING
        val current = ytm.items.getOrNull(ytm.current)
        val title = sys.title.ifBlank { current?.title ?: "Không phát" }
        val artist = sys.artist.ifBlank { current?.artist ?: "" }

        val player: @Composable (Modifier) -> Unit = { m ->
            PlayerPane(art, current?.thumb, title, artist, playing, if (ytm.available) pos else null, link, landscape, m, chrome)
        }
        val lists: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tabs(tab, selectTab, Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    CloseButton(onClose)
                }
                Spacer(Modifier.height(10.dp))
                Crossfade(tab, animationSpec = tween(220), label = "tab", modifier = Modifier.weight(1f)) { t ->
                    when (t) {
                        Tab.Queue -> QueueList(ytm.available, ytm.items, ytm.current, playing, link)
                        Tab.Playlists -> PlaylistList(ytm.available, ytm.source, ytm.playlists, link)
                        Tab.Search -> SearchPane(ytm.available, ytm.source, link)
                    }
                }
            }
        }

        if (landscape) {
            Row(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
                player(Modifier.fillMaxHeight().width(screenW * 0.36f))
                Spacer(Modifier.width(24.dp))
                lists(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
                player(Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                lists(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PlayerPane(
    art: ImageBitmap?,
    thumb: String?,
    title: String,
    artist: String,
    playing: Boolean,
    pos: YtmPos?,
    link: PcLink,
    landscape: Boolean,
    modifier: Modifier,
    chrome: AppChannel?,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val artScale by animateFloatAsState(if (playing) 1f else 0.86f, Ios.bouncy(), label = "art")
        Box(
            Modifier
                .then(if (landscape) Modifier.weight(1f, fill = false) else Modifier.width(170.dp))
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = artScale
                    scaleY = artScale
                },
        ) {
            Cover(art, thumb, Modifier.fillMaxSize(), RoundedCornerShape(18.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            color = Ios.Label,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000),
        )
        Text(artist, color = Ios.Secondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        if (pos != null && pos.dur > 0) {
            Spacer(Modifier.height(10.dp))
            SeekBar(pos, link::seek)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Key(54.dp, { link.media("prev") }) { Svg(PrevSvg, Ios.Label, Modifier.size(34.dp)) }
            Key(64.dp, { link.media("play_pause") }) {
                AnimatedContent(
                    playing,
                    transitionSpec = { (scaleIn(Ios.bouncy(), 0.5f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut()) },
                    label = "pp",
                ) { p -> Svg(if (p) PauseSvg else PlaySvg, Ios.Label, Modifier.size(44.dp)) }
            }
            Key(54.dp, { link.media("next") }) { Svg(NextSvg, Ios.Label, Modifier.size(34.dp)) }
        }
        if (chrome != null) {
            Spacer(Modifier.height(4.dp))
            VolumeBar(chrome, link)
        }
    }
}

/** Âm lượng riêng của Chrome trên máy tính (giống ô Google Chrome trong bảng âm lượng). */
@Composable
private fun VolumeBar(app: AppChannel, link: PcLink) {
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(app.volume) }
    val value = if (dragging) local else app.volume
    val h by animateDpAsState(if (dragging) 12.dp else 6.dp, Ios.bouncy(), label = "vol-h")
    val haptic = LocalHapticFeedback.current
    fun set(v: Float) {
        val c = v.coerceIn(0f, 1f)
        if ((c == 0f || c == 1f) && c != local) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        local = c
        link.setAppVolume(app.id, c)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).clickable { link.setAppMuted(app.id, !app.muted) },
            contentAlignment = Alignment.Center,
        ) { Svg(if (app.muted || value == 0f) MuteSvg else VoiceSvg, if (app.muted) Ios.Red else Ios.Secondary, Modifier.size(16.dp)) }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .weight(1f)
                .height(28.dp)
                .pointerInput(app.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            local = app.volume
                            dragging = true
                            set(o.x / size.width)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { c, dx ->
                        c.consume()
                        set(local + dx / size.width)
                    }
                }
                .pointerInput(app.id) { detectTapGestures { o -> set(o.x / size.width) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))) {
                Box(
                    Modifier
                        .fillMaxWidth(value)
                        .fillMaxHeight()
                        .background(if (app.muted) Color.White.copy(alpha = 0.35f) else if (dragging) Color.White else Color.White.copy(alpha = 0.8f)),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            "${(value * 100).roundToInt()}%",
            color = Ios.Tertiary,
            fontSize = 12.sp,
            fontFamily = Rounded,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
        )
    }
}

@Composable
private fun Cover(art: ImageBitmap?, thumb: String?, modifier: Modifier, shape: RoundedCornerShape) {
    val remote by produceState(thumb?.let { Thumbs.cached(it) }, thumb) { value = thumb?.let { Thumbs.load(it) } }
    val img = art ?: remote
    Crossfade(img, animationSpec = tween(350), label = "cover", modifier = modifier.clip(shape)) { i ->
        if (i != null) {
            Image(i, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                Svg(NoteSvg, Color.White.copy(alpha = 0.4f), Modifier.fillMaxSize(0.4f))
            }
        }
    }
}

/** Thanh tua kiểu iOS: mảnh, khi chạm thì dày lên; kéo để chọn vị trí, thả ra mới tua. */
@Composable
private fun SeekBar(pos: YtmPos, onSeek: (Int) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val frac = if (dragging) dragFrac else (pos.pos.toFloat() / pos.dur).coerceIn(0f, 1f)
    val h by animateDpAsState(if (dragging) 12.dp else 6.dp, Ios.bouncy(), label = "seek-h")
    val shown = (frac * pos.dur).roundToInt()
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(pos.dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            dragging = true
                            dragFrac = (o.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((dragFrac * pos.dur).roundToInt())
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                    ) { c, dx ->
                        c.consume()
                        dragFrac = (dragFrac + dx / size.width).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(pos.dur) {
                    detectTapGestures { o -> onSeek(((o.x / size.width).coerceIn(0f, 1f) * pos.dur).roundToInt()) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (dragging) Color.White else Color.White.copy(alpha = 0.8f)))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(clock(shown), color = Ios.Tertiary, fontSize = 12.sp, fontFamily = Rounded, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("-" + clock(pos.dur - shown), color = Ios.Tertiary, fontSize = 12.sp, fontFamily = Rounded, fontWeight = FontWeight.Bold)
        }
    }
}

private fun clock(s: Int): String = "%d:%02d".format(s.coerceAtLeast(0) / 60, s.coerceAtLeast(0) % 60)

@Composable
private fun Key(size: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else 1f, Ios.bouncy(), label = "k")
    val halo by animateFloatAsState(if (pressed) 1f else 0f, tween(120), label = "kh")
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f * halo))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Thanh chọn tab kiểu "segmented control" của iOS: viên sáng trượt sang tab được chọn. */
@Composable
private fun Tabs(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(modifier.height(36.dp).glass(CircleShape, Color.White.copy(alpha = 0.1f)).padding(3.dp)) {
        val w = maxWidth / Tab.entries.size
        val x by animateDpAsState(w * selected.ordinal, Ios.bouncy(), label = "tab-x")
        Box(Modifier.graphicsLayer { translationX = x.toPx() }.width(w).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.22f)))
        Row(Modifier.fillMaxSize()) {
            Tab.entries.forEach { t ->
                val color by animateColorAsState(if (t == selected) Ios.Label else Ios.Secondary, label = "tc")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            if (t != selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(t)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(t.label, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun CloseButton(onClose: () -> Unit) {
    Box(
        Modifier.size(36.dp).glass(CircleShape, Color.White.copy(alpha = 0.12f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) { Svg(CloseSvg, Ios.Secondary, Modifier.size(18.dp)) }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Ios.Secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

private const val NEED_EXT = "Mở YouTube Music, YouTube hoặc SoundCloud trên Chrome của máy tính (đã cài extension StreamDesk) để xem hàng chờ và chọn bài."

@Composable
private fun QueueList(available: Boolean, items: List<Track>, current: Int, playing: Boolean, link: PcLink) {
    if (!available) return Hint(NEED_EXT)
    if (items.isEmpty()) return Hint("Hàng chờ trống. Hãy phát một bài hoặc tìm bài ở tab Tìm kiếm.")
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    ScrollToCurrent(state, current, items.firstOrNull()?.vid)
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 12.dp)) {
        itemsIndexed(items, key = { i, t -> "$i-${t.vid}" }) { i, t ->
            TrackRow(t, isCurrent = i == current, playing = playing) { link.playQueue(i, t.vid) }
        }
    }
}

@Composable
private fun ScrollToCurrent(state: LazyListState, current: Int, firstVid: String?) {
    // Chạy lại cả khi hàng chờ được thay mới (bài đầu đổi), không chỉ khi đổi bài đang phát.
    LaunchedEffect(current, firstVid) {
        if (current >= 0) {
            val visible = state.layoutInfo.visibleItemsInfo.map { it.index }
            if (current !in visible) state.animateScrollToItem((current - 1).coerceAtLeast(0))
        }
    }
}

@Composable
private fun PlaylistList(available: Boolean, source: String, playlists: List<com.streamdesk.Playlist>, link: PcLink) {
    if (!available) return Hint(NEED_EXT)
    if (playlists.isEmpty()) {
        return Hint(
            if (source == "ytm") "Chưa thấy playlist. Đăng nhập YouTube Music trên Chrome và mở thanh bên trái để playlist hiện ra."
            else "Chưa thấy playlist. Đăng nhập ${sourceName(source)} trên Chrome để playlist của bạn hiện ra.",
        )
    }
    val haptic = LocalHapticFeedback.current
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        itemsIndexed(playlists, key = { _, p -> p.id }) { _, p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        link.playPlaylist(p.id)
                    }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center,
                ) { Svg(PlaylistSvg, Ios.Secondary, Modifier.size(24.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.title, color = Ios.Label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.sub.isNotBlank()) Text(p.sub, color = Ios.Secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Svg(PlaySvg, Ios.Secondary, Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun SearchPane(available: Boolean, source: String, link: PcLink) {
    val results by link.results.collectAsState()
    var query by rememberSaveable { mutableStateOf(results.q) }
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    Column {
        Row(
            Modifier.fillMaxWidth().height(42.dp).glass(RoundedCornerShape(12.dp), Color.White.copy(alpha = 0.1f)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Svg(SearchSvg, Ios.Secondary, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Tìm trên ${sourceName(source)}…", color = Ios.Tertiary, fontSize = 16.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Ios.Label, fontSize = 16.sp),
                    cursorBrush = SolidColor(Ios.Pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        link.search(query.trim())
                        focus.clearFocus()
                    }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { holdIdle.value = it.isFocused },
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)).clickable {
                        query = ""
                        link.clearSearch()
                    },
                    contentAlignment = Alignment.Center,
                ) { Svg(CloseSvg, Color.Black.copy(alpha = 0.7f), Modifier.size(13.dp)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            results.loading -> Hint("Đang tìm…")
            results.error -> Hint(
                if (source == "ytm") "Không tìm được. Kiểm tra mạng của máy tính rồi thử lại."
                else "Không tìm được. Thử tải lại trang ${sourceName(source)} trên Chrome rồi tìm lại.",
            )
            results.q.isNotEmpty() && results.items.isEmpty() -> Hint("Không có kết quả cho \"${results.q}\".")
            results.items.isEmpty() -> Hint(if (available) "Gõ tên bài hoặc nghệ sĩ rồi bấm tìm trên bàn phím." else NEED_EXT)
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                itemsIndexed(results.items, key = { i, t -> "$i-${t.vid}" }) { _, t ->
                    TrackRow(t, isCurrent = false, playing = false) {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        link.playVideo(t.vid)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(t: Track, isCurrent: Boolean, playing: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (isCurrent) Color.White.copy(alpha = 0.12f) else Color.Transparent, label = "row")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Cover(null, t.thumb, Modifier.fillMaxSize(), RoundedCornerShape(9.dp))
            if (isCurrent) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.45f)))
                Equalizer(playing)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.title,
                color = if (isCurrent) Ios.Pink else Ios.Label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(t.artist, color = Ios.Secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.len.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(t.len, color = Ios.Tertiary, fontSize = 13.sp, fontFamily = Rounded, fontWeight = FontWeight.Bold)
        }
    }
}

/** Ba cột nhảy nhịp trên bài đang phát; đứng yên khi tạm dừng. */
@Composable
private fun Equalizer(playing: Boolean) {
    val t = rememberInfiniteTransition(label = "eq")
    val phases = listOf(0, 180, 360)
    Row(Modifier.size(20.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        phases.forEach { delay ->
            val h by t.animateFloat(
                0.3f, 1f,
                infiniteRepeatable(tween(420, delayMillis = delay, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar",
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(if (playing) h else 0.3f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White),
            )
        }
    }
}

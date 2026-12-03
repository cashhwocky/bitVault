package com.bitdroid.bitvault.ui

import android.graphics.ImageDecoder
import android.graphics.SurfaceTexture
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bitdroid.bitvault.Crypto
import com.bitdroid.bitvault.Item
import com.bitdroid.bitvault.Kind
import com.bitdroid.bitvault.MainActivity
import com.bitdroid.bitvault.Screen
import com.bitdroid.bitvault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val fullFmt = SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault())

@Composable
fun ViewerScreen(a: MainActivity) {
    val list = a.viewerList
    if (list.isEmpty()) { LaunchedEffect(Unit) { a.screen = Screen.HOME }; return }
    val pager = rememberPagerState(initialPage = a.viewerIndex.coerceIn(0, list.lastIndex), pageCount = { list.size })
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Item?>(null) }
    BackHandler { a.screen = Screen.HOME }
    LaunchedEffect(pager.currentPage) { a.viewerIndex = pager.currentPage; zoomed = false }
    LaunchedEffect(list.size) { if (pager.currentPage > list.lastIndex) pager.scrollToPage(list.lastIndex) }

    val current = list.getOrNull(pager.currentPage) ?: list.last()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { list[it].id }) { page ->
            val item = list[page]
            when (item.kind) {
                Kind.PHOTO -> PhotoPage(a, item, onTap = { chrome = !chrome }, onZoom = { zoomed = it })
                Kind.VIDEO -> VideoPage(a, item, active = page == pager.currentPage, showControls = chrome, onTap = { chrome = !chrome })
                Kind.FILE -> FilePage(a, item)
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color(0x66000000)).statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(G.BACK, Color.White, Color(0x33FFFFFF), 46) { a.screen = Screen.HOME }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(current.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fullFmt.format(Date(current.taken))} · ${sizeText(current.size)}", color = Color(0xCCFFFFFF), fontSize = 12.sp, maxLines = 1)
                }
                Text("${pager.currentPage + 1}/${list.size}", color = Color(0xCCFFFFFF), fontSize = 13.sp)
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            val t = tones()
            Row(
                Modifier.navigationBarsPadding().padding(bottom = if (current.kind == Kind.VIDEO) 92.dp else 16.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(32.dp)).background(t.bar.copy(alpha = 0.95f)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerAction(G.RESTORE, "Restore") { a.restore(listOf(current)) }
                if (current.kind != Kind.PHOTO) ViewerAction(G.OPEN, "Open with") { a.openWith(current) }
                ViewerAction(G.TRASH, "Delete") { confirmDelete = current }
            }
        }
    }

    confirmDelete?.let { item ->
        ConfirmDialog(
            "Delete for good?", "\"${item.name}\" is only in bitVault, so deleting it can't be undone. Use Restore to put it back in your gallery instead.",
            "Delete", danger = true,
            onYes = { a.delete(listOf(item)); confirmDelete = null }, onNo = { confirmDelete = null },
        )
    }
}

@Composable
private fun ViewerAction(g: G, label: String, onClick: () -> Unit) {
    val t = tones()
    Row(
        Modifier.clip(RoundedCornerShape(26.dp)).squish(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(g, t.barInk, 22.dp)
        Spacer(Modifier.width(8.dp))
        Text(label, color = t.barInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

// --------------------------------------------------------------------------------- photo

@Composable
private fun PhotoPage(a: MainActivity, item: Item, onTap: () -> Unit, onZoom: (Boolean) -> Unit) {
    val maxSide = with(androidx.compose.ui.platform.LocalDensity.current) {
        val c = LocalConfiguration.current
        (maxOf(c.screenWidthDp, c.screenHeightDp).dp.toPx() * 2f).toInt().coerceAtMost(4096)
    }
    val full by produceState<ImageBitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            val bytes = Vault.bytes(a, item) ?: return@withContext null
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { dec, info, _ ->
                    val big = maxOf(info.size.width, info.size.height)
                    var sample = 1
                    while (big / (sample * 2) >= maxSide) sample *= 2
                    dec.setTargetSampleSize(sample)
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    val thumb = rememberThumb(a, item)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val shownScale by animateFloatAsState(scale, label = "z")

    Box(
        Modifier.fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { p ->
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero; onZoom(false) }
                        else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - p) * 1.5f; onZoom(true) }
                    },
                )
            }
            .pointerInput(item.id, scale > 1f) {
                // pinch / pan only while zoomed in (double-tap to zoom), so swiping still changes photo
                if (scale > 1f) detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset += pan
                    if (scale <= 1.01f) { scale = 1f; offset = Offset.Zero; onZoom(false) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val img = full ?: thumb
        if (img != null) Image(
            img, item.name,
            Modifier.fillMaxSize().graphicsLayer { scaleX = shownScale; scaleY = shownScale; translationX = offset.x; translationY = offset.y },
            contentScale = ContentScale.Fit,
        )
    }
}

// --------------------------------------------------------------------------------- video

/** Feeds MediaPlayer straight from the encrypted file, decrypting chunks as it seeks. */
private class VaultSource(private val r: Crypto.Reader) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = r.readAt(position, buffer, offset, size)
    override fun getSize(): Long = r.size
    override fun close() = r.close()
}

@Composable
private fun VideoPage(a: MainActivity, item: Item, active: Boolean, showControls: Boolean, onTap: () -> Unit) {
    val t = tones()
    val player = remember(item.id) { MediaPlayer() }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableIntStateOf(0) }
    var pos by remember { mutableIntStateOf(0) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    var failed by remember { mutableStateOf(false) }
    var surface by remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(item.id) {
        val reader = Vault.reader(a, item)
        if (reader == null) failed = true else runCatching {
            player.setDataSource(VaultSource(reader))
            player.setOnPreparedListener { mp -> duration = mp.duration; ready = true }
            player.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) aspect = w.toFloat() / h }
            player.setOnCompletionListener { playing = false }
            player.setOnErrorListener { _, _, _ -> failed = true; true }
            player.prepareAsync()
        }.onFailure { failed = true }
        onDispose { runCatching { player.release() } }
    }
    LaunchedEffect(surface, ready) { surface?.let { s -> if (ready) runCatching { player.setSurface(s) } } }
    LaunchedEffect(active, ready) {
        if (!ready) return@LaunchedEffect
        if (active) { player.start(); playing = true } else { runCatching { player.pause() }; playing = false }
    }
    LaunchedEffect(playing) {
        while (playing) { pos = runCatching { player.currentPosition }.getOrDefault(pos); delay(250) }
    }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }, contentAlignment = Alignment.Center) {
        if (failed) {
            Text("This video can't play here.\nTry Open with.", color = Color.White, textAlign = TextAlign.Center)
        } else {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { surface = Surface(st) }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { surface = null; return true }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f),
            )
        }
        if (!failed && ready) AnimatedVisibility(showControls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp)).background(t.bar.copy(alpha = 0.95f)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CookieShape(6, 0.1f)).background(t.pill).squish {
                        if (playing) { player.pause(); playing = false } else { player.start(); playing = true }
                    },
                    contentAlignment = Alignment.Center,
                ) { Glyph(if (playing) G.PAUSE else G.PLAY, t.onPill, 22.dp) }
                Spacer(Modifier.width(10.dp))
                Text(clock(pos), color = t.barInk, fontSize = 12.sp)
                Slider(
                    value = if (duration > 0) pos.toFloat() / duration else 0f,
                    onValueChange = { f -> pos = (f * duration).toInt(); runCatching { player.seekTo(pos.toLong(), MediaPlayer.SEEK_CLOSEST) } },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = t.pill, activeTrackColor = t.pill, inactiveTrackColor = t.card2),
                )
                Text(clock(duration), color = t.barInk, fontSize = 12.sp)
            }
        }
    }
}

private fun clock(ms: Int): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// --------------------------------------------------------------------------------- file

@Composable
private fun FilePage(a: MainActivity, item: Item) {
    val t = tones()
    Box(Modifier.fillMaxSize().background(t.bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            SpinCookie(G.FILE, 130)
            Spacer(Modifier.height(24.dp))
            Text(item.name, color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("${sizeText(item.size)} · ${item.mime}", color = t.sub, fontSize = 14.sp)
            Spacer(Modifier.height(24.dp))
            BigButton("Open with…") { a.openWith(item) }
            Spacer(Modifier.height(8.dp))
            Text("Opens a temporary decrypted copy that's wiped when bitVault locks.", color = t.sub, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

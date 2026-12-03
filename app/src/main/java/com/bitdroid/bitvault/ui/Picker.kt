package com.bitdroid.bitvault.ui

import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitdroid.bitvault.MainActivity
import com.bitdroid.bitvault.Screen
import com.bitdroid.bitvault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pickerThumbs = android.util.LruCache<String, ImageBitmap>(200)

@Composable
fun PickerScreen(a: MainActivity) {
    val t = tones()
    var picked by remember { mutableStateOf(listOf<android.net.Uri>()) }
    val access = a.galleryAccess
    val gallery by produceState(emptyList<Vault.GalleryItem>(), access) {
        value = withContext(Dispatchers.IO) { if (access == MainActivity.GalleryAccess.NONE) emptyList() else Vault.gallery(a) }
    }
    BackHandler { a.screen = Screen.HOME }
    LaunchedEffect(Unit) { pickerThumbs.evictAll() }

    Box(Modifier.fillMaxSize().background(t.bg)) {
        LazyVerticalGrid(
            GridCells.Adaptive(100.dp),
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 130.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoundIcon(G.BACK, t.text, t.card, 48) { a.screen = Screen.HOME }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Pick to lock", color = t.text, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Text(if (picked.isEmpty()) "Tap photos and videos" else "${picked.size} picked", color = t.sub, fontSize = 14.sp)
                        }
                        if (gallery.isNotEmpty()) Box(
                            Modifier.clip(RoundedCornerShape(50)).background(t.card).squish {
                                picked = if (picked.size == gallery.size) emptyList() else gallery.map { it.uri }
                            }.padding(horizontal = 14.dp, vertical = 9.dp),
                        ) { Text(if (picked.size == gallery.size) "None" else "All", color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                    when (access) {
                        MainActivity.GalleryAccess.NONE -> Banner("bitVault needs to see your photos and videos to lock them.", "Allow") { a.askGallery() }
                        MainActivity.GalleryAccess.PARTIAL -> Banner("bitVault can only see the photos you picked.", "Allow all") { a.askGallery() }
                        else -> {}
                    }
                }
            }
            items(gallery, key = { it.uri.toString() }) { g ->
                val on = g.uri in picked
                val s by animateFloatAsState(if (on) 0.84f else 1f, spring(0.5f, 500f), label = "p")
                Box(
                    Modifier.aspectRatio(1f).graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(if (on) 28.dp else 12.dp)).background(t.card)
                        .squish { picked = if (on) picked - g.uri else picked + g.uri },
                ) {
                    val bmp by produceState<ImageBitmap?>(pickerThumbs.get(g.uri.toString()), g.uri) {
                        if (value != null) return@produceState
                        value = withContext(Dispatchers.IO) {
                            runCatching { a.contentResolver.loadThumbnail(g.uri, Size(300, 300), null).asImageBitmap() }.getOrNull()
                        }?.also { pickerThumbs.put(g.uri.toString(), it) }
                    }
                    bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (g.isVideo) Text(
                        dur(g.duration), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    AnimatedVisibility(on, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                        Box(Modifier.size(28.dp).clip(CookieShape(6, 0.12f)).background(t.pill), contentAlignment = Alignment.Center) {
                            Text("${picked.indexOf(g.uri) + 1}", color = t.onPill, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            picked.isNotEmpty(), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(Modifier.navigationBarsPadding().padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(32.dp)).background(t.pill)
                        .squish { a.importUris(picked) }.padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Glyph(G.LOCK, t.onPill, 24.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Lock ${picked.size} item${if (picked.size == 1) "" else "s"}", color = t.onPill, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

private fun dur(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Banner(text: String, button: String, onClick: () -> Unit) {
    val t = tones()
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(24.dp)).background(t.tonal).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = t.onTonal, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Box(Modifier.clip(RoundedCornerShape(50)).background(t.onTonal).squish(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp)) {
            Text(button, color = t.tonal, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

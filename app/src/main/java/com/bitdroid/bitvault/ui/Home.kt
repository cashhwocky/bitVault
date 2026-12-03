package com.bitdroid.bitvault.ui

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitdroid.bitvault.BuildConfig
import com.bitdroid.bitvault.Item
import com.bitdroid.bitvault.Kind
import com.bitdroid.bitvault.LockType
import com.bitdroid.bitvault.MainActivity
import com.bitdroid.bitvault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TABS = listOf(Tab(G.PHOTO, "Photos"), Tab(G.VIDEO, "Videos"), Tab(G.FILE, "Files"), Tab(G.GEAR, "Settings"))

fun sizeText(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> "%.0f KB".format(b / 1024.0)
    else -> "$b B"
}

@Composable
fun HomeScreen(a: MainActivity) {
    val t = tones()
    val pager = rememberPagerState(pageCount = { TABS.size })
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var addOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<List<Item>?>(null) }
    var changing by remember { mutableStateOf(false) }

    LaunchedEffect(pager.currentPage) { selected = emptySet() }
    BackHandler(selected.isNotEmpty()) { selected = emptySet() }
    BackHandler(addOpen) { addOpen = false }

    if (changing) {
        BackHandler { changing = false }
        SetupScreen(a, changing = true) { changing = false }
        return
    }

    val photos = a.items.filter { it.kind == Kind.PHOTO }
    val videos = a.items.filter { it.kind == Kind.VIDEO }
    val files = a.items.filter { it.kind == Kind.FILE }
    val selItems = a.items.filter { it.id in selected }

    Box(Modifier.fillMaxSize().background(t.bg)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            when (page) {
                0 -> MediaGrid(a, "Photos", photos, selected, { selected = it }, G.PHOTO, "No photos locked yet")
                1 -> MediaGrid(a, "Videos", videos, selected, { selected = it }, G.VIDEO, "No videos locked yet")
                2 -> FileList(a, files, selected) { selected = it }
                else -> SettingsPage(a, onChangeSecret = { changing = true })
            }
        }

        // selection bar (top)
        AnimatedVisibility(
            selected.isNotEmpty(),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(t.pill)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(G.CLOSE, t.onPill, Color.Transparent) { selected = emptySet() }
                Text("${selected.size} selected", color = t.onPill, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
                RoundIcon(G.RESTORE, t.onPill, Color.Transparent) { a.restore(selItems); selected = emptySet() }
                RoundIcon(G.TRASH, t.onPill, Color.Transparent) { confirmDelete = selItems }
            }
        }

        SliderTabBar(
            TABS, pager.currentPage, pager.currentPage + pager.currentPageOffsetFraction,
            onSelect = { i -> scope.launch { pager.animateScrollToPage(i) } },
            actionGlyph = G.PLUS, onAction = { addOpen = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // add sheet
        AnimatedVisibility(addOpen, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(remember { MutableInteractionSource() }, null) { addOpen = false })
        }
        AnimatedVisibility(
            addOpen, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(t.card)
                    .padding(18.dp),
            ) {
                Text("Add to bitVault", color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (Vault.setting(a, "deleteOriginals", true)) "Originals get removed after they're safely locked (Android asks you first)."
                    else "Originals stay where they are (change this in Settings).",
                    color = t.sub, fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AddTile(G.PHOTO, "Photos & videos", "From your gallery", Modifier.weight(1f)) { addOpen = false; a.openPicker() }
                    AddTile(G.FILE, "Files", "Any type, from Files", Modifier.weight(1f)) { addOpen = false; a.pickFiles() }
                }
            }
        }
    }

    confirmDelete?.let { list ->
        ConfirmDialog(
            "Delete ${list.size} item${if (list.size == 1) "" else "s"}?",
            "They're deleted from bitVault for good. They're not in your gallery anymore, so this can't be undone. Use Restore instead if you want them back.",
            "Delete", danger = true,
            onYes = { a.delete(list); selected = emptySet(); confirmDelete = null },
            onNo = { confirmDelete = null },
        )
    }
}

@Composable
fun RoundIcon(g: G, ink: Color, bg: Color, size: Int = 46, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CookieShape(6, 0.08f)).background(bg).squish(onClick = onClick), contentAlignment = Alignment.Center) {
        Glyph(g, ink, (size * 0.5f).dp)
    }
}

@Composable
private fun AddTile(g: G, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val t = tones()
    Column(modifier.clip(RoundedCornerShape(28.dp)).background(t.card2).squish(onClick = onClick).padding(16.dp)) {
        Box(Modifier.size(52.dp).clip(CookieShape(9, 0.07f)).background(t.pill), contentAlignment = Alignment.Center) { Glyph(g, t.onPill, 26.dp) }
        Spacer(Modifier.height(14.dp))
        Text(title, color = t.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = t.sub, fontSize = 13.sp)
    }
}

@Composable
private fun PageHeader(a: MainActivity, title: String, sub: String) {
    val t = tones()
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = t.text, fontSize = 36.sp, fontWeight = FontWeight.Black)
            Text(sub, color = t.sub, fontSize = 15.sp)
        }
        RoundIcon(G.LOCK, t.onTonal, t.tonal, 52) { a.lockNow() }
    }
}

@Composable
private fun Empty(g: G, text: String) {
    val t = tones()
    Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SpinCookie(g, 110)
        Spacer(Modifier.height(20.dp))
        Text(text, color = t.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Tap + to add some", color = t.sub, fontSize = 15.sp)
    }
}

@Composable
fun rememberThumb(a: MainActivity, item: Item): ImageBitmap? {
    val v by produceState<ImageBitmap?>(a.thumbs.get(item.id), item.id) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            Vault.thumb(a, item)?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
        }?.also { a.thumbs.put(item.id, it) }
    }
    return v
}

@Composable
private fun MediaGrid(
    a: MainActivity, title: String, list: List<Item>, selected: Set<String>, onSelect: (Set<String>) -> Unit, g: G, empty: String,
) {
    val t = tones()
    val bytes = list.sumOf { it.size }
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp),
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PageHeader(a, title, if (list.isEmpty()) "Locked and encrypted" else "${list.size} · ${sizeText(bytes)}")
        }
        if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Empty(g, empty) }
        itemsIndexed(list, key = { _, it -> it.id }) { i, item ->
            val on = item.id in selected
            val s by animateFloatAsState(if (on) 0.86f else 1f, spring(0.5f, 500f), label = "sel")
            Box(
                Modifier.aspectRatio(1f).graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(if (on) 30.dp else 18.dp)).background(t.card)
                    .squish(onLongClick = { onSelect(selected + item.id) }) {
                        when {
                            selected.isNotEmpty() -> onSelect(if (on) selected - item.id else selected + item.id)
                            else -> a.openViewer(list, i)
                        }
                    },
            ) {
                val bmp = rememberThumb(a, item)
                if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Glyph(g, t.sub, 34.dp) }
                if (item.kind == Kind.VIDEO) Box(
                    Modifier.align(Alignment.BottomStart).padding(6.dp).size(26.dp).clip(CookieShape(6, 0.1f)).background(Color(0x99000000)),
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.PLAY, Color.White, 14.dp) }
                AnimatedVisibility(on, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    Box(Modifier.size(28.dp).clip(CookieShape(6, 0.12f)).background(t.pill), contentAlignment = Alignment.Center) { Glyph(G.CHECK, t.onPill, 18.dp) }
                }
            }
        }
    }
}

private val dateFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

@Composable
private fun FileList(a: MainActivity, list: List<Item>, selected: Set<String>, onSelect: (Set<String>) -> Unit) {
    val t = tones()
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { PageHeader(a, "Files", if (list.isEmpty()) "Documents, PDFs, anything" else "${list.size} · ${sizeText(list.sumOf { it.size })}") }
        if (list.isEmpty()) item { Empty(G.FILE, "No files locked yet") }
        itemsIndexed(list, key = { _, it -> it.id }) { i, item ->
            val on = item.id in selected
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (on) t.pill else t.card)
                    .squish(onLongClick = { onSelect(selected + item.id) }) {
                        if (selected.isNotEmpty()) onSelect(if (on) selected - item.id else selected + item.id) else a.openViewer(list, i)
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(46.dp).clip(CookieShape(9, 0.07f)).background(if (on) t.onPill else t.card2), contentAlignment = Alignment.Center) {
                    Glyph(if (on) G.CHECK else G.FILE, if (on) t.pill else t.text, 24.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = if (on) t.onPill else t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${sizeText(item.size)} · ${dateFmt.format(Date(item.added))}", color = if (on) t.onPill.copy(alpha = 0.8f) else t.sub, fontSize = 13.sp)
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------- settings

@Composable
private fun SettingsPage(a: MainActivity, onChangeSecret: () -> Unit) {
    val t = tones()
    var deleteOriginals by remember { mutableStateOf(Vault.setting(a, "deleteOriginals", true)) }
    var autoUpdate by remember { mutableStateOf(Vault.setting(a, "autoUpdate", true)) }
    var autoLock by remember { mutableStateOf(Vault.autoLockSec(a)) }
    var confirmRestoreAll by remember { mutableStateOf(false) }
    var confirmErase by remember { mutableStateOf(0) }
    val type = Vault.lockType(a)
    val bioAvail = remember { com.bitdroid.bitvault.Bio.available(a) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PageHeader(a, "Settings", "${a.items.size} items · ${sizeText(a.items.sumOf { it.size })}")

        Group("Unlock") {
            ToggleRow(
                "Fingerprint or face",
                if (!bioAvail) "Set up a fingerprint (or Class 3 face) in phone settings first" else "Your ${if (type == LockType.PIN) "PIN" else "password"} still works as a backup",
                a.bioOn, enabled = bioAvail,
            ) { on ->
                if (on) enableBio(a) {} else { Vault.disableBio(a); a.bioOn = false }
            }
            ActionRow("Change ${if (type == LockType.PIN) "PIN" else "password"}", "Or switch between PIN and password") { onChangeSecret() }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Lock when I leave", color = t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Right away", 30 to "30 s", 60 to "1 min", 300 to "5 min").forEach { (sec, label) ->
                        val on = autoLock == sec
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(if (on) t.pill else t.card2)
                                .squish { autoLock = sec; Vault.setAutoLockSec(a, sec) }.padding(horizontal = 14.dp, vertical = 9.dp),
                        ) { Text(label, color = if (on) t.onPill else t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }

        Group("Privacy") {
            ToggleRow("Remove originals after locking", "Deletes them from your gallery once the encrypted copy checks out. Android asks you first.", deleteOriginals) {
                deleteOriginals = it; Vault.setSetting(a, "deleteOriginals", it)
            }
            ToggleRow("Hide from screenshots and recents", "Blocks screenshots, screen recording and the recent-apps preview", a.secure) {
                a.secure = it; Vault.setSetting(a, "secure", it); a.applySecure()
            }
        }

        Group("Updates") {
            ToggleRow("Check for updates automatically", "From GitHub releases", autoUpdate) { autoUpdate = it; Vault.setSetting(a, "autoUpdate", it) }
            ActionRow("Check now", "You have ${BuildConfig.VERSION_NAME}") { a.checkUpdate(true) }
        }

        Group("Your stuff") {
            ActionRow("Restore everything", "Puts every item back in your gallery / Downloads and empties bitVault") { confirmRestoreAll = true }
            ActionRow("Erase bitVault", "Deletes everything inside and your PIN/password", danger = true) { confirmErase = 1 }
        }

        Group("How it works") {
            Text(
                "Items are encrypted with AES-256-GCM using a random key that only exists in memory while bitVault is unlocked. " +
                    "That key is locked by your ${if (type == LockType.PIN) "PIN" else "password"} (PBKDF2, 210k rounds) and, if you turn it on, by a " +
                    "fingerprint/face key in your phone's secure hardware. Nothing is uploaded anywhere.\n\n" +
                    "Removing originals deletes them from your phone's gallery, but cloud copies (like Google Photos backup) are separate: delete those there.",
                color = t.sub, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(16.dp),
            )
        }

        Text("bitVault ${BuildConfig.VERSION_NAME} · Made by Alex Desrosier", color = t.sub, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }

    if (confirmRestoreAll) ConfirmDialog(
        "Restore everything?", "All ${a.items.size} items go back to your gallery (Pictures/bitVault, Movies/bitVault) and Downloads/bitVault, then leave bitVault.",
        "Restore", onYes = { confirmRestoreAll = false; a.restore(a.items) }, onNo = { confirmRestoreAll = false },
    )
    if (confirmErase == 1) ConfirmDialog(
        "Erase bitVault?", "Everything inside (${a.items.size} items) is destroyed. It's not in your gallery anymore, so it's gone for good.",
        "Continue", danger = true, onYes = { confirmErase = 2 }, onNo = { confirmErase = 0 },
    )
    if (confirmErase == 2) ConfirmDialog(
        "Really erase?", "Last chance. This can't be undone.", "Erase everything", danger = true,
        onYes = {
            confirmErase = 0
            Vault.erase(a); a.thumbs.evictAll(); a.items = emptyList(); a.bioOn = false; a.screen = com.bitdroid.bitvault.Screen.SETUP
        },
        onNo = { confirmErase = 0 },
    )
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val t = tones()
    Text(title, color = t.pill, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp, top = 8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(t.card)) { content() }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val t = tones()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!on) }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) t.text else t.sub, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = t.sub, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            on, onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = t.pill, checkedThumbColor = t.onPill, uncheckedTrackColor = t.card2, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = t.sub),
        )
    }
}

@Composable
private fun ActionRow(title: String, sub: String, danger: Boolean = false, onClick: () -> Unit) {
    val t = tones()
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, color = if (danger) t.danger else t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = t.sub, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

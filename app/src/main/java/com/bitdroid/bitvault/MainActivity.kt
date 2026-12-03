package com.bitdroid.bitvault

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.FileProvider
import com.bitdroid.bitvault.ui.VaultRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class Screen { SETUP, LOCKED, HOME, PICKER, VIEWER }

class Busy(val title: String, val done: Int, val total: Int, val fraction: Float)

class MainActivity : ComponentActivity() {

    // ---------------------------------------------------------------- UI state
    var screen by mutableStateOf(Screen.LOCKED)
    var items by mutableStateOf(listOf<Item>())
    var busy by mutableStateOf<Busy?>(null)
    var viewerList by mutableStateOf(listOf<Item>())
    var viewerIndex by mutableStateOf(0)
    var pendingFileDelete by mutableStateOf<List<Uri>>(emptyList())
    var update by mutableStateOf<Pair<String, String>?>(null) // version, url
    var galleryAccess by mutableStateOf(GalleryAccess.NONE)
    var bioOn by mutableStateOf(false)
    var secure by mutableStateOf(true)

    enum class GalleryAccess { NONE, PARTIAL, FULL }

    val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val thumbs = object : android.util.LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Set while we deliberately leave for a system screen, so auto-lock doesn't fire. */
    private var keepAlive = false
    private var stoppedAt = 0L
    private var grace = false
    private var pendingShared: List<Uri> = emptyList()

    // ---------------------------------------------------------------- launchers
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        keepAlive = false
        galleryAccess = checkGallery()
    }
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        keepAlive = false
        toast(if (r.resultCode == Activity.RESULT_OK) "Removed from your gallery. Only bitVault has them now."
        else "Kept the originals in your gallery too.")
    }
    private val docsLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        keepAlive = false
        if (uris.isNotEmpty()) importUris(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        secure = Vault.setting(this, "secure", true)
        applySecure()
        Vault.openDir(this).listFiles()?.forEach { it.delete() }
        screen = when {
            !Vault.isSetUp(this) -> Screen.SETUP
            Vault.unlocked -> Screen.HOME
            else -> Screen.LOCKED
        }
        bioOn = Vault.bioOn(this)
        if (Vault.unlocked) reload()
        takeShared(intent)
        setContent { VaultRoot(this) }
        maybeAutoUpdate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    override fun onStart() {
        super.onStart()
        if (Vault.unlocked && stoppedAt > 0) {
            var limit = Vault.autoLockSec(this) * 1000L
            if (grace) limit = maxOf(limit, 10 * 60_000L) // came back from a picker / "Open with" app
            if (System.currentTimeMillis() - stoppedAt > limit) lockNow()
        }
        stoppedAt = 0L
        galleryAccess = checkGallery()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        if (!keepAlive && Vault.autoLockSec(this) == 0) lockNow()
        else { stoppedAt = System.currentTimeMillis(); grace = keepAlive }
    }

    // ---------------------------------------------------------------- lock / unlock
    fun afterUnlock() {
        Vault.clearFails(this)
        reload()
        screen = Screen.HOME
        if (pendingShared.isNotEmpty()) {
            val u = pendingShared; pendingShared = emptyList(); importUris(u)
        }
    }

    fun lockNow() {
        if (!Vault.isSetUp(this)) return
        Vault.lock(this)
        thumbs.evictAll()
        items = emptyList()
        viewerList = emptyList()
        busy = null
        screen = Screen.LOCKED
    }

    fun reload() {
        items = runCatching { Vault.loadIndex(this) }.getOrDefault(emptyList()).sortedByDescending { it.taken }
    }

    fun applySecure() {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    // ---------------------------------------------------------------- gallery permission
    fun checkGallery(): GalleryAccess {
        fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO) -> GalleryAccess.FULL
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> GalleryAccess.PARTIAL
            else -> GalleryAccess.NONE
        }
    }

    fun askGallery() {
        keepAlive = true
        val perms = mutableListOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        if (Build.VERSION.SDK_INT >= 34) perms += Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        permLauncher.launch(perms.toTypedArray())
    }

    fun openPicker() {
        galleryAccess = checkGallery()
        if (galleryAccess == GalleryAccess.NONE) askGallery()
        screen = Screen.PICKER
    }

    fun pickFiles() {
        keepAlive = true
        docsLauncher.launch(arrayOf("*/*"))
    }

    // ---------------------------------------------------------------- import
    private fun takeShared(intent: Intent?) {
        intent ?: return
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        intent.action = Intent.ACTION_MAIN
        if (Vault.unlocked) importUris(uris) else pendingShared = uris
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || busy != null) return
        busy = Busy("Locking", 0, uris.size, 0f)
        io.launch {
            val sources = uris.map { Vault.describe(this@MainActivity, it) }
            val totalBytes = sources.sumOf { it.size.coerceAtLeast(0) }.coerceAtLeast(1)
            var doneBytes = 0L
            val added = mutableListOf<Item>()
            val okMedia = mutableListOf<Uri>()
            val okDocs = mutableListOf<Uri>()
            var failed = 0
            sources.forEachIndexed { i, src ->
                val base = doneBytes
                val item = Vault.importOne(this@MainActivity, src) { b ->
                    val f = ((base + b).toFloat() / totalBytes).coerceIn(0f, 1f)
                    busy = Busy("Locking", i + 1, sources.size, f)
                }
                doneBytes += src.size.coerceAtLeast(0)
                if (item == null) failed++ else {
                    added += item
                    if (src.fromMediaStore) okMedia += src.uri
                    else if (DocumentsContract.isDocumentUri(this@MainActivity, src.uri)) okDocs += src.uri
                }
            }
            runCatching { Vault.add(this@MainActivity, added) }
            withContext(Dispatchers.Main) {
                busy = null
                reload()
                if (screen == Screen.PICKER) screen = Screen.HOME
                toast(buildString {
                    append("Locked ${added.size} item${if (added.size == 1) "" else "s"}")
                    if (failed > 0) append(" · $failed couldn't be read and were left alone")
                })
                if (Vault.setting(this@MainActivity, "deleteOriginals", true)) {
                    if (okMedia.isNotEmpty()) requestGalleryDelete(okMedia)
                    if (okDocs.isNotEmpty()) pendingFileDelete = okDocs
                }
            }
        }
    }

    /** Android shows its own "Allow bitVault to delete…?" sheet, so nothing goes without your OK. */
    private fun requestGalleryDelete(uris: List<Uri>) {
        runCatching {
            val pi = MediaStore.createDeleteRequest(contentResolver, uris)
            keepAlive = true
            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }.onFailure { keepAlive = false; toast("Couldn't remove the originals: ${it.message}") }
    }

    fun deleteDocs(uris: List<Uri>) {
        pendingFileDelete = emptyList()
        io.launch {
            var n = 0
            uris.forEach { if (runCatching { DocumentsContract.deleteDocument(contentResolver, it) }.getOrDefault(false)) n++ }
            withContext(Dispatchers.Main) {
                toast(if (n == uris.size) "Deleted the original files" else "Deleted $n of ${uris.size} originals (that folder doesn't allow deleting the rest)")
            }
        }
    }

    // ---------------------------------------------------------------- item actions
    fun restore(sel: List<Item>, thenRemove: Boolean = true) {
        if (sel.isEmpty() || busy != null) return
        busy = Busy("Restoring", 0, sel.size, 0f)
        io.launch {
            val ok = mutableSetOf<String>()
            sel.forEachIndexed { i, it ->
                if (Vault.restore(this@MainActivity, it)) ok += it.id
                busy = Busy("Restoring", i + 1, sel.size, (i + 1f) / sel.size)
            }
            if (thenRemove) runCatching { Vault.remove(this@MainActivity, ok) }
            withContext(Dispatchers.Main) {
                busy = null
                reload()
                if (screen == Screen.VIEWER) fixViewer(ok)
                toast(if (ok.size == sel.size) "Back in your gallery (bitVault folder)" else "Restored ${ok.size} of ${sel.size}; the rest stayed in bitVault")
            }
        }
    }

    fun delete(sel: List<Item>) {
        val ids = sel.map { it.id }.toSet()
        io.launch {
            runCatching { Vault.remove(this@MainActivity, ids) }
            withContext(Dispatchers.Main) {
                ids.forEach { thumbs.remove(it) }
                reload()
                if (screen == Screen.VIEWER) fixViewer(ids)
                toast("Deleted ${ids.size} item${if (ids.size == 1) "" else "s"} for good")
            }
        }
    }

    private fun fixViewer(gone: Set<String>) {
        val left = viewerList.filterNot { it.id in gone }
        if (left.isEmpty()) { screen = Screen.HOME; return }
        viewerList = left
        viewerIndex = viewerIndex.coerceAtMost(left.lastIndex)
    }

    fun openViewer(list: List<Item>, index: Int) {
        viewerList = list; viewerIndex = index; screen = Screen.VIEWER
    }

    fun openWith(item: Item) {
        io.launch {
            val f = Vault.openCopy(this@MainActivity, item)
            withContext(Dispatchers.Main) {
                if (f == null) { toast("Couldn't decrypt that file"); return@withContext }
                val uri = FileProvider.getUriForFile(this@MainActivity, "com.bitdroid.bitvault.files", f)
                val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    keepAlive = true
                    startActivity(Intent.createChooser(i, item.name))
                    toast("Opened copy is wiped when bitVault locks")
                } catch (e: ActivityNotFoundException) {
                    keepAlive = false; toast("No app can open this type")
                }
            }
        }
    }

    /** Coming back from an "Open with" app: start counting auto-lock again. */
    override fun onResume() {
        super.onResume()
        keepAlive = false
    }

    // ---------------------------------------------------------------- updates
    private fun maybeAutoUpdate() {
        if (!Vault.setting(this, "autoUpdate", true)) return
        val p = getSharedPreferences("settings", MODE_PRIVATE)
        if (System.currentTimeMillis() - p.getLong("lastCheck", 0L) < 6 * 3_600_000L) return
        p.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
        checkUpdate(false)
    }

    fun checkUpdate(manual: Boolean) {
        if (manual) toast("Checking…")
        io.launch {
            val r = runCatching {
                val conn = (URL("https://api.github.com/repos/cashhwocky/bitVault/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val j = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = j.optString("tag_name").removePrefix("v")
                var url = j.optString("html_url")
                j.optJSONArray("assets")?.let { a ->
                    for (i in 0 until a.length()) {
                        val o = a.getJSONObject(i)
                        if (o.optString("name").endsWith(".apk")) { url = o.optString("browser_download_url"); break }
                    }
                }
                tag to url
            }.getOrNull()
            withContext(Dispatchers.Main) {
                when {
                    r == null -> if (manual) toast("Couldn't reach GitHub")
                    newer(r.first, BuildConfig.VERSION_NAME) -> update = r
                    manual -> toast("You're on the newest bitVault (${BuildConfig.VERSION_NAME})")
                }
            }
        }
    }

    private fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}

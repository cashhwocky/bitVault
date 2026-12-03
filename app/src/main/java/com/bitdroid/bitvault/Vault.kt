package com.bitdroid.bitvault

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.SecretKey

enum class Kind { PHOTO, VIDEO, FILE }

data class Item(
    val id: String,
    val name: String,
    val mime: String,
    val kind: Kind,
    val size: Long,
    val taken: Long,
    val added: Long,
    val hasThumb: Boolean,
) {
    fun json() = JSONObject().put("id", id).put("name", name).put("mime", mime).put("kind", kind.name)
        .put("size", size).put("taken", taken).put("added", added).put("thumb", hasThumb)

    companion object {
        fun of(j: JSONObject) = Item(
            j.getString("id"), j.optString("name"), j.optString("mime", "application/octet-stream"),
            runCatching { Kind.valueOf(j.optString("kind")) }.getOrDefault(Kind.FILE),
            j.optLong("size"), j.optLong("taken"), j.optLong("added"), j.optBoolean("thumb"),
        )
    }
}

enum class LockType { PIN, PASSWORD }

/**
 * Everything bitVault keeps lives in the app's private storage, encrypted:
 *   files/vault/items/<id>.bv   the photo / video / file
 *   files/vault/thumbs/<id>.bv  a small preview
 *   files/vault/index.bv        the list of items (names, dates, types)
 * The master key is only in memory while unlocked.
 */
object Vault {
    private const val ITERS = 210_000
    @Volatile var key: SecretKey? = null
        private set
    val unlocked get() = key != null

    private fun prefs(c: Context) = c.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private fun dir(c: Context) = File(c.filesDir, "vault").apply { mkdirs() }
    private fun itemsDir(c: Context) = File(dir(c), "items").apply { mkdirs() }
    private fun thumbsDir(c: Context) = File(dir(c), "thumbs").apply { mkdirs() }
    fun itemFile(c: Context, id: String) = File(itemsDir(c), "$id.bv")
    private fun thumbFile(c: Context, id: String) = File(thumbsDir(c), "$id.bv")
    private fun indexFile(c: Context) = File(dir(c), "index.bv")
    fun openDir(c: Context) = File(c.cacheDir, "open").apply { mkdirs() }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    fun isSetUp(c: Context) = prefs(c).contains("pinWrap")
    fun lockType(c: Context) = if (prefs(c).getString("type", "PIN") == "PASSWORD") LockType.PASSWORD else LockType.PIN
    fun pinLength(c: Context) = prefs(c).getInt("pinLen", 0)
    fun bioOn(c: Context) = prefs(c).contains("bioWrap")

    // ---------------------------------------------------------------- setup / unlock

    fun setUp(c: Context, secret: String, type: LockType) {
        val master = Crypto.newMasterKey()
        writeSecret(c, master, secret, type)
        key = master
        saveIndex(c, emptyList())
    }

    private fun writeSecret(c: Context, master: SecretKey, secret: String, type: LockType) {
        val salt = Crypto.random(16)
        val kek = Crypto.derive(secret.toCharArray(), salt, ITERS)
        prefs(c).edit()
            .putString("salt", b64(salt)).putInt("iters", ITERS)
            .putString("pinWrap", b64(Crypto.seal(kek, master.encoded, "pin".toByteArray())))
            .putString("type", type.name).putInt("pinLen", if (type == LockType.PIN) secret.length else 0)
            .apply()
    }

    /** Slow on purpose (PBKDF2). Call off the main thread. */
    fun unlockWithSecret(c: Context, secret: String): Boolean {
        val p = prefs(c)
        val salt = unb64(p.getString("salt", null) ?: return false)
        val kek = Crypto.derive(secret.toCharArray(), salt, p.getInt("iters", ITERS))
        val raw = runCatching { Crypto.open(kek, unb64(p.getString("pinWrap", "")!!), "pin".toByteArray()) }.getOrNull()
            ?: return false
        key = Crypto.keyOf(raw)
        return true
    }

    fun changeSecret(c: Context, secret: String, type: LockType) {
        val k = key ?: return
        writeSecret(c, k, secret, type)
    }

    fun bioIv(c: Context): ByteArray? = prefs(c).getString("bioIv", null)?.let { unb64(it) }

    /** After BiometricPrompt approved an ENCRYPT cipher. */
    fun enableBio(c: Context, cipher: javax.crypto.Cipher) {
        val k = key ?: return
        val wrapped = cipher.doFinal(k.encoded)
        prefs(c).edit().putString("bioWrap", b64(wrapped)).putString("bioIv", b64(cipher.iv)).apply()
    }

    fun disableBio(c: Context) {
        prefs(c).edit().remove("bioWrap").remove("bioIv").apply()
        Crypto.deleteBioKey()
    }

    /** After BiometricPrompt approved a DECRYPT cipher. */
    fun unlockWithBio(c: Context, cipher: javax.crypto.Cipher): Boolean {
        val wrapped = unb64(prefs(c).getString("bioWrap", null) ?: return false)
        val raw = runCatching { cipher.doFinal(wrapped) }.getOrNull() ?: return false
        key = Crypto.keyOf(raw)
        return true
    }

    fun lock(c: Context) {
        key = null
        openDir(c).listFiles()?.forEach { it.delete() }
    }

    // ---------------------------------------------------------------- wrong-PIN lockout

    fun failCount(c: Context) = prefs(c).getInt("fails", 0)
    fun lockedUntil(c: Context) = prefs(c).getLong("lockedUntil", 0L)
    fun recordFail(c: Context) {
        val n = failCount(c) + 1
        val wait = if (n >= 5) 30_000L * (1L shl (n - 5).coerceAtMost(6)) else 0L
        prefs(c).edit().putInt("fails", n).putLong("lockedUntil", System.currentTimeMillis() + wait).apply()
    }
    fun clearFails(c: Context) = prefs(c).edit().putInt("fails", 0).putLong("lockedUntil", 0L).apply()

    // ---------------------------------------------------------------- settings

    fun setting(c: Context, name: String, def: Boolean) = prefs(c).getBoolean(name, def)
    fun setSetting(c: Context, name: String, v: Boolean) = prefs(c).edit().putBoolean(name, v).apply()
    fun autoLockSec(c: Context) = prefs(c).getInt("autoLock", 0)
    fun setAutoLockSec(c: Context, s: Int) = prefs(c).edit().putInt("autoLock", s).apply()

    // ---------------------------------------------------------------- index

    @Synchronized
    fun loadIndex(c: Context): List<Item> {
        val k = key ?: return emptyList()
        val f = indexFile(c)
        if (!f.exists()) return emptyList()
        val arr = JSONArray(String(Crypto.decryptBytes(k, f)))
        return (0 until arr.length()).map { Item.of(arr.getJSONObject(it)) }
    }

    @Synchronized
    fun saveIndex(c: Context, items: List<Item>) {
        val k = key ?: return
        val arr = JSONArray().apply { items.forEach { put(it.json()) } }
        val tmp = File(dir(c), "index.tmp")
        Crypto.encryptBytes(k, arr.toString().toByteArray(), tmp)
        tmp.renameTo(indexFile(c))
    }

    // ---------------------------------------------------------------- import

    class Source(val uri: Uri, val name: String, val mime: String, val size: Long, val taken: Long, val fromMediaStore: Boolean)

    fun describe(c: Context, uri: Uri): Source {
        var name = "file"; var size = -1L; var taken = 0L
        val mime = c.contentResolver.getType(uri) ?: "application/octet-stream"
        val ms = uri.authority == MediaStore.AUTHORITY
        val cols = if (ms) arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, MediaStore.MediaColumns.DATE_TAKEN)
        else arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        runCatching {
            c.contentResolver.query(uri, cols, null, null, null)?.use { cur ->
                if (cur.moveToFirst()) {
                    cur.getString(0)?.let { name = it }
                    if (!cur.isNull(1)) size = cur.getLong(1)
                    if (ms && !cur.isNull(2)) taken = cur.getLong(2)
                }
            }
        }
        return Source(uri, name, mime, size, taken, ms)
    }

    fun kindOf(mime: String) = when {
        mime.startsWith("image/") -> Kind.PHOTO
        mime.startsWith("video/") -> Kind.VIDEO
        else -> Kind.FILE
    }

    /**
     * Encrypts one item into the vault and checks it reads back. The original is NOT touched here.
     * Returns the new item, or null if it failed (nothing is left behind on failure).
     */
    fun importOne(c: Context, src: Source, onBytes: (Long) -> Unit): Item? {
        val k = key ?: return null
        val id = b64(Crypto.random(12)).replace('/', '_').replace('+', '-')
        val out = itemFile(c, id)
        val thumb = thumbFile(c, id)
        return try {
            val written = c.contentResolver.openInputStream(src.uri)!!.use { input ->
                out.outputStream().buffered(1 shl 16).use { Crypto.encryptStream(k, input, it, onBytes) }
            }
            if (src.size >= 0 && written != src.size) error("size mismatch")
            Crypto.Reader(k, out).use { it.verifyAll() }
            val kind = kindOf(src.mime)
            val hasThumb = makeThumb(c, k, src.uri, kind, thumb)
            Item(id, src.name, src.mime, kind, written, if (src.taken > 0) src.taken else System.currentTimeMillis(), System.currentTimeMillis(), hasThumb)
        } catch (t: Throwable) {
            out.delete(); thumb.delete()
            null
        }
    }

    private fun makeThumb(c: Context, k: SecretKey, uri: Uri, kind: Kind, dest: File): Boolean {
        if (kind == Kind.FILE) return false
        return runCatching {
        val bmp = c.contentResolver.loadThumbnail(uri, Size(420, 420), null)
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 86, bos)
        bmp.recycle()
        Crypto.encryptBytes(k, bos.toByteArray(), dest)
        true
        }.getOrDefault(false)
    }

    fun thumb(c: Context, item: Item): ByteArray? {
        val k = key ?: return null
        if (!item.hasThumb) return null
        return runCatching { Crypto.decryptBytes(k, thumbFile(c, item.id)) }.getOrNull()
    }

    fun bytes(c: Context, item: Item): ByteArray? {
        val k = key ?: return null
        return runCatching { Crypto.decryptBytes(k, itemFile(c, item.id)) }.getOrNull()
    }

    fun reader(c: Context, item: Item): Crypto.Reader? {
        val k = key ?: return null
        return runCatching { Crypto.Reader(k, itemFile(c, item.id)) }.getOrNull()
    }

    /** Decrypts to a temp file (wiped when the vault locks) so another app can open it. */
    fun openCopy(c: Context, item: Item): File? {
        val k = key ?: return null
        val f = File(openDir(c), item.name.replace('/', '_'))
        return runCatching {
            f.outputStream().buffered().use { Crypto.decryptTo(k, itemFile(c, item.id), it) }
            f
        }.getOrNull()
    }

    // ---------------------------------------------------------------- restore / delete

    /** Puts the item back in the gallery (or Downloads for files). Does not remove it from the vault. */
    fun restore(c: Context, item: Item): Boolean {
        val k = key ?: return false
        val (collection, folder) = when (item.kind) {
            Kind.PHOTO -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_PICTURES}/bitVault"
            Kind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_MOVIES}/bitVault"
            Kind.FILE -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_DOWNLOADS}/bitVault"
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (item.kind != Kind.FILE) put(MediaStore.MediaColumns.DATE_TAKEN, item.taken)
        }
        val cr = c.contentResolver
        val uri = runCatching { cr.insert(collection, values) }.getOrNull() ?: return false
        return try {
            cr.openOutputStream(uri)!!.use { Crypto.decryptTo(k, itemFile(c, item.id), it) }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        } catch (t: Throwable) {
            runCatching { cr.delete(uri, null, null) }
            false
        }
    }

    fun remove(c: Context, ids: Set<String>) {
        val left = loadIndex(c).filterNot { it.id in ids }
        saveIndex(c, left)
        ids.forEach { itemFile(c, it).delete(); thumbFile(c, it).delete() }
    }

    fun add(c: Context, items: List<Item>) {
        if (items.isEmpty()) return
        saveIndex(c, loadIndex(c) + items)
    }

    /** Wipes the whole vault and its keys. */
    fun erase(c: Context) {
        key = null
        dir(c).deleteRecursively()
        openDir(c).deleteRecursively()
        prefs(c).edit().clear().apply()
        Crypto.deleteBioKey()
    }

    // ---------------------------------------------------------------- gallery (for the picker)

    class GalleryItem(val uri: Uri, val isVideo: Boolean, val duration: Long, val taken: Long)

    fun gallery(c: Context): List<GalleryItem> {
        val out = mutableListOf<GalleryItem>()
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val proj = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED,
        )
        val sel = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        runCatching {
            c.contentResolver.query(uri, proj, sel, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    val video = cur.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val taken = if (!cur.isNull(3)) cur.getLong(3) else cur.getLong(4) * 1000
                    out += GalleryItem(ContentUris.withAppendedId(base, id), video, cur.getLong(2), taken)
                }
            }
        }
        return out
    }
}

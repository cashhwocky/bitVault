package com.bitdroid.bitvault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * bitVault crypto.
 *
 * One random 256-bit master key encrypts everything. The master key itself is only ever stored
 * wrapped (encrypted):
 *   - by a key derived from your PIN/password (PBKDF2-HMAC-SHA256), always, so you can never be
 *     locked out by a new fingerprint or a broken sensor, and
 *   - optionally by an Android Keystore key that only opens after a strong biometric
 *     (fingerprint / Class 3 face). That key never leaves the phone's secure hardware.
 *
 * Files are AES-256-GCM in 256 KiB chunks, so huge videos stream (seekable) without ever being
 * fully decrypted in memory or on disk. Each chunk is authenticated, carries its index and a
 * "last chunk" flag, so chunks can't be swapped, reordered or cut off without detection.
 */
object Crypto {
    private val rng = SecureRandom()
    const val CHUNK = 256 * 1024
    private const val TAG = 16
    private val MAGIC = byteArrayOf('B'.code.toByte(), 'V'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte(), 1)
    const val HEADER = 5 + 8 // magic + 8-byte random nonce prefix

    fun random(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
    fun newMasterKey(): SecretKey = SecretKeySpec(random(32), "AES")
    fun keyOf(raw: ByteArray): SecretKey = SecretKeySpec(raw, "AES")

    // ---------------------------------------------------------------- PIN / password wrapping

    fun derive(secret: CharArray, salt: ByteArray, iters: Int): SecretKey {
        val spec = PBEKeySpec(secret, salt, iters, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    /** iv(12) + ciphertext */
    fun seal(key: SecretKey, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        if (aad != null) c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    /** Throws if the key is wrong or the data was tampered with. */
    fun open(key: SecretKey, sealed: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(sealed, 12, sealed.size - 12)
    }

    // ---------------------------------------------------------------- biometric Keystore key

    private const val BIO_ALIAS = "bitvault_bio_v1"

    fun bioKey(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(BIO_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val b = KeyGenParameterSpec.Builder(BIO_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
        gen.init(b.build())
        return gen.generateKey()
    }

    fun deleteBioKey() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(BIO_ALIAS) }
    }

    /** Cipher to hand to BiometricPrompt. Encrypt: fresh key. Decrypt: needs the stored IV. */
    fun bioCipher(encrypt: Boolean, iv: ByteArray?): Cipher {
        val key = bioKey(create = encrypt) ?: error("no biometric key")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (encrypt) c.init(Cipher.ENCRYPT_MODE, key) else c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return c
    }

    // ---------------------------------------------------------------- chunked file format

    private fun nonce(prefix: ByteArray, index: Int) = ByteArray(12).also {
        System.arraycopy(prefix, 0, it, 0, 8)
        it[8] = (index ushr 24).toByte(); it[9] = (index ushr 16).toByte()
        it[10] = (index ushr 8).toByte(); it[11] = index.toByte()
    }

    private fun aad(index: Int, last: Boolean) = byteArrayOf(
        (index ushr 24).toByte(), (index ushr 16).toByte(), (index ushr 8).toByte(), index.toByte(),
        if (last) 1 else 0,
    )

    private fun readFull(input: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    /** Encrypts [input] into [out]. Returns the number of plaintext bytes. */
    fun encryptStream(key: SecretKey, input: InputStream, out: OutputStream, onProgress: (Long) -> Unit = {}): Long {
        val prefix = random(8)
        out.write(MAGIC); out.write(prefix)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        var cur = ByteArray(CHUNK)
        var next = ByteArray(CHUNK)
        var curLen = readFull(input, cur)
        var index = 0
        var total = 0L
        while (true) {
            val nextLen = if (curLen == CHUNK) readFull(input, next) else 0
            val last = nextLen == 0
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce(prefix, index)))
            c.updateAAD(aad(index, last))
            out.write(c.doFinal(cur, 0, curLen))
            total += curLen
            onProgress(total)
            if (last) break
            val t = cur; cur = next; next = t
            curLen = nextLen
            index++
        }
        out.flush()
        return total
    }

    fun encryptBytes(key: SecretKey, data: ByteArray, file: File) {
        file.outputStream().buffered().use { encryptStream(key, data.inputStream(), it) }
    }

    fun decryptBytes(key: SecretKey, file: File): ByteArray =
        Reader(key, file).use { r ->
            val out = ByteArray(r.size.toInt())
            var pos = 0
            while (pos < out.size) {
                val n = r.readAt(pos.toLong(), out, pos, out.size - pos)
                if (n <= 0) break
                pos += n
            }
            out
        }

    fun decryptTo(key: SecretKey, file: File, out: OutputStream) {
        Reader(key, file).use { r ->
            val buf = ByteArray(CHUNK)
            var pos = 0L
            while (pos < r.size) {
                val n = r.readAt(pos, buf, 0, buf.size)
                if (n <= 0) break
                out.write(buf, 0, n)
                pos += n
            }
        }
        out.flush()
    }

    /** Random-access reader over an encrypted file (used for video playback and full reads). */
    class Reader(private val key: SecretKey, file: File) : AutoCloseable {
        private val raf = RandomAccessFile(file, "r")
        private val prefix = ByteArray(8)
        private val chunks: Int
        val size: Long
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        private var cachedIndex = -1
        private var cached = ByteArray(0)

        init {
            val magic = ByteArray(5)
            raf.seek(0); raf.readFully(magic); raf.readFully(prefix)
            require(magic.contentEquals(MAGIC)) { "not a bitVault file" }
            val body = raf.length() - HEADER
            chunks = ((body + CHUNK + TAG - 1) / (CHUNK + TAG)).toInt().coerceAtLeast(1)
            size = body - chunks.toLong() * TAG
            require(size >= 0) { "truncated" }
        }

        private fun chunk(i: Int): ByteArray {
            if (i == cachedIndex) return cached
            val start = HEADER + i.toLong() * (CHUNK + TAG)
            val len = minOf((CHUNK + TAG).toLong(), raf.length() - start).toInt()
            val enc = ByteArray(len)
            raf.seek(start); raf.readFully(enc)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce(prefix, i)))
            cipher.updateAAD(aad(i, i == chunks - 1))
            cached = cipher.doFinal(enc)
            cachedIndex = i
            return cached
        }

        @Synchronized
        fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= size) return -1
            var pos = position
            var off = offset
            var left = minOf(length.toLong(), size - position).toInt()
            var done = 0
            while (left > 0) {
                val i = (pos / CHUNK).toInt()
                val inChunk = (pos % CHUNK).toInt()
                val c = chunk(i)
                val n = minOf(left, c.size - inChunk)
                if (n <= 0) break
                System.arraycopy(c, inChunk, buffer, off, n)
                pos += n; off += n; left -= n; done += n
            }
            return done
        }

        /** Decrypts every chunk once; throws if anything is damaged. */
        fun verifyAll() { for (i in 0 until chunks) chunk(i) }

        override fun close() { runCatching { raf.close() } }
    }
}

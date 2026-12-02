package com.secura.unitcalc.crypto

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-platform .secura v2 & legacy v1 cryptographic codec.
 * Byte-for-byte compatible with Secura Web PWA (`web/src/crypto/securaFormat.js`).
 */
object SecuraCipher {
    val SEC2_MAGIC = byteArrayOf(0x53, 0x45, 0x43, 0x32) // "SEC2"
    val SECK_MAGIC = byteArrayOf(0x53, 0x45, 0x43, 0x4B) // "SECK" (session-key fast vault container)
    const val SEC2_VERSION: Byte = 2
    const val KDF_NONE: Byte = 0
    const val KDF_PBKDF2_SHA256: Byte = 1
    const val CIPHER_AES_256_GCM_CHUNKED: Byte = 1
    const val DEFAULT_V2_ITERATIONS = 310_000
    const val DEFAULT_V1_ITERATIONS = 100_000
    const val PIN_KDF_ITERATIONS = 150_000
    const val DEFAULT_CHUNK_SIZE = 262_144 // 256 KiB
    const val PREFIX_BYTES = 44
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val GCM_TAG_BYTES = 16

    private val rng = SecureRandom()

    data class ContainerMeta(
        val name: String,
        val mime: String,
        val kind: String,
        val size: Long,
        val createdAt: String,
        val noteTitle: String = ""
    )

    data class DecryptedResult(
        val format: String,
        val meta: ContainerMeta,
        val data: ByteArray,
        val iterations: Int,
        val chunkCount: Int
    )

    data class PinVerifier(
        val saltHex: String,
        val hashHex: String,
        val iterations: Int = PIN_KDF_ITERATIONS
    )

    data class StreamingEncryptResult(
        val totalBytes: Long,
        val chunkCount: Int,
        val sha256Hex: String
    )

    data class StrengthAssessment(
        val tier: Int,
        val label: String,
        val bits: Int,
        val estimate: String
    )

    /**
     * Constant-memory, O(1)-seekable chunked AEAD container reader for SEC2 & SECK files.
     * Each plaintext chunk is fixed-size (except final chunk), so chunk K sits at a deterministic
     * file offset — enabling zero-temp-file Media3 video/audio streaming & scrubbing.
     */
    class ChunkedFileHandle(
        file: File,
        private val key: SecretKeySpec,
        private val prefix: ByteArray,
        private val chunkSize: Int,
        private val baseNonce: ByteArray,
        private val dataStartOffset: Long,
        val meta: ContainerMeta
    ) : AutoCloseable {
        private val raf = RandomAccessFile(file, "r")
        private val frameStride = 5L + chunkSize.toLong() + GCM_TAG_BYTES.toLong()
        private val lruCache = object : LinkedHashMap<Int, ByteArray>(6, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?): Boolean = size > 4
        }

        val totalSize: Long by lazy {
            if (meta.size > 0L) return@lazy meta.size
            val payloadLen = raf.length() - dataStartOffset
            if (payloadLen <= 5L + GCM_TAG_BYTES) return@lazy 0L
            val fullChunks = (payloadLen - 1L) / frameStride
            val lastOffset = dataStartOffset + fullChunks * frameStride
            synchronized(this) {
                raf.seek(lastOffset)
                val lastLen = raf.readInt()
                val lastPlain = (lastLen - GCM_TAG_BYTES).coerceAtLeast(0)
                fullChunks * chunkSize.toLong() + lastPlain.toLong()
            }
        }

        fun asPlainInputStream(): InputStream = object : InputStream() {
            private var pos = 0L
            private val oneByte = ByteArray(1)

            override fun read(): Int {
                val n = read(oneByte, 0, 1)
                return if (n <= 0) -1 else oneByte[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = readAt(pos, b, off, len)
                if (n > 0) pos += n
                return n
            }

            override fun close() {
                this@ChunkedFileHandle.close()
            }
        }

        @Synchronized
        fun readChunk(chunkIndex: Int): ByteArray? {
            lruCache[chunkIndex]?.let { return it }
            val offset = dataStartOffset + (chunkIndex - 1L) * frameStride
            if (offset < dataStartOffset || offset + 5 > raf.length()) return null
            raf.seek(offset)
            val header = ByteArray(5)
            raf.readFully(header)
            val cipherLen = ByteBuffer.wrap(header, 0, 4).order(ByteOrder.BIG_ENDIAN).int
            val isFinal = header[4].toInt() == 1
            if (cipherLen < GCM_TAG_BYTES || offset + 5 + cipherLen > raf.length()) return null
            val cipherChunk = ByteArray(cipherLen)
            raf.readFully(cipherChunk)
            val plain = gcmDecrypt(
                key = key,
                iv = deriveChunkNonce(baseNonce, chunkIndex),
                aad = buildAad(prefix, chunkIndex, isFinal),
                cipherBytes = cipherChunk
            )
            lruCache[chunkIndex] = plain
            return plain
        }

        @Synchronized
        fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= totalSize || length <= 0) return -1
            var remaining = minOf(length.toLong(), totalSize - position).toInt()
            var pos = position
            var dstOff = offset
            var totalRead = 0
            while (remaining > 0) {
                val chunkIdx = (pos / chunkSize).toInt() + 1
                val inChunkOff = (pos % chunkSize).toInt()
                val chunk = readChunk(chunkIdx) ?: break
                if (inChunkOff >= chunk.size) break
                val toCopy = minOf(remaining, chunk.size - inChunkOff)
                System.arraycopy(chunk, inChunkOff, buffer, dstOff, toCopy)
                pos += toCopy
                dstOff += toCopy
                remaining -= toCopy
                totalRead += toCopy
            }
            return if (totalRead == 0) -1 else totalRead
        }

        fun copyDecryptedToStream(output: OutputStream) {
            var chunkIdx = 1
            while (true) {
                val chunk = readChunk(chunkIdx) ?: break
                output.write(chunk)
                if (chunk.size < chunkSize) break
                chunkIdx++
            }
        }

        fun readAllBytes(): ByteArray {
            val out = ByteArrayOutputStream(meta.size.coerceIn(0, 64 * 1024 * 1024).toInt())
            copyDecryptedToStream(out)
            return out.toByteArray()
        }

        override fun close() {
            lruCache.clear()
            raf.close()
        }
    }

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { rng.nextBytes(it) }

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun deriveAesKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val raw = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        val nonce = baseNonce.copyOf()
        nonce[8] = (nonce[8].toInt() xor ((chunkIndex ushr 24) and 0xff)).toByte()
        nonce[9] = (nonce[9].toInt() xor ((chunkIndex ushr 16) and 0xff)).toByte()
        nonce[10] = (nonce[10].toInt() xor ((chunkIndex ushr 8) and 0xff)).toByte()
        nonce[11] = (nonce[11].toInt() xor (chunkIndex and 0xff)).toByte()
        return nonce
    }

    private fun buildAad(prefix: ByteArray, chunkIndex: Int, isFinal: Boolean): ByteArray {
        val buf = ByteBuffer.allocate(PREFIX_BYTES + 5).order(ByteOrder.BIG_ENDIAN)
        buf.put(prefix)
        buf.putInt(chunkIndex)
        buf.put(if (isFinal) 1.toByte() else 0.toByte())
        return buf.array()
    }

    fun buildPrefix(iterations: Int, chunkSize: Int, salt: ByteArray, baseNonce: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(PREFIX_BYTES).order(ByteOrder.BIG_ENDIAN)
        buf.put(SEC2_MAGIC)
        buf.put(SEC2_VERSION)
        buf.put(KDF_PBKDF2_SHA256)
        buf.put(CIPHER_AES_256_GCM_CHUNKED)
        buf.put(1.toByte()) // flags: encrypted metadata present
        buf.putInt(iterations)
        buf.putInt(chunkSize)
        buf.put(salt)
        buf.put(baseNonce)
        return buf.array()
    }

    fun buildSeckPrefix(chunkSize: Int, docSalt: ByteArray, baseNonce: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(PREFIX_BYTES).order(ByteOrder.BIG_ENDIAN)
        buf.put(SECK_MAGIC)
        buf.put(SEC2_VERSION)
        buf.put(KDF_NONE)
        buf.put(CIPHER_AES_256_GCM_CHUNKED)
        buf.put(1.toByte())
        buf.putInt(0)
        buf.putInt(chunkSize)
        buf.put(docSalt)
        buf.put(baseNonce)
        return buf.array()
    }

    fun isSec2HeaderValid(head: ByteArray): Boolean {
        if (head.size < PREFIX_BYTES + 4) return false
        for (i in 0 until 4) {
            if (head[i] != SEC2_MAGIC[i]) return false
        }
        val buf = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
        val version = head[4]
        val kdf = head[5]
        val cipher = head[6]
        val iterations = buf.getInt(8)
        val chunkSize = buf.getInt(12)
        return version == SEC2_VERSION &&
            kdf == KDF_PBKDF2_SHA256 &&
            cipher == CIPHER_AES_256_GCM_CHUNKED &&
            iterations >= 10_000 &&
            chunkSize in 1024..(16 * 1024 * 1024)
    }

    fun isSeckHeaderValid(head: ByteArray): Boolean {
        if (head.size < PREFIX_BYTES + 4) return false
        for (i in 0 until 4) {
            if (head[i] != SECK_MAGIC[i]) return false
        }
        val buf = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
        return head[4] == SEC2_VERSION &&
            head[5] == KDF_NONE &&
            head[6] == CIPHER_AES_256_GCM_CHUNKED &&
            buf.getInt(12) in 1024..(16 * 1024 * 1024)
    }

    fun sealWithAesKey(key: SecretKeySpec, plain: ByteArray): ByteArray {
        val iv = randomBytes(NONCE_BYTES)
        val enc = gcmEncrypt(key, iv, null, plain)
        return iv + enc
    }

    fun unsealWithAesKey(key: SecretKeySpec, blob: ByteArray): ByteArray {
        require(blob.size > NONCE_BYTES + GCM_TAG_BYTES) { "Invalid sealed block" }
        val iv = blob.copyOfRange(0, NONCE_BYTES)
        val enc = blob.copyOfRange(NONCE_BYTES, blob.size)
        return gcmDecrypt(key, iv, null, enc)
    }

    /**
     * Streams arbitrary plaintext directly into an authenticated chunked container using an
     * already-derived session AES-256 SecretKeySpec (zero PBKDF2 delay, constant ~1 MB RAM).
     */
    fun encryptStreamWithKey(
        plainInput: InputStream,
        output: OutputStream,
        key: SecretKeySpec,
        meta: ContainerMeta,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): StreamingEncryptResult {
        val docSalt = randomBytes(SALT_BYTES)
        val baseNonce = randomBytes(NONCE_BYTES)
        val prefix = buildSeckPrefix(chunkSize, docSalt, baseNonce)
        return writeAuthenticatedChunkStream(plainInput, output, key, prefix, baseNonce, meta, chunkSize)
    }

    fun openChunkedHandle(
        file: File,
        sessionKey: SecretKeySpec,
        fallbackPassword: String? = null
    ): ChunkedFileHandle {
        val head = ByteArray(PREFIX_BYTES + 4)
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < PREFIX_BYTES + 4 + GCM_TAG_BYTES) {
                throw IllegalArgumentException("Container file too small")
            }
            raf.readFully(head)
        }
        val prefix = head.copyOfRange(0, PREFIX_BYTES)
        val view = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
        val iterations = view.getInt(8)
        val chunkSize = view.getInt(12)
        val salt = prefix.copyOfRange(16, 32)
        val baseNonce = prefix.copyOfRange(32, 44)
        val metaLen = view.getInt(PREFIX_BYTES)
        if (metaLen < GCM_TAG_BYTES || PREFIX_BYTES + 4L + metaLen > file.length()) {
            throw IllegalArgumentException("Corrupted chunked container header")
        }

        val effectiveKey = when {
            isSeckHeaderValid(head) -> sessionKey
            isSec2HeaderValid(head) -> {
                val pass = fallbackPassword ?: throw SecurityException("Password required for SEC2 container")
                deriveAesKey(pass.toCharArray(), salt, iterations)
            }
            else -> throw IllegalArgumentException("Unsupported chunked container format")
        }

        val metaCipher = ByteArray(metaLen)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek((PREFIX_BYTES + 4).toLong())
            raf.readFully(metaCipher)
        }
        val metaPlain = try {
            gcmDecrypt(
                key = effectiveKey,
                iv = deriveChunkNonce(baseNonce, 0),
                aad = buildAad(prefix, 0, true),
                cipherBytes = metaCipher
            )
        } catch (e: Exception) {
            throw SecurityException("Access denied: container header integrity check failed", e)
        }
        val metaMap = parseSimpleJsonObject(String(metaPlain, StandardCharsets.UTF_8))
        val name = metaMap["name"]?.takeIf { it.isNotEmpty() } ?: file.nameWithoutExtension
        val mime = metaMap["mime"]?.takeIf { it.isNotEmpty() } ?: "application/octet-stream"
        val kind = metaMap["kind"]?.takeIf { it.isNotEmpty() } ?: inferKind(mime, name)
        val meta = ContainerMeta(
            name = name,
            mime = mime,
            kind = kind,
            size = metaMap["size"]?.toLongOrNull() ?: 0L,
            createdAt = metaMap["createdAt"] ?: "",
            noteTitle = metaMap["noteTitle"] ?: ""
        )
        return ChunkedFileHandle(
            file = file,
            key = effectiveKey,
            prefix = prefix,
            chunkSize = chunkSize,
            baseNonce = baseNonce,
            dataStartOffset = (PREFIX_BYTES + 4 + metaLen).toLong(),
            meta = meta
        )
    }

    fun decryptFileMeta(
        file: File,
        sessionKey: SecretKeySpec,
        fallbackPassword: String? = null
    ): ContainerMeta {
        openChunkedHandle(file, sessionKey, fallbackPassword).use { return it.meta }
    }

    fun encryptToSecuraV2(
        plainInput: InputStream,
        output: OutputStream,
        password: String,
        meta: ContainerMeta,
        iterations: Int = DEFAULT_V2_ITERATIONS,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): Int {
        val salt = randomBytes(SALT_BYTES)
        val baseNonce = randomBytes(NONCE_BYTES)
        val prefix = buildPrefix(iterations, chunkSize, salt, baseNonce)
        val key = deriveAesKey(password.toCharArray(), salt, iterations)
        return writeAuthenticatedChunkStream(plainInput, output, key, prefix, baseNonce, meta, chunkSize).chunkCount
    }

    private fun writeAuthenticatedChunkStream(
        plainInput: InputStream,
        output: OutputStream,
        key: SecretKeySpec,
        prefix: ByteArray,
        baseNonce: ByteArray,
        meta: ContainerMeta,
        chunkSize: Int
    ): StreamingEncryptResult {
        val metaJson = encodeMetadataJson(meta).toByteArray(StandardCharsets.UTF_8)

        val metaCipher = gcmEncrypt(
            key = key,
            iv = deriveChunkNonce(baseNonce, 0),
            aad = buildAad(prefix, 0, true),
            plain = metaJson
        )

        val headerBuf = ByteBuffer.allocate(PREFIX_BYTES + 4).order(ByteOrder.BIG_ENDIAN)
        headerBuf.put(prefix)
        headerBuf.putInt(metaCipher.size)
        output.write(headerBuf.array())
        output.write(metaCipher)

        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(chunkSize)
        var chunkIndex = 1
        var currentLen = readFullyUpTo(plainInput, buffer)
        var totalBytes = 0L

        if (currentLen == 0) {
            val emptyCipher = gcmEncrypt(
                key = key,
                iv = deriveChunkNonce(baseNonce, chunkIndex),
                aad = buildAad(prefix, chunkIndex, true),
                plain = ByteArray(0)
            )
            writeChunkFrame(output, emptyCipher, true)
            return StreamingEncryptResult(0L, 1, digest.digest().joinToString("") { "%02x".format(it) })
        }

        val nextBuffer = ByteArray(chunkSize)
        while (currentLen > 0) {
            digest.update(buffer, 0, currentLen)
            totalBytes += currentLen
            val nextLen = readFullyUpTo(plainInput, nextBuffer)
            val isFinal = nextLen == 0
            val plainSlice = if (currentLen == buffer.size) buffer else buffer.copyOf(currentLen)
            val cipherChunk = gcmEncrypt(
                key = key,
                iv = deriveChunkNonce(baseNonce, chunkIndex),
                aad = buildAad(prefix, chunkIndex, isFinal),
                plain = plainSlice
            )
            writeChunkFrame(output, cipherChunk, isFinal)
            if (isFinal) break
            System.arraycopy(nextBuffer, 0, buffer, 0, nextLen)
            currentLen = nextLen
            chunkIndex++
        }
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        return StreamingEncryptResult(totalBytes, chunkIndex, shaHex)
    }

    fun encryptBytesToSecuraV2(
        plain: ByteArray,
        password: String,
        meta: ContainerMeta,
        iterations: Int = DEFAULT_V2_ITERATIONS,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        plain.inputStream().use { input ->
            encryptToSecuraV2(input, baos, password, meta, iterations, chunkSize)
        }
        return baos.toByteArray()
    }

    fun decryptSecuraContainer(
        containerBytes: ByteArray,
        password: String,
        fallbackName: String = "restored.bin"
    ): DecryptedResult {
        if (containerBytes.size < SALT_BYTES + NONCE_BYTES + GCM_TAG_BYTES) {
            throw IllegalArgumentException("Invalid secure container: file too small.")
        }

        if (isSec2HeaderValid(containerBytes)) {
            val prefix = containerBytes.copyOfRange(0, PREFIX_BYTES)
            val headerView = ByteBuffer.wrap(containerBytes).order(ByteOrder.BIG_ENDIAN)
            val iterations = headerView.getInt(8)
            val salt = prefix.copyOfRange(16, 32)
            val baseNonce = prefix.copyOfRange(32, 44)
            val metaLen = headerView.getInt(PREFIX_BYTES)

            if (metaLen < GCM_TAG_BYTES || PREFIX_BYTES + 4 + metaLen > containerBytes.size) {
                throw IllegalArgumentException("Corrupted .secura v2 metadata header.")
            }

            val key = deriveAesKey(password.toCharArray(), salt, iterations)
            val metaOffset = PREFIX_BYTES + 4
            val metaCipher = containerBytes.copyOfRange(metaOffset, metaOffset + metaLen)
            val metaPlain = try {
                gcmDecrypt(
                    key = key,
                    iv = deriveChunkNonce(baseNonce, 0),
                    aad = buildAad(prefix, 0, true),
                    cipherBytes = metaCipher
                )
            } catch (e: Exception) {
                throw SecurityException("Access denied: invalid password or tampered container.", e)
            }

            val metaMap = parseSimpleJsonObject(String(metaPlain, StandardCharsets.UTF_8))
            val name = metaMap["name"]?.takeIf { it.isNotEmpty() } ?: fallbackName.removeSuffix(".secura")
            val mime = metaMap["mime"]?.takeIf { it.isNotEmpty() } ?: "application/octet-stream"
            val kind = metaMap["kind"]?.takeIf { it.isNotEmpty() } ?: inferKind(mime, name)
            val createdAt = metaMap["createdAt"] ?: ""
            val noteTitle = metaMap["noteTitle"] ?: ""

            val out = ByteArrayOutputStream()
            var cursor = metaOffset + metaLen
            var chunkIndex = 1
            var sawFinal = false

            while (cursor < containerBytes.size) {
                if (cursor + 5 > containerBytes.size) {
                    throw SecurityException("Truncated .secura chunk frame.")
                }
                val frameBuf = ByteBuffer.wrap(containerBytes, cursor, 5).order(ByteOrder.BIG_ENDIAN)
                val cipherLen = frameBuf.getInt()
                val isFinal = containerBytes[cursor + 4].toInt() == 1
                cursor += 5

                if (cipherLen < GCM_TAG_BYTES || cursor + cipherLen > containerBytes.size) {
                    throw SecurityException("Corrupted .secura chunk payload.")
                }
                val cipherChunk = containerBytes.copyOfRange(cursor, cursor + cipherLen)
                cursor += cipherLen

                val plainChunk = try {
                    gcmDecrypt(
                        key = key,
                        iv = deriveChunkNonce(baseNonce, chunkIndex),
                        aad = buildAad(prefix, chunkIndex, isFinal),
                        cipherBytes = cipherChunk
                    )
                } catch (e: Exception) {
                    throw SecurityException("Integrity error: chunk authentication failed.", e)
                }
                out.write(plainChunk)

                if (isFinal) {
                    sawFinal = true
                    break
                }
                chunkIndex++
            }

            if (!sawFinal || cursor != containerBytes.size) {
                throw SecurityException("Container integrity error: stream truncated or trailing bytes present.")
            }

            val restoredBytes = out.toByteArray()
            return DecryptedResult(
                format = "SEC2",
                meta = ContainerMeta(
                    name = name,
                    mime = mime,
                    kind = kind,
                    size = restoredBytes.size.toLong(),
                    createdAt = createdAt,
                    noteTitle = noteTitle
                ),
                data = restoredBytes,
                iterations = iterations,
                chunkCount = chunkIndex
            )
        }

        // Legacy v1 fallback: [16B salt][12B iv][ciphertext]
        val salt = containerBytes.copyOfRange(0, SALT_BYTES)
        val iv = containerBytes.copyOfRange(SALT_BYTES, SALT_BYTES + NONCE_BYTES)
        val cipherBytes = containerBytes.copyOfRange(SALT_BYTES + NONCE_BYTES, containerBytes.size)
        val key = deriveAesKey(password.toCharArray(), salt, DEFAULT_V1_ITERATIONS)
        val plain = try {
            gcmDecrypt(key, iv, null, cipherBytes)
        } catch (e: Exception) {
            throw SecurityException("Access denied: invalid password or corrupted legacy container.", e)
        }
        val restoredName = fallbackName.removeSuffix(".secura").ifBlank { "restored.bin" }
        val isLegacyNote = fallbackName.startsWith("SecuraNote_", ignoreCase = true) ||
            fallbackName.contains("note_", ignoreCase = true)
        return DecryptedResult(
            format = "LEGACY_V1",
            meta = ContainerMeta(
                name = if (isLegacyNote && !restoredName.endsWith(".txt")) "$restoredName.txt" else restoredName,
                mime = if (isLegacyNote) "text/plain" else "application/octet-stream",
                kind = if (isLegacyNote) "note" else inferKind("", restoredName),
                size = plain.size.toLong(),
                createdAt = "",
                noteTitle = if (isLegacyNote) restoredName else ""
            ),
            data = plain,
            iterations = DEFAULT_V1_ITERATIONS,
            chunkCount = 1
        )
    }

    private fun gcmEncrypt(key: SecretKeySpec, iv: ByteArray, aad: ByteArray?, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(plain)
    }

    private fun gcmDecrypt(key: SecretKeySpec, iv: ByteArray, aad: ByteArray?, cipherBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(cipherBytes)
    }

    private fun writeChunkFrame(output: OutputStream, cipherChunk: ByteArray, isFinal: Boolean) {
        val frame = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
        frame.putInt(cipherChunk.size)
        frame.put(if (isFinal) 1.toByte() else 0.toByte())
        output.write(frame.array())
        output.write(cipherChunk)
    }

    private fun readFullyUpTo(input: InputStream, dst: ByteArray): Int {
        var total = 0
        while (total < dst.size) {
            val n = input.read(dst, total, dst.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    fun createPinVerifier(pin: String): PinVerifier {
        val salt = randomBytes(SALT_BYTES)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(pin.toCharArray(), salt, PIN_KDF_ITERATIONS, 256)
        val hash = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return PinVerifier(
            saltHex = salt.joinToString("") { "%02x".format(it) },
            hashHex = hash.joinToString("") { "%02x".format(it) },
            iterations = PIN_KDF_ITERATIONS
        )
    }

    fun verifyPin(candidate: String, verifier: PinVerifier?): Boolean {
        if (verifier == null) return false
        val salt = hexToBytes(verifier.saltHex)
        val expected = hexToBytes(verifier.hashHex)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(candidate.toCharArray(), salt, verifier.iterations, 256)
        val actual = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return MessageDigest.isEqual(actual, expected)
    }

    fun evaluatePasswordStrength(password: String): StrengthAssessment {
        if (password.isEmpty()) return StrengthAssessment(0, "Empty", 0, "Instant")
        var charset = 0
        if (password.any { it in 'a'..'z' }) charset += 26
        if (password.any { it in 'A'..'Z' }) charset += 26
        if (password.any { it in '0'..'9' }) charset += 10
        if (password.any { !it.isLetterOrDigit() }) charset += 33
        val unique = password.toSet().size
        val effLen = minOf(password.length.toDouble(), unique + password.length * 0.45)
        var bits = (effLen * (kotlin.math.ln(maxOf(charset, 1).toDouble()) / kotlin.math.ln(2.0))).toInt()
        if (password.toSet().size == 1 || password.lowercase() in listOf("1234", "123456", "password", "qwerty")) {
            bits = minOf(bits, 18)
        }
        return when {
            bits < 36 -> StrengthAssessment(1, "Weak", bits, "Minutes-Hours")
            bits < 56 -> StrengthAssessment(2, "Fair", bits, "Days-Months")
            bits < 78 -> StrengthAssessment(3, "Strong", bits, "Centuries")
            else -> StrengthAssessment(4, "Fortress", bits, "Millennia+")
        }
    }

    fun generateStrongPassword(length: Int = 20): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#\$%^&*-_=+"
        val rnd = randomBytes(length)
        return buildString(length) {
            for (b in rnd) {
                append(alphabet[(b.toInt() and 0xff) % alphabet.length])
            }
        }
    }

    fun inferKind(mime: String, filename: String): String {
        val m = mime.lowercase()
        val f = filename.lowercase()
        return when {
            m.startsWith("image/") || f.endsWithAny(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic", ".heif", ".ico") -> "photo"
            m.startsWith("video/") || f.endsWithAny(".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".3gp") -> "video"
            m.startsWith("audio/") || f.endsWithAny(".mp3", ".wav", ".m4a", ".ogg", ".flac", ".aac", ".opus") -> "audio"
            m == "application/pdf" || f.endsWith(".pdf") -> "pdf"
            f.endsWithAny(".zip", ".apk", ".jar", ".docx", ".xlsx", ".pptx", ".epub", ".odt") ||
                m.contains("zip") || m.contains("openxml") -> "archive"
            f.endsWithAny(".md", ".markdown") || m == "text/markdown" -> "markdown"
            f.endsWithAny(".csv", ".tsv") || m == "text/csv" -> "csv"
            f.endsWithAny(".json", ".jsonl") || m == "application/json" -> "json"
            f.endsWithAny(".html", ".htm", ".xml", ".svg", ".js", ".ts", ".jsx", ".tsx", ".kt", ".kts", ".java", ".py", ".c", ".cpp", ".h", ".rs", ".go", ".sh", ".yaml", ".yml", ".toml", ".ini", ".sql", ".css", ".log", ".conf", ".env") -> "code"
            m.startsWith("text/") || f.endsWithAny(".txt", ".rtf") -> "text"
            else -> "file"
        }
    }

    private fun String.endsWithAny(vararg exts: String): Boolean = exts.any { endsWith(it) }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun escapeJson(s: String): String = buildString(s.length + 8) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    private fun encodeMetadataJson(meta: ContainerMeta): String = buildString {
        append("{\"name\":\"").append(escapeJson(meta.name)).append('"')
        append(",\"mime\":\"").append(escapeJson(meta.mime)).append('"')
        append(",\"kind\":\"").append(escapeJson(meta.kind)).append('"')
        append(",\"size\":").append(meta.size)
        append(",\"createdAt\":\"").append(escapeJson(meta.createdAt)).append('"')
        append(",\"noteTitle\":\"").append(escapeJson(meta.noteTitle)).append("\"}")
    }

    private fun parseSimpleJsonObject(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var i = 0
        val n = raw.length
        fun skipWs() {
            while (i < n && raw[i].isWhitespace()) i++
        }
        fun readStr(): String {
            i++ // skip opening '"'
            val sb = StringBuilder()
            while (i < n) {
                val c = raw[i++]
                if (c == '"') return sb.toString()
                if (c == '\\' && i < n) {
                    when (val esc = raw[i++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> if (i + 4 <= n) {
                            sb.append(raw.substring(i, i + 4).toInt(16).toChar())
                            i += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }
        skipWs()
        if (i >= n || raw[i] != '{') return result
        i++
        while (i < n) {
            skipWs()
            if (i < n && raw[i] == '}') break
            if (i < n && raw[i] == ',') { i++; continue }
            if (i >= n || raw[i] != '"') { i++; continue }
            val key = readStr()
            skipWs()
            if (i < n && raw[i] == ':') i++
            skipWs()
            if (i < n && raw[i] == '"') {
                result[key] = readStr()
            } else {
                val start = i
                while (i < n && raw[i] != ',' && raw[i] != '}') i++
                result[key] = raw.substring(start, i).trim()
            }
        }
        return result
    }
}

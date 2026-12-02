package com.secura.unitcalc

import com.secura.unitcalc.calculator.MathEngine
import com.secura.unitcalc.calculator.UnitConverter
import com.secura.unitcalc.calculator.UtilityTools
import com.secura.unitcalc.crypto.SecuraCipher
import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

class SecuraCoreTest {

    @Test
    fun securaV2_encrypts_chunks_and_decrypts_metadata() {
        val text = "Android Cross-Platform Zero-Knowledge Test " + "X".repeat(36_000)
        val raw = text.toByteArray(StandardCharsets.UTF_8)
        val meta = SecuraCipher.ContainerMeta(
            name = "passport_notes.md",
            mime = "text/markdown",
            kind = "note",
            size = raw.size.toLong(),
            createdAt = "2026-12-01T12:00:00Z",
            noteTitle = "Passport Info"
        )
        val enc = SecuraCipher.encryptBytesToSecuraV2(
            plain = raw,
            password = "StrongAndroidPass!99",
            meta = meta,
            iterations = 15_000,
            chunkSize = 16_384
        )
        assertTrue(SecuraCipher.isSec2HeaderValid(enc))

        val restored = SecuraCipher.decryptSecuraContainer(enc, "StrongAndroidPass!99")
        assertEquals("SEC2", restored.format)
        assertEquals("passport_notes.md", restored.meta.name)
        assertEquals("note", restored.meta.kind)
        assertEquals("Passport Info", restored.meta.noteTitle)
        assertEquals(3, restored.chunkCount)
        assertEquals(text, String(restored.data, StandardCharsets.UTF_8))
    }

    @Test(expected = SecurityException::class)
    fun securaV2_rejects_tampered_chunk() {
        val enc = SecuraCipher.encryptBytesToSecuraV2(
            plain = "Sensitive payload".toByteArray(),
            password = "MySecretPassword!1",
            meta = SecuraCipher.ContainerMeta("doc.txt", "text/plain", "text", 17, ""),
            iterations = 12_000
        )
        enc[enc.size - 3] = (enc[enc.size - 3].toInt() xor 0xff).toByte()
        SecuraCipher.decryptSecuraContainer(enc, "MySecretPassword!1")
    }

    @Test
    fun legacyV1_container_decrypts_cleanly() {
        val salt = SecuraCipher.randomBytes(16)
        val iv = SecuraCipher.randomBytes(12)
        val key = SecuraCipher.deriveAesKey("LegacyKey123".toCharArray(), salt, 100_000)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal("Hello v1 Android".toByteArray())
        val v1 = salt + iv + ciphertext

        val restored = SecuraCipher.decryptSecuraContainer(v1, "LegacyKey123", "old.txt.secura")
        assertEquals("LEGACY_V1", restored.format)
        assertEquals("old.txt", restored.meta.name)
        assertEquals("Hello v1 Android", String(restored.data))
    }

    @Test
    fun pinVerifier_and_entropy_check() {
        val verifier = SecuraCipher.createPinVerifier("7391")
        assertTrue(SecuraCipher.verifyPin("7391", verifier))
        assertFalse(SecuraCipher.verifyPin("7392", verifier))
        assertEquals(1, SecuraCipher.evaluatePasswordStrength("123456").tier)
        assertEquals(4, SecuraCipher.evaluatePasswordStrength("K9#mV!qP2xL$8nW4zR").tier)
    }

    @Test
    fun mathEngine_unitConverter_and_utilities() {
        val sin30 = MathEngine.evaluate("sin(30)", MathEngine.AngleMode.DEG) as MathEngine.EvalResult.Success
        assertEquals(0.5, sin30.value, 1e-9)

        val impl = MathEngine.evaluate("2(3+4)+5!") as MathEngine.EvalResult.Success
        assertEquals(134.0, impl.value, 1e-9)

        assertEquals("12,34,567.89", MathEngine.formatNumber(1234567.89, MathEngine.GroupingMode.INDIAN))
        assertEquals(212.0, UnitConverter.convert("temperature", "C", "F", 100.0), 1e-6)
        assertEquals(20.0, UnitConverter.convert("fuel", "l100km", "kmpl", 5.0), 1e-6)

        val diff = UtilityTools.dateDifference(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))
        assertEquals(30L, diff.totalDays)
        val bmi = UtilityTools.calculateBmi(180.0, 72.0)!!
        assertEquals(22.2, bmi.bmi, 0.1)
    }

    @Test
    fun seck_chunked_streaming_seeks_and_infers_all_formats() {
        val payload = ByteArray(40_000) { i -> ((i * 31) and 0xff).toByte() }
        val tmpFile = java.io.File.createTempFile("secura_seck_", ".secv")
        try {
            val key = SecuraCipher.deriveAesKey("VaultPin!7391".toCharArray(), SecuraCipher.randomBytes(16), 10_000)
            val meta = SecuraCipher.ContainerMeta(
                name = "archive_bundle.docx",
                mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                kind = "archive",
                size = payload.size.toLong(),
                createdAt = "2026-12-01T18:00:00Z"
            )
            val stats = tmpFile.outputStream().use { out ->
                SecuraCipher.encryptStreamWithKey(payload.inputStream(), out, key, meta, chunkSize = 16_384)
            }
            assertEquals(3, stats.chunkCount)
            assertEquals(payload.size.toLong(), stats.totalBytes)

            SecuraCipher.openChunkedHandle(tmpFile, key).use { handle ->
                assertEquals(payload.size.toLong(), handle.totalSize)
                // Cross-chunk seek read spanning chunk 1 -> chunk 2 -> chunk 3
                val slice = ByteArray(18_000)
                val n = handle.readAt(16_000L, slice, 0, slice.size)
                assertEquals(18_000, n)
                assertArrayEquals(payload.copyOfRange(16_000, 34_000), slice)
                assertArrayEquals(payload, handle.readAllBytes())
            }

            assertEquals("archive", SecuraCipher.inferKind("", "backup.zip"))
            assertEquals("markdown", SecuraCipher.inferKind("", "README.md"))
            assertEquals("csv", SecuraCipher.inferKind("", "ledger.csv"))
            assertEquals("json", SecuraCipher.inferKind("", "secrets.json"))
            assertEquals("code", SecuraCipher.inferKind("", "MainActivity.kt"))
        } finally {
            tmpFile.delete()
        }
    }
}

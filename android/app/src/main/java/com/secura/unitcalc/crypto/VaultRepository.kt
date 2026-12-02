package com.secura.unitcalc.crypto

import android.content.Context
import android.graphics.Typeface
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.secura.unitcalc.security.AppIconManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.time.Instant
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-keystore-backed local vault repository with:
 * - Isolated Real vs. Decoy namespaces
 * - Streaming SECK/SEC2 chunked encryption & fast encrypted index caching
 * - Internal hierarchical Folders + Recycle Bin (Trash / Restore / Shred)
 * - Encrypted Website/Username/Password Vault
 * - Persistent user-readable Activity & Intruder Logs with encrypted selfies
 * - Appearance, Custom Font, Strict PIN verification, and Biometric key unwrapping
 */
class VaultRepository(private val context: Context) {

    data class VaultConfig(
        val realVerifier: SecuraCipher.PinVerifier?,
        val realSaltHex: String,
        val decoyVerifier: SecuraCipher.PinVerifier?,
        val decoySaltHex: String,
        val panicVerifier: SecuraCipher.PinVerifier?,
        val realPinLength: Int = 4,
        val autoLockSeconds: Int = 300, // 0 = Immediately on background, up to 900s (15 min)
        val clipboardClearSeconds: Int = 45,
        val shakeToLock: Boolean = true,
        val shakeSensitivity: Float = 0.5f, // 0.1..1.0
        val biometricEnabled: Boolean = true,
        val biometricExplicit: Boolean = false,
        val intruderSelfieEnabled: Boolean = false,
        val strictPinVerify: Boolean = true, // Enforced in-app to prevent unauthorized tampering
        val allowScreenshots: Boolean = false,
        val disguiseAsCalculator: Boolean = true,
        val activeAlias: String = "AliasUnitCalc",
        val promptDeleteAfterImport: Boolean = true,
        val themeMode: String = "system",
        val accentHex: Long = 0xFF575992L,
        val fontChoice: String = "classic", // classic (Rammetto+GoogleSans) | google_sans | system | custom
        val customFontPath: String? = null,
        val recentFilesLimit: Int = 5, // 3..20
        val vaultLayoutMode: String = "list", // list | grid
        val sortOrder: String = "newest", // newest | oldest | name_asc | name_desc | largest | smallest
        val tourCompleted: Boolean = false
    )

    data class VaultItemEntry(
        val id: String,
        val name: String,
        val title: String,
        val mime: String,
        val kind: String,
        val sizeBytes: Long,
        val createdAt: String,
        val sha256: String,
        val folderId: String = "root",
        val isTrashed: Boolean = false,
        val trashedAt: String = ""
    )

    data class VaultFolderEntry(
        val id: String,
        val name: String,
        val parentId: String = "root",
        val createdAt: String
    )

    data class VaultPasswordEntry(
        val id: String,
        val siteName: String,
        val url: String,
        val username: String,
        val password: String,
        val category: String,
        val notes: String,
        val updatedAt: String
    )

    data class IntruderEntry(
        val id: String,
        val timestamp: String,
        val reason: String,
        val detail: String,
        val fingerprint: String,
        val photoFileName: String? = null
    )

    data class ActivityLogEntry(
        val id: String,
        val timestamp: String,
        val category: String, // SECURITY | VAULT | SYSTEM
        val title: String,
        val description: String,
        val severity: String = "info", // info | warn | alert
        val photoFileName: String? = null
    )

    sealed class TriggerMatch {
        data object None : TriggerMatch()
        data object PanicWiped : TriggerMatch()
        data class Unlocked(
            val mode: String, // "real" | "decoy"
            val key: SecretKeySpec,
            val pinSecret: String,
            val config: VaultConfig
        ) : TriggerMatch()
    }

    private val configFile = File(context.filesDir, "unitcalc_prefs.enc")
    private val bioTokenFile = File(context.filesDir, "bio_token.enc")
    private val customFontFile = File(context.filesDir, "custom_user_font.ttf")
    private val realDir = File(context.filesDir, "cache_a")
    private val decoyDir = File(context.filesDir, "cache_b")
    private val realIndexFile = File(context.filesDir, "vault_idx_a.enc")
    private val decoyIndexFile = File(context.filesDir, "vault_idx_b.enc")
    private val realFoldersFile = File(context.filesDir, "vault_folders_a.enc")
    private val decoyFoldersFile = File(context.filesDir, "vault_folders_b.enc")
    private val realPasswordsFile = File(context.filesDir, "vault_pw_a.enc")
    private val decoyPasswordsFile = File(context.filesDir, "vault_pw_b.enc")
    private val intruderDir = File(context.filesDir, "cache_i")
    private val intruderLogFile = File(context.filesDir, "cache_i_idx.enc")
    private val activityLogFile = File(context.filesDir, "activity_timeline.enc")

    @Volatile
    private var cachedConfig: VaultConfig? = null

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "secura_unitcalc_keystore_v3"
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun sealWithKeystore(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(plain)
        return byteArrayOf(iv.size.toByte()) + iv + enc
    }

    private fun unsealWithKeystore(blob: ByteArray): ByteArray {
        val ivLen = blob[0].toInt() and 0xff
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val enc = blob.copyOfRange(1 + ivLen, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(enc)
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    fun loadConfig(): VaultConfig? {
        cachedConfig?.let { return it }
        if (!configFile.exists()) return null
        return try {
            val plain = unsealWithKeystore(configFile.readBytes())
            val obj = JSONObject(String(plain, StandardCharsets.UTF_8))
            val bioExplicit = obj.optBoolean("biometricExplicit", false)
            VaultConfig(
                realVerifier = parseVerifier(obj.optJSONObject("realVerifier")),
                realSaltHex = obj.optString("realSaltHex", ""),
                decoyVerifier = parseVerifier(obj.optJSONObject("decoyVerifier")),
                decoySaltHex = obj.optString("decoySaltHex", ""),
                panicVerifier = parseVerifier(obj.optJSONObject("panicVerifier")),
                realPinLength = obj.optInt("realPinLength", 4).coerceIn(4, 12),
                autoLockSeconds = obj.optInt("autoLockSeconds", 300),
                clipboardClearSeconds = obj.optInt("clipboardClearSeconds", 45),
                shakeToLock = obj.optBoolean("shakeToLock", true),
                shakeSensitivity = obj.optDouble("shakeSensitivity", 0.5).toFloat().coerceIn(0.1f, 1.0f),
                biometricEnabled = if (bioExplicit) obj.optBoolean("biometricEnabled", true) else true,
                biometricExplicit = bioExplicit,
                intruderSelfieEnabled = obj.optBoolean("intruderSelfieEnabled", false),
                strictPinVerify = true,
                allowScreenshots = obj.optBoolean("allowScreenshots", false),
                disguiseAsCalculator = obj.optBoolean("disguiseAsCalculator", true),
                activeAlias = obj.optString("activeAlias", "AliasUnitCalc"),
                promptDeleteAfterImport = obj.optBoolean("promptDeleteAfterImport", true),
                themeMode = obj.optString("themeMode", "system"),
                accentHex = obj.optLong("accentHex", 0xFF575992L),
                fontChoice = obj.optString("fontChoice", "classic"),
                customFontPath = obj.optString("customFontPath").takeIf { it.isNotEmpty() },
                recentFilesLimit = obj.optInt("recentFilesLimit", 5).coerceIn(3, 20),
                vaultLayoutMode = obj.optString("vaultLayoutMode", "list"),
                sortOrder = obj.optString("sortOrder", "newest"),
                tourCompleted = obj.optBoolean("tourCompleted", false)
            ).also {
                cachedConfig = it
                AppIconManager.saveBootHint(
                    context = context,
                    themeMode = it.themeMode,
                    accentHex = it.accentHex,
                    fontChoice = it.fontChoice,
                    disguiseAsCalculator = it.disguiseAsCalculator,
                    activeAlias = it.activeAlias
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun saveConfig(cfg: VaultConfig) {
        val obj = JSONObject().apply {
            cfg.realVerifier?.let { put("realVerifier", verifierToJson(it)) }
            put("realSaltHex", cfg.realSaltHex)
            cfg.decoyVerifier?.let { put("decoyVerifier", verifierToJson(it)) }
            put("decoySaltHex", cfg.decoySaltHex)
            cfg.panicVerifier?.let { put("panicVerifier", verifierToJson(it)) }
            put("realPinLength", cfg.realPinLength.coerceIn(4, 12))
            put("autoLockSeconds", cfg.autoLockSeconds)
            put("clipboardClearSeconds", cfg.clipboardClearSeconds)
            put("shakeToLock", cfg.shakeToLock)
            put("shakeSensitivity", cfg.shakeSensitivity.toDouble())
            put("biometricEnabled", cfg.biometricEnabled)
            put("biometricExplicit", cfg.biometricExplicit)
            put("intruderSelfieEnabled", cfg.intruderSelfieEnabled)
            put("strictPinVerify", true)
            put("allowScreenshots", cfg.allowScreenshots)
            put("disguiseAsCalculator", cfg.disguiseAsCalculator)
            put("activeAlias", cfg.activeAlias)
            put("promptDeleteAfterImport", cfg.promptDeleteAfterImport)
            put("themeMode", cfg.themeMode)
            put("accentHex", cfg.accentHex)
            put("fontChoice", cfg.fontChoice)
            cfg.customFontPath?.let { put("customFontPath", it) }
            put("recentFilesLimit", cfg.recentFilesLimit.coerceIn(3, 20))
            put("vaultLayoutMode", cfg.vaultLayoutMode)
            put("sortOrder", cfg.sortOrder)
            put("tourCompleted", cfg.tourCompleted)
        }
        writeAtomic(configFile, sealWithKeystore(obj.toString().toByteArray(StandardCharsets.UTF_8)))
        cachedConfig = cfg
        AppIconManager.saveBootHint(
            context = context,
            themeMode = cfg.themeMode,
            accentHex = cfg.accentHex,
            fontChoice = cfg.fontChoice,
            disguiseAsCalculator = cfg.disguiseAsCalculator,
            activeAlias = cfg.activeAlias
        )
    }

    fun installCustomFont(input: InputStream): String {
        val tmp = File(context.filesDir, "custom_font_candidate.ttf")
        input.use { src ->
            tmp.outputStream().use { dst -> src.copyTo(dst) }
        }
        // Verify valid TrueType/OpenType font before replacing
        Typeface.createFromFile(tmp)
        if (!tmp.renameTo(customFontFile)) {
            customFontFile.writeBytes(tmp.readBytes())
            tmp.delete()
        }
        return customFontFile.absolutePath
    }

    fun setBiometricSessionEnabled(enabled: Boolean, pinSecret: String? = null) {
        if (enabled && !pinSecret.isNullOrBlank()) {
            writeAtomic(bioTokenFile, sealWithKeystore(pinSecret.toByteArray(StandardCharsets.UTF_8)))
        } else if (!enabled) {
            bioTokenFile.delete()
        }
    }

    fun hasBiometricSessionReady(): Boolean = bioTokenFile.exists()

    fun unlockRealVaultViaBiometrics(): TriggerMatch.Unlocked? {
        val cfg = loadConfig() ?: return null
        if (!cfg.biometricEnabled || cfg.realSaltHex.isEmpty() || !bioTokenFile.exists()) return null
        return try {
            val pinSecret = String(unsealWithKeystore(bioTokenFile.readBytes()), StandardCharsets.UTF_8)
            if (!SecuraCipher.verifyPin(pinSecret, cfg.realVerifier)) return null
            val key = SecuraCipher.deriveAesKey(pinSecret.toCharArray(), hexToBytes(cfg.realSaltHex), 120_000)
            appendActivityLog(
                category = "SECURITY",
                title = "Unlocked via Biometrics",
                description = "Primary workspace unlocked using History biometric trigger."
            )
            TriggerMatch.Unlocked("real", key, pinSecret, cfg)
        } catch (_: Exception) {
            null
        }
    }

    fun verifyRealPin(candidate: String): Boolean {
        val cfg = loadConfig() ?: return false
        return SecuraCipher.verifyPin(candidate, cfg.realVerifier)
    }

    fun setupPins(
        realPin: String,
        decoyPin: String = "",
        panicPin: String = "",
        biometricEnabled: Boolean? = null,
        intruderSelfieEnabled: Boolean? = null,
        activeAlias: String? = null,
        promptDeleteAfterImport: Boolean? = null,
        disguiseAsCalculator: Boolean? = null,
        keepExistingDecoyIfBlank: Boolean = false,
        keepExistingPanicIfBlank: Boolean = false
    ): VaultConfig {
        require(realPin.trim().length >= 4) { "Primary PIN must be at least 4 characters." }
        if (decoyPin.isNotEmpty() && decoyPin == realPin) {
            throw IllegalArgumentException("Decoy PIN must differ from Primary PIN.")
        }
        if (panicPin.isNotEmpty() && (panicPin == realPin || panicPin == decoyPin)) {
            throw IllegalArgumentException("Panic PIN must be unique.")
        }
        val prev = loadConfig()
        val realSalt = prev?.realSaltHex?.takeIf { it.isNotEmpty() }
            ?: SecuraCipher.randomBytes(16).joinToString("") { "%02x".format(it) }
        val decoySalt = prev?.decoySaltHex?.takeIf { it.isNotEmpty() }
            ?: SecuraCipher.randomBytes(16).joinToString("") { "%02x".format(it) }

        val nextDecoyVerifier = when {
            decoyPin.isNotEmpty() -> SecuraCipher.createPinVerifier(decoyPin)
            keepExistingDecoyIfBlank -> prev?.decoyVerifier
            else -> null
        }
        val nextPanicVerifier = when {
            panicPin.isNotEmpty() -> SecuraCipher.createPinVerifier(panicPin)
            keepExistingPanicIfBlank -> prev?.panicVerifier
            else -> null
        }

        val cfg = VaultConfig(
            realVerifier = SecuraCipher.createPinVerifier(realPin),
            realSaltHex = realSalt,
            decoyVerifier = nextDecoyVerifier,
            decoySaltHex = decoySalt,
            panicVerifier = nextPanicVerifier,
            realPinLength = realPin.trim().length.coerceIn(4, 12),
            autoLockSeconds = prev?.autoLockSeconds ?: 300,
            clipboardClearSeconds = prev?.clipboardClearSeconds ?: 45,
            shakeToLock = prev?.shakeToLock ?: true,
            shakeSensitivity = prev?.shakeSensitivity ?: 0.5f,
            biometricEnabled = biometricEnabled ?: prev?.biometricEnabled ?: true,
            biometricExplicit = if (biometricEnabled != null) true else (prev?.biometricExplicit ?: false),
            intruderSelfieEnabled = intruderSelfieEnabled ?: prev?.intruderSelfieEnabled ?: false,
            strictPinVerify = true,
            allowScreenshots = prev?.allowScreenshots ?: false,
            disguiseAsCalculator = disguiseAsCalculator ?: prev?.disguiseAsCalculator ?: true,
            activeAlias = activeAlias ?: prev?.activeAlias ?: "AliasUnitCalc",
            promptDeleteAfterImport = promptDeleteAfterImport ?: prev?.promptDeleteAfterImport ?: true,
            themeMode = prev?.themeMode ?: "system",
            accentHex = prev?.accentHex ?: 0xFF575992L,
            fontChoice = prev?.fontChoice ?: "classic",
            customFontPath = prev?.customFontPath,
            recentFilesLimit = prev?.recentFilesLimit ?: 5,
            vaultLayoutMode = prev?.vaultLayoutMode ?: "list",
            sortOrder = prev?.sortOrder ?: "newest",
            tourCompleted = prev?.tourCompleted ?: false
        )
        saveConfig(cfg)
        setBiometricSessionEnabled(cfg.biometricEnabled, realPin)

        if (decoyPin.isNotEmpty()) {
            seedDecoyDefaultsIfEmpty(decoyPin, decoySalt)
        }
        appendActivityLog(
            category = "SECURITY",
            title = "Access Triggers Updated",
            description = buildString {
                append("Primary PIN updated")
                if (cfg.decoyVerifier != null) append(" · Decoy PIN armed")
                if (cfg.panicVerifier != null) append(" · Panic Wipe armed")
            }
        )
        return cfg
    }

    fun seedDecoyDefaultsIfEmpty(decoyPin: String, explicitSaltHex: String? = null, forceAddSamples: Boolean = false) {
        val salt = explicitSaltHex ?: loadConfig()?.decoySaltHex?.takeIf { it.isNotEmpty() } ?: return
        val decoyKey = SecuraCipher.deriveAesKey(decoyPin.toCharArray(), hexToBytes(salt), 120_000)
        val existing = listItems("decoy", decoyKey, decoyPin, includeTrashed = true)
        if (!forceAddSamples && existing.isNotEmpty()) return

        val folder = createFolder("decoy", decoyKey, "College & Errands", "root")
        saveItemWithKey(
            mode = "decoy",
            key = decoyKey,
            name = "Weekend_Shopping.md",
            title = "Weekend Shopping List",
            mime = "text/markdown",
            kind = "markdown",
            bytes = "# Weekend Groceries\n- Oat milk & Espresso beans\n- Olive oil & sourdough\n- Pick up laundry before 6 PM\n- Renew library card".toByteArray(),
            folderId = "root"
        )
        saveItemWithKey(
            mode = "decoy",
            key = decoyKey,
            name = "Reading_Plan.md",
            title = "Semester Reading Schedule",
            mime = "text/markdown",
            kind = "markdown",
            bytes = "# Study Tracker\n- Ch 4: Network Congestion\n- Ch 7: Consensus Notes\n- Practice SQL indexing".toByteArray(),
            folderId = folder.id
        )
        saveItemWithKey(
            mode = "decoy",
            key = decoyKey,
            name = "Monthly_Budget.csv",
            title = "Monthly_Budget.csv",
            mime = "text/csv",
            kind = "csv",
            bytes = "Category,Allocated,Spent\nGroceries,250,210\nCoffee,45,38\nTransit,90,82\nBooks,60,40".toByteArray(),
            folderId = folder.id
        )
        if (listPasswords("decoy", decoyKey).isEmpty()) {
            savePassword(
                mode = "decoy",
                key = decoyKey,
                entry = VaultPasswordEntry(
                    id = UUID.randomUUID().toString(),
                    siteName = "Campus Library",
                    url = "https://library.example.edu",
                    username = "student_reader@mail.com",
                    password = "ReadBooks!2026",
                    category = "Other",
                    notes = "Book renewal portal",
                    updatedAt = Instant.now().toString()
                )
            )
        }
        appendActivityLog("SYSTEM", "Decoy Workspace Seeded", "Added realistic notes, budget CSV, folder & sample login to Decoy space.")
    }

    fun copyFileStreamToDecoy(decoyPin: String, name: String, mime: String, input: InputStream, knownSize: Long = -1L): Boolean {
        val cfg = loadConfig() ?: return false
        if (cfg.decoySaltHex.isEmpty() || !SecuraCipher.verifyPin(decoyPin, cfg.decoyVerifier)) return false
        val decoyKey = SecuraCipher.deriveAesKey(decoyPin.toCharArray(), hexToBytes(cfg.decoySaltHex), 120_000)
        val kind = SecuraCipher.inferKind(mime, name)
        importStreamWithKey("decoy", decoyKey, name, name, mime, kind, input, knownSize)
        return true
    }

    fun openRealSessionWithPin(realPin: String, cfg: VaultConfig): TriggerMatch.Unlocked {
        val key = SecuraCipher.deriveAesKey(realPin.toCharArray(), hexToBytes(cfg.realSaltHex), 120_000)
        return TriggerMatch.Unlocked("real", key, realPin, cfg)
    }

    fun checkCalculatorTrigger(candidate: String): TriggerMatch {
        val cfg = loadConfig() ?: return TriggerMatch.None
        if (cfg.panicVerifier != null && SecuraCipher.verifyPin(candidate, cfg.panicVerifier)) {
            shredAll()
            return TriggerMatch.PanicWiped
        }
        if (SecuraCipher.verifyPin(candidate, cfg.realVerifier)) {
            if (cfg.biometricEnabled && !hasBiometricSessionReady()) {
                setBiometricSessionEnabled(true, candidate)
            }
            val key = SecuraCipher.deriveAesKey(candidate.toCharArray(), hexToBytes(cfg.realSaltHex), 120_000)
            appendActivityLog(
                category = "SECURITY",
                title = "Unlocked via Calculator",
                description = "Primary workspace unlocked cleanly."
            )
            return TriggerMatch.Unlocked("real", key, candidate, cfg)
        }
        if (cfg.decoyVerifier != null && SecuraCipher.verifyPin(candidate, cfg.decoyVerifier)) {
            val key = SecuraCipher.deriveAesKey(candidate.toCharArray(), hexToBytes(cfg.decoySaltHex), 120_000)
            return TriggerMatch.Unlocked("decoy", key, candidate, cfg)
        }
        return TriggerMatch.None
    }

    private fun dirForMode(mode: String): File = (if (mode == "decoy") decoyDir else realDir).apply { mkdirs() }
    private fun indexFileForMode(mode: String): File = if (mode == "decoy") decoyIndexFile else realIndexFile
    private fun foldersFileForMode(mode: String): File = if (mode == "decoy") decoyFoldersFile else realFoldersFile
    private fun passwordsFileForMode(mode: String): File = if (mode == "decoy") decoyPasswordsFile else realPasswordsFile

    private fun loadIndex(mode: String, key: SecretKeySpec): MutableList<VaultItemEntry>? {
        val idxFile = indexFileForMode(mode)
        if (!idxFile.exists()) return null
        return try {
            val plain = SecuraCipher.unsealWithAesKey(key, idxFile.readBytes())
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VaultItemEntry(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    title = o.optString("title", o.getString("name")),
                    mime = o.optString("mime", "application/octet-stream"),
                    kind = o.optString("kind", "file"),
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    createdAt = o.optString("createdAt", ""),
                    sha256 = o.optString("sha256", ""),
                    folderId = o.optString("folderId", "root"),
                    isTrashed = o.optBoolean("isTrashed", false),
                    trashedAt = o.optString("trashedAt", "")
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun saveIndex(mode: String, key: SecretKeySpec, entries: List<VaultItemEntry>) {
        val arr = JSONArray()
        for (item in entries) {
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("title", item.title)
                put("mime", item.mime)
                put("kind", item.kind)
                put("sizeBytes", item.sizeBytes)
                put("createdAt", item.createdAt)
                put("sha256", item.sha256)
                put("folderId", item.folderId)
                put("isTrashed", item.isTrashed)
                put("trashedAt", item.trashedAt)
            })
        }
        writeAtomic(indexFileForMode(mode), SecuraCipher.sealWithAesKey(key, arr.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    fun listFolders(mode: String, key: SecretKeySpec): List<VaultFolderEntry> {
        val file = foldersFileForMode(mode)
        if (!file.exists()) return emptyList()
        return try {
            val plain = SecuraCipher.unsealWithAesKey(key, file.readBytes())
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VaultFolderEntry(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    parentId = o.optString("parentId", "root"),
                    createdAt = o.optString("createdAt", "")
                )
            }.sortedBy { it.name.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun saveFolders(mode: String, key: SecretKeySpec, folders: List<VaultFolderEntry>) {
        val arr = JSONArray()
        folders.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("parentId", f.parentId)
                put("createdAt", f.createdAt)
            })
        }
        writeAtomic(foldersFileForMode(mode), SecuraCipher.sealWithAesKey(key, arr.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    fun createFolder(mode: String, key: SecretKeySpec, name: String, parentId: String = "root"): VaultFolderEntry {
        val entry = VaultFolderEntry(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Untitled Folder" },
            parentId = parentId,
            createdAt = Instant.now().toString()
        )
        val current = listFolders(mode, key).toMutableList()
        current.add(entry)
        saveFolders(mode, key, current)
        if (mode == "real") appendActivityLog("VAULT", "Created Folder", "Folder \"${entry.name}\" created inside encrypted vault.")
        return entry
    }

    fun deleteFolder(mode: String, key: SecretKeySpec, folderId: String) {
        val folders = listFolders(mode, key)
        val target = folders.firstOrNull { it.id == folderId } ?: return
        val remaining = folders.filterNot { it.id == folderId }.map { f ->
            if (f.parentId == folderId) f.copy(parentId = target.parentId) else f
        }
        saveFolders(mode, key, remaining)
        val items = loadIndex(mode, key) ?: mutableListOf()
        saveIndex(mode, key, items.map { item ->
            if (item.folderId == folderId) item.copy(folderId = target.parentId) else item
        })
    }

    fun moveItemToFolder(mode: String, key: SecretKeySpec, itemId: String, targetFolderId: String) {
        val items = loadIndex(mode, key) ?: return
        saveIndex(mode, key, items.map { if (it.id == itemId) it.copy(folderId = targetFolderId) else it })
    }

    fun importStreamWithKey(
        mode: String,
        key: SecretKeySpec,
        name: String,
        title: String,
        mime: String,
        kind: String,
        inputStream: InputStream,
        knownSize: Long = -1L,
        folderId: String = "root"
    ): VaultItemEntry {
        val id = UUID.randomUUID().toString()
        val createdAt = Instant.now().toString()
        val meta = SecuraCipher.ContainerMeta(
            name = name,
            mime = mime,
            kind = kind,
            size = knownSize.coerceAtLeast(0L),
            createdAt = createdAt,
            noteTitle = title
        )
        val outFile = File(dirForMode(mode), "$id.secv")
        val stats = outFile.outputStream().buffered().use { out ->
            SecuraCipher.encryptStreamWithKey(inputStream, out, key, meta)
        }
        val entry = VaultItemEntry(
            id = id,
            name = name,
            title = title.ifBlank { name },
            mime = mime,
            kind = kind,
            sizeBytes = stats.totalBytes,
            createdAt = createdAt,
            sha256 = stats.sha256Hex,
            folderId = folderId,
            isTrashed = false
        )
        val current = loadIndex(mode, key) ?: mutableListOf()
        current.add(0, entry)
        saveIndex(mode, key, current)
        if (mode == "real") {
            appendActivityLog(
                category = "VAULT",
                title = "Encrypted & Hidden",
                description = "$name (${formatReadableBytes(entry.sizeBytes)}) · ${kind.uppercase()}"
            )
        }
        return entry
    }

    fun saveItemWithKey(
        mode: String,
        key: SecretKeySpec,
        name: String,
        title: String,
        mime: String,
        kind: String,
        bytes: ByteArray,
        folderId: String = "root"
    ): VaultItemEntry {
        return importStreamWithKey(
            mode = mode,
            key = key,
            name = name,
            title = title,
            mime = mime,
            kind = kind,
            inputStream = ByteArrayInputStream(bytes),
            knownSize = bytes.size.toLong(),
            folderId = folderId
        )
    }

    fun listItems(
        mode: String,
        key: SecretKeySpec,
        fallbackPassword: String? = null,
        includeTrashed: Boolean = false
    ): List<VaultItemEntry> {
        val all = loadIndex(mode, key) ?: run {
            val dir = dirForMode(mode)
            val files = dir.listFiles { f -> f.extension == "secv" || f.extension == "sec2" } ?: return emptyList()
            val migrated = files.mapNotNull { file ->
                try {
                    val meta = SecuraCipher.decryptFileMeta(file, key, fallbackPassword)
                    VaultItemEntry(
                        id = file.nameWithoutExtension,
                        name = meta.name,
                        title = meta.noteTitle.ifBlank { meta.name },
                        mime = meta.mime,
                        kind = meta.kind,
                        sizeBytes = meta.size,
                        createdAt = meta.createdAt,
                        sha256 = "migrated",
                        folderId = "root",
                        isTrashed = false
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (migrated.isNotEmpty()) saveIndex(mode, key, migrated)
            migrated
        }
        val filtered = if (includeTrashed) all else all.filterNot { it.isTrashed }
        return filtered.sortedByDescending { it.createdAt }
    }

    private fun resolveContainerFile(mode: String, itemId: String): File {
        val secv = File(dirForMode(mode), "$itemId.secv")
        if (secv.exists()) return secv
        return File(dirForMode(mode), "$itemId.sec2")
    }

    fun openChunkedHandle(
        mode: String,
        itemId: String,
        key: SecretKeySpec,
        fallbackPassword: String? = null
    ): SecuraCipher.ChunkedFileHandle {
        return SecuraCipher.openChunkedHandle(resolveContainerFile(mode, itemId), key, fallbackPassword)
    }

    fun readItemDecrypted(
        mode: String,
        itemId: String,
        key: SecretKeySpec,
        fallbackPassword: String? = null
    ): SecuraCipher.DecryptedResult {
        openChunkedHandle(mode, itemId, key, fallbackPassword).use { handle ->
            val data = handle.readAllBytes()
            return SecuraCipher.DecryptedResult(
                format = if (resolveContainerFile(mode, itemId).extension == "secv") "SECK" else "SEC2",
                meta = handle.meta.copy(size = data.size.toLong()),
                data = data,
                iterations = if (resolveContainerFile(mode, itemId).extension == "secv") 0 else 120_000,
                chunkCount = ((data.size + SecuraCipher.DEFAULT_CHUNK_SIZE - 1) / SecuraCipher.DEFAULT_CHUNK_SIZE).coerceAtLeast(1)
            )
        }
    }

    fun replaceItemBytes(
        mode: String,
        itemId: String,
        key: SecretKeySpec,
        fallbackPassword: String?,
        newBytes: ByteArray
    ) {
        val items = loadIndex(mode, key) ?: return
        val existing = items.firstOrNull { it.id == itemId } ?: return
        val meta = SecuraCipher.ContainerMeta(
            name = existing.name,
            mime = existing.mime,
            kind = existing.kind,
            size = newBytes.size.toLong(),
            createdAt = existing.createdAt,
            noteTitle = existing.title
        )
        val outFile = File(dirForMode(mode), "$itemId.secv")
        val stats = outFile.outputStream().buffered().use { out ->
            SecuraCipher.encryptStreamWithKey(ByteArrayInputStream(newBytes), out, key, meta)
        }
        File(dirForMode(mode), "$itemId.sec2").delete()
        saveIndex(mode, key, items.map {
            if (it.id == itemId) it.copy(sizeBytes = stats.totalBytes, sha256 = stats.sha256Hex) else it
        })
    }

    fun restoreItemToStream(
        mode: String,
        itemId: String,
        key: SecretKeySpec,
        fallbackPassword: String?,
        output: OutputStream
    ): String {
        openChunkedHandle(mode, itemId, key, fallbackPassword).use { handle ->
            handle.copyDecryptedToStream(output)
            if (mode == "real") {
                appendActivityLog("VAULT", "Restored Original", "Exported decrypted copy of ${handle.meta.name} to storage.")
            }
            return handle.meta.name
        }
    }

    fun exportItemToSecuraV2Stream(
        mode: String,
        itemId: String,
        sessionKey: SecretKeySpec,
        fallbackPassword: String?,
        exportPassword: String,
        output: OutputStream
    ): Int {
        openChunkedHandle(mode, itemId, sessionKey, fallbackPassword).use { handle ->
            val meta = handle.meta.copy(size = handle.totalSize)
            return handle.asPlainInputStream().use { plainIn ->
                SecuraCipher.encryptToSecuraV2(
                    plainInput = plainIn,
                    output = output,
                    password = exportPassword,
                    meta = meta
                )
            }
        }
    }

    fun renameItem(mode: String, key: SecretKeySpec, itemId: String, newTitle: String): VaultItemEntry? {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return null
        val items = loadIndex(mode, key) ?: return null
        var updated: VaultItemEntry? = null
        val next = items.map { item ->
            if (item.id == itemId) {
                item.copy(title = clean, name = clean).also { updated = it }
            } else item
        }
        saveIndex(mode, key, next)
        if (mode == "real" && updated != null) {
            appendActivityLog("VAULT", "Renamed file", "Renamed item to \"$clean\".")
        }
        return updated
    }

    fun trashItem(mode: String, key: SecretKeySpec, itemId: String) {
        val items = loadIndex(mode, key) ?: return
        val target = items.firstOrNull { it.id == itemId }
        val now = Instant.now().toString()
        saveIndex(mode, key, items.map { if (it.id == itemId) it.copy(isTrashed = true, trashedAt = now) else it })
        if (mode == "real" && target != null) {
            appendActivityLog("VAULT", "Moved to Recycle Bin", "${target.name} moved to recoverable Recycle Bin.", severity = "warn")
        }
    }

    fun restoreFromTrash(mode: String, key: SecretKeySpec, itemId: String) {
        val items = loadIndex(mode, key) ?: return
        val target = items.firstOrNull { it.id == itemId }
        saveIndex(mode, key, items.map { if (it.id == itemId) it.copy(isTrashed = false, trashedAt = "") else it })
        if (mode == "real" && target != null) {
            appendActivityLog("VAULT", "Restored from Recycle Bin", "${target.name} moved back into vault.")
        }
    }

    fun deleteItemPermanently(mode: String, key: SecretKeySpec, itemId: String) {
        File(dirForMode(mode), "$itemId.secv").delete()
        File(dirForMode(mode), "$itemId.sec2").delete()
        val current = loadIndex(mode, key) ?: return
        val target = current.firstOrNull { it.id == itemId }
        saveIndex(mode, key, current.filterNot { it.id == itemId })
        if (mode == "real" && target != null) {
            appendActivityLog("VAULT", "Permanently Shredded", "${target.name} was wiped cleanly.", severity = "warn")
        }
    }

    // Encrypted Password Manager (Site + URL + Username + Password + Category + Notes)
    fun listPasswords(mode: String, key: SecretKeySpec): List<VaultPasswordEntry> {
        val file = passwordsFileForMode(mode)
        if (!file.exists()) return emptyList()
        return try {
            val plain = SecuraCipher.unsealWithAesKey(key, file.readBytes())
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VaultPasswordEntry(
                    id = o.getString("id"),
                    siteName = o.optString("siteName", ""),
                    url = o.optString("url", ""),
                    username = o.optString("username", ""),
                    password = o.optString("password", ""),
                    category = o.optString("category", "Other"),
                    notes = o.optString("notes", ""),
                    updatedAt = o.optString("updatedAt", "")
                )
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun savePassword(mode: String, key: SecretKeySpec, entry: VaultPasswordEntry) {
        val list = listPasswords(mode, key).toMutableList()
        val idx = list.indexOfFirst { it.id == entry.id }
        val normalized = entry.copy(updatedAt = Instant.now().toString())
        if (idx >= 0) list[idx] = normalized else list.add(0, normalized)
        writePasswords(mode, key, list)
        if (mode == "real") {
            appendActivityLog("VAULT", "Saved Credential", "Stored encrypted login for ${entry.siteName.ifBlank { entry.url }}.")
        }
    }

    @Synchronized
    fun deletePassword(mode: String, key: SecretKeySpec, id: String) {
        val next = listPasswords(mode, key).filterNot { it.id == id }
        writePasswords(mode, key, next)
    }

    private fun writePasswords(mode: String, key: SecretKeySpec, list: List<VaultPasswordEntry>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("siteName", p.siteName)
                put("url", p.url)
                put("username", p.username)
                put("password", p.password)
                put("category", p.category)
                put("notes", p.notes)
                put("updatedAt", p.updatedAt)
            })
        }
        writeAtomic(passwordsFileForMode(mode), SecuraCipher.sealWithAesKey(key, arr.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    fun recordIntruderAttempt(candidate: String, reason: String, jpegBytes: ByteArray? = null, cameraDiag: String? = null) {
        intruderDir.mkdirs()
        val id = UUID.randomUUID().toString().take(8)
        var photoName: String? = null
        if (jpegBytes != null && jpegBytes.isNotEmpty()) {
            photoName = "intruder_$id.enc"
            writeAtomic(File(intruderDir, photoName), sealWithKeystore(jpegBytes))
        }
        val lengthText = "${candidate.length}-digit code"
        val detail = buildString {
            append("Attempted $lengthText on calculator")
            if (photoName != null) append(" · Front photo captured silently")
            else if (cameraDiag != null) append(" · ($cameraDiag)")
        }
        val list = loadIntruderLogs().toMutableList()
        list.add(
            0,
            IntruderEntry(
                id = id,
                timestamp = Instant.now().toString(),
                reason = reason,
                detail = detail,
                fingerprint = SecuraCipher.sha256Hex(candidate.toByteArray()).take(12),
                photoFileName = photoName
            )
        )
        val arr = JSONArray()
        for (item in list.take(50)) {
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("timestamp", item.timestamp)
                put("reason", item.reason)
                put("detail", item.detail)
                put("fingerprint", item.fingerprint)
                item.photoFileName?.let { put("photoFileName", it) }
            })
        }
        writeAtomic(intruderLogFile, sealWithKeystore(arr.toString().toByteArray(StandardCharsets.UTF_8)))
        appendActivityLog(
            category = "SECURITY",
            title = reason,
            description = detail,
            severity = "alert",
            photoFileName = photoName
        )
    }

    fun loadIntruderLogs(): List<IntruderEntry> {
        if (!intruderLogFile.exists()) return emptyList()
        return try {
            val plain = unsealWithKeystore(intruderLogFile.readBytes())
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        IntruderEntry(
                            id = o.getString("id"),
                            timestamp = o.getString("timestamp"),
                            reason = o.getString("reason"),
                            detail = o.optString("detail", ""),
                            fingerprint = o.getString("fingerprint"),
                            photoFileName = o.optString("photoFileName").takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadIntruderPhotoBytes(photoFileName: String): ByteArray? {
        val f = File(intruderDir, photoFileName)
        if (!f.exists()) return null
        return try {
            unsealWithKeystore(f.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun appendActivityLog(
        category: String,
        title: String,
        description: String,
        severity: String = "info",
        photoFileName: String? = null
    ) {
        val existing = loadActivityLogs().toMutableList()
        existing.add(
            0,
            ActivityLogEntry(
                id = UUID.randomUUID().toString().take(8),
                timestamp = Instant.now().toString(),
                category = category,
                title = title,
                description = description,
                severity = severity,
                photoFileName = photoFileName
            )
        )
        val arr = JSONArray()
        existing.take(120).forEach { ev ->
            arr.put(JSONObject().apply {
                put("id", ev.id)
                put("timestamp", ev.timestamp)
                put("category", ev.category)
                put("title", ev.title)
                put("description", ev.description)
                put("severity", ev.severity)
                ev.photoFileName?.let { put("photoFileName", it) }
            })
        }
        writeAtomic(activityLogFile, sealWithKeystore(arr.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    fun loadActivityLogs(): List<ActivityLogEntry> {
        if (!activityLogFile.exists()) return emptyList()
        return try {
            val plain = unsealWithKeystore(activityLogFile.readBytes())
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ActivityLogEntry(
                    id = o.getString("id"),
                    timestamp = o.getString("timestamp"),
                    category = o.optString("category", "SYSTEM"),
                    title = o.optString("title", "Event"),
                    description = o.optString("description", ""),
                    severity = o.optString("severity", "info"),
                    photoFileName = o.optString("photoFileName").takeIf { it.isNotEmpty() }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearAllLogs() {
        intruderLogFile.delete()
        activityLogFile.delete()
        intruderDir.deleteRecursively()
    }

    fun shredAll() {
        cachedConfig = null
        configFile.delete()
        bioTokenFile.delete()
        customFontFile.delete()
        realIndexFile.delete()
        decoyIndexFile.delete()
        realFoldersFile.delete()
        decoyFoldersFile.delete()
        realPasswordsFile.delete()
        decoyPasswordsFile.delete()
        realDir.deleteRecursively()
        decoyDir.deleteRecursively()
        intruderDir.deleteRecursively()
        intruderLogFile.delete()
        activityLogFile.delete()
        AppIconManager.clearBootHint(context)
        AppIconManager.switchAlias(context, "AliasUnitCalc")
    }

    private fun verifierToJson(v: SecuraCipher.PinVerifier) = JSONObject().apply {
        put("saltHex", v.saltHex)
        put("hashHex", v.hashHex)
        put("iterations", v.iterations)
    }

    private fun parseVerifier(obj: JSONObject?): SecuraCipher.PinVerifier? {
        if (obj == null) return null
        return SecuraCipher.PinVerifier(
            saltHex = obj.getString("saltHex"),
            hashHex = obj.getString("hashHex"),
            iterations = obj.optInt("iterations", SecuraCipher.PIN_KDF_ITERATIONS)
        )
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun formatReadableBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var u = 0
        while (v >= 1024 && u < units.lastIndex) {
            v /= 1024.0
            u++
        }
        return if (u == 0) "${bytes} B" else "%.1f %s".format(v, units[u])
    }
}

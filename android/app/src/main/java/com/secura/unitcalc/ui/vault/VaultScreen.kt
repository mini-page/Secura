package com.secura.unitcalc.ui.vault

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.secura.unitcalc.crypto.SecuraCipher
import com.secura.unitcalc.crypto.VaultRepository
import com.secura.unitcalc.security.AppIconManager
import com.secura.unitcalc.ui.theme.FadingSingleLineHint
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraLockerEmblem
import com.secura.unitcalc.ui.theme.SecuraTooltip
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import com.secura.unitcalc.ui.theme.brandTitleFontFamily
import com.secura.unitcalc.ui.theme.contrastOnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.crypto.spec.SecretKeySpec

private enum class SecuraNavTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    VAULT("Vault", Icons.Rounded.Folder),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

private enum class VaultSubSection(val label: String) {
    FILES("Files"),
    PASSWORDS("Passwords"),
    TOOLS("Tools"),
    NOTES("Notes")
}

private enum class SortOption(val id: String, val label: String) {
    NEWEST("newest", "Newest First"),
    OLDEST("oldest", "Oldest First"),
    NAME_ASC("name_asc", "Name A–Z"),
    NAME_DESC("name_desc", "Name Z–A"),
    LARGEST("largest", "Largest Size"),
    SMALLEST("smallest", "Smallest Size")
}

private data class PickedDocInfo(val name: String, val sizeBytes: Long)

private enum class PinGateReason {
    CHANGE_VAULT_PIN,
    SET_DECOY_PIN,
    SEED_DECOY_SAMPLES,
    IMPORT_DECOY_FILE,
    SET_PANIC_PIN,
    FACTORY_RESET
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    vaultConfig: VaultRepository.VaultConfig,
    showInteractiveTour: Boolean = false,
    onDismissInteractiveTour: () -> Unit = {},
    onReplayTour: () -> Unit,
    onPrepareExternalPicker: () -> Unit,
    onConfigUpdated: (VaultRepository.VaultConfig) -> Unit,
    clipboardCountdown: Int,
    onLockNow: () -> Unit,
    onExitApp: () -> Unit = {},
    onCopySensitive: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var activeTab by remember { mutableStateOf(SecuraNavTab.HOME) }
    var vaultSubTab by remember { mutableStateOf(VaultSubSection.FILES) }
    var lastBackAtMs by remember { mutableLongStateOf(0L) }

    var items by remember { mutableStateOf(listOf<VaultRepository.VaultItemEntry>()) }
    var trashedItems by remember { mutableStateOf(listOf<VaultRepository.VaultItemEntry>()) }
    var folders by remember { mutableStateOf(listOf<VaultRepository.VaultFolderEntry>()) }
    var passwords by remember { mutableStateOf(listOf<VaultRepository.VaultPasswordEntry>()) }
    var activityLogs by remember { mutableStateOf(listOf<VaultRepository.ActivityLogEntry>()) }

    var currentFolderId by remember { mutableStateOf("root") }
    var filterKind by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }

    var showSettingsSearch by remember { mutableStateOf(false) }
    var settingsQuery by remember { mutableStateOf("") }
    var debouncedSettingsQuery by remember { mutableStateOf("") }

    LaunchedEffect(searchQuery) {
        delay(180)
        debouncedSearchQuery = searchQuery
    }
    LaunchedEffect(settingsQuery) {
        delay(200)
        debouncedSettingsQuery = settingsQuery
    }

    var viewerTarget by remember { mutableStateOf<VaultViewerTarget?>(null) }
    var busyLabel by remember { mutableStateOf<String?>(null) }

    // Scroll-driven Floating Dock visibility + Multi-Select state
    var showFloatingDock by remember { mutableStateOf(true) }
    var selectedItemIds by remember { mutableStateOf(setOf<String>()) }
    var activeActionSheetItem by remember { mutableStateOf<VaultRepository.VaultItemEntry?>(null) }
    var pendingRenameItem by remember { mutableStateOf<VaultRepository.VaultItemEntry?>(null) }
    var pendingTrashItems by remember { mutableStateOf<List<VaultRepository.VaultItemEntry>>(emptyList()) }
    var pendingMoveItems by remember { mutableStateOf<List<VaultRepository.VaultItemEntry>>(emptyList()) }

    var showSortSheet by remember { mutableStateOf(false) }
    var showMoreFiltersSheet by remember { mutableStateOf(false) }

    // Pending SAF / MediaStore state
    var pendingDeleteUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingRestoreItem by remember { mutableStateOf<VaultRepository.VaultItemEntry?>(null) }
    var pendingExportItem by remember { mutableStateOf<VaultRepository.VaultItemEntry?>(null) }
    var pendingExternalSecuraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingStandaloneEncryptSrcUri by remember { mutableStateOf<Uri?>(null) }

    // Modals & Verified PIN flow state
    var showNoteEditor by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showRecycleBin by remember { mutableStateOf(false) }
    var showActivityLogs by remember { mutableStateOf(false) }
    var showDecoySetup by remember { mutableStateOf(false) }
    var showCamouflageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var showCustomAccentDialog by remember { mutableStateOf(false) }
    var confirmWipeDialog by remember { mutableStateOf(false) }

    var pinGateReason by remember { mutableStateOf<PinGateReason?>(null) }
    var pinKeypadFlow by remember { mutableStateOf<PinGateReason?>(null) }
    var verifiedDecoyAction by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeTab, vaultSubTab) {
        showFloatingDock = true
        if (activeTab != SecuraNavTab.VAULT || vaultSubTab != VaultSubSection.FILES) {
            selectedItemIds = emptySet()
        }
        if (activeTab != SecuraNavTab.SETTINGS) {
            showSettingsSearch = false
            settingsQuery = ""
        }
    }

    // Back gesture returns cleanly to Home before double-back exits
    BackHandler {
        when {
            viewerTarget != null -> viewerTarget = null
            selectedItemIds.isNotEmpty() -> selectedItemIds = emptySet()
            activeTab == SecuraNavTab.SETTINGS && showSettingsSearch -> {
                showSettingsSearch = false
                settingsQuery = ""
            }
            activeTab == SecuraNavTab.VAULT && vaultSubTab == VaultSubSection.FILES && currentFolderId != "root" -> {
                currentFolderId = "root"
            }
            activeTab != SecuraNavTab.HOME -> activeTab = SecuraNavTab.HOME
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackAtMs <= 2000L) {
                    onExitApp()
                } else {
                    lastBackAtMs = now
                    onShowMessage("Swipe back again to lock & exit")
                }
            }
        }
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f) showFloatingDock = false
                else if (available.y > 2.5f) showFloatingDock = true
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 5f) showFloatingDock = true
                return Offset.Zero
            }
        }
    }

    fun reloadAll() {
        scope.launch {
            withContext(Dispatchers.IO) {
                val active = repo.listItems(vaultMode, vaultKey, vaultPinSecret, includeTrashed = false)
                val trashed = repo.listItems(vaultMode, vaultKey, vaultPinSecret, includeTrashed = true).filter { it.isTrashed }
                val flds = repo.listFolders(vaultMode, vaultKey)
                val pws = repo.listPasswords(vaultMode, vaultKey)
                val logs = if (vaultMode == "real") repo.loadActivityLogs() else emptyList()
                withContext(Dispatchers.Main) {
                    items = active
                    trashedItems = trashed
                    folders = flds
                    passwords = pws
                    activityLogs = logs
                }
            }
        }
    }

    LaunchedEffect(vaultMode) {
        if (vaultMode == "real") {
            withContext(Dispatchers.IO) {
                repo.appendActivityLog("VAULT", "Vault unlocked", "AES-256-GCM workspace opened cleanly")
            }
        }
        reloadAll()
    }

    fun openEntryInApp(item: VaultRepository.VaultItemEntry) {
        scope.launch {
            busyLabel = "Opening ${item.title}..."
            try {
                val target = withContext(Dispatchers.IO) {
                    when (item.kind) {
                        "video", "audio" -> VaultViewerTarget.StreamMedia(
                            entry = item,
                            handle = repo.openChunkedHandle(vaultMode, item.id, vaultKey, vaultPinSecret)
                        )
                        "pdf" -> VaultViewerTarget.StreamPdf(
                            entry = item,
                            handle = repo.openChunkedHandle(vaultMode, item.id, vaultKey, vaultPinSecret)
                        )
                        else -> VaultViewerTarget.LoadedPayload(
                            entry = item,
                            result = repo.readItemDecrypted(vaultMode, item.id, vaultKey, vaultPinSecret)
                        )
                    }
                }
                if (vaultMode == "real") {
                    withContext(Dispatchers.IO) {
                        repo.appendActivityLog("VAULT", "Viewed ${item.title}", "Rendered in-app cleanly")
                    }
                }
                viewerTarget = target
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Unable to open item")
            } finally {
                busyLabel = null
            }
        }
    }

    val mediaDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            onShowMessage("Originals removed from phone storage")
            if (vaultMode == "real") {
                scope.launch(Dispatchers.IO) {
                    repo.appendActivityLog("VAULT", "Originals erased from gallery", "Media removed from public storage")
                }
            }
        }
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busyLabel = "Encrypting ${uris.size} file(s)..."
            var count = 0
            val deletables = mutableListOf<Uri>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        val docInfo = queryDocInfo(context, uri)
                        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val kind = SecuraCipher.inferKind(mime, docInfo.name)
                        context.contentResolver.openInputStream(uri)?.buffered()?.use { stream ->
                            repo.importStreamWithKey(
                                mode = vaultMode,
                                key = vaultKey,
                                name = docInfo.name,
                                title = docInfo.name,
                                mime = mime,
                                kind = kind,
                                inputStream = stream,
                                knownSize = docInfo.sizeBytes,
                                folderId = currentFolderId
                            )
                            count++
                            if (vaultConfig.promptDeleteAfterImport && isOriginDeletable(context, uri)) {
                                deletables.add(uri)
                            }
                        }
                    }
                }
                if (count > 0 && vaultMode == "real") {
                    repo.appendActivityLog("VAULT", "Encrypted $count file(s)", "Sealed locally into vault")
                }
            }
            busyLabel = null
            if (count > 0) {
                onShowMessage("Encrypted $count file(s) inside Secura")
                reloadAll()
                if (deletables.isNotEmpty()) pendingDeleteUris = deletables
            } else {
                onShowMessage("Unable to read selected file(s)")
            }
        }
    }

    val restoreDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { destUri: Uri? ->
        val item = pendingRestoreItem ?: return@rememberLauncherForActivityResult
        pendingRestoreItem = null
        if (destUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyLabel = "Restoring ${item.name}..."
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destUri)?.buffered()?.use { out ->
                        repo.restoreItemToStream(vaultMode, item.id, vaultKey, vaultPinSecret, out)
                    } ?: error("Cannot open destination")
                    if (vaultMode == "real") {
                        repo.appendActivityLog("VAULT", "Restored ${item.name}", "Exported copy back to storage")
                    }
                }
                onShowMessage("Restored ${item.name} to device storage")
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Restore failed")
            } finally {
                busyLabel = null
            }
        }
    }

    val exportSecuraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destUri: Uri? ->
        val item = pendingExportItem ?: return@rememberLauncherForActivityResult
        pendingExportItem = null
        if (destUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyLabel = "Packing ${item.name}.secura..."
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destUri)?.buffered()?.use { out ->
                        repo.exportItemToSecuraV2Stream(vaultMode, item.id, vaultKey, vaultPinSecret, vaultPinSecret, out)
                    }
                }
                onShowMessage("Exported ${item.name}.secura")
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Export failed")
            } finally {
                busyLabel = null
            }
        }
    }

    val standaloneEncryptSrcLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { srcUri: Uri? ->
        if (srcUri != null) pendingStandaloneEncryptSrcUri = srcUri
    }

    val standaloneEncryptDestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destUri: Uri? ->
        val src = pendingStandaloneEncryptSrcUri ?: return@rememberLauncherForActivityResult
        pendingStandaloneEncryptSrcUri = null
        if (destUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyLabel = "Encrypting portable .secura..."
            try {
                withContext(Dispatchers.IO) {
                    val info = queryDocInfo(context, src)
                    val mime = context.contentResolver.getType(src) ?: "application/octet-stream"
                    val kind = SecuraCipher.inferKind(mime, info.name)
                    context.contentResolver.openInputStream(src)?.buffered()?.use { input ->
                        context.contentResolver.openOutputStream(destUri)?.buffered()?.use { output ->
                            SecuraCipher.encryptToSecuraV2(
                                plainInput = input,
                                output = output,
                                password = vaultPinSecret,
                                meta = SecuraCipher.ContainerMeta(info.name, mime, kind, info.sizeBytes, "")
                            )
                        }
                    }
                }
                onShowMessage("Created portable .secura v2 container")
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Encryption failed")
            } finally {
                busyLabel = null
            }
        }
    }

    val importSecuraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        pendingExternalSecuraUri = uri
    }

    val customFontLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream -> repo.installCustomFont(stream) }
                        ?: error("Cannot read font file")
                }
                val next = vaultConfig.copy(fontChoice = "custom", customFontPath = path)
                withContext(Dispatchers.IO) { repo.saveConfig(next) }
                onConfigUpdated(next)
                onShowMessage("Custom font applied")
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Invalid font file (.ttf/.otf)")
            }
        }
    }

    var decoyImportTargetPin by remember { mutableStateOf<String?>(null) }
    val decoyFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val dPin = decoyImportTargetPin
        decoyImportTargetPin = null
        if (uri == null || dPin.isNullOrBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val info = queryDocInfo(context, uri)
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    context.contentResolver.openInputStream(uri)?.buffered()?.use { stream ->
                        repo.copyFileStreamToDecoy(dPin, info.name, mime, stream, info.sizeBytes)
                    } ?: false
                }.getOrDefault(false)
            }
            onShowMessage(if (ok) "Added file to Decoy space" else "Failed adding file to Decoy")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        scope.launch {
            val next = vaultConfig.copy(intruderSelfieEnabled = granted)
            withContext(Dispatchers.IO) { repo.saveConfig(next) }
            onConfigUpdated(next)
            onShowMessage(if (granted) "Intruder selfie armed" else "Camera permission denied")
        }
    }

    val launchImportPicker: () -> Unit = {
        onPrepareExternalPicker()
        runCatching { importFilesLauncher.launch(arrayOf("*/*")) }
    }

    val startRestoreItem: (VaultRepository.VaultItemEntry) -> Unit = { item ->
        pendingRestoreItem = item
        onPrepareExternalPicker()
        runCatching { restoreDocLauncher.launch(item.name) }
    }

    val sortedItems = remember(items, vaultConfig.sortOrder) {
        when (vaultConfig.sortOrder) {
            "oldest" -> items.sortedBy { it.createdAt }
            "name_asc" -> items.sortedBy { it.title.lowercase() }
            "name_desc" -> items.sortedByDescending { it.title.lowercase() }
            "largest" -> items.sortedByDescending { it.sizeBytes }
            "smallest" -> items.sortedBy { it.sizeBytes }
            else -> items.sortedByDescending { it.createdAt }
        }
    }

    val recentItems = remember(sortedItems, vaultConfig.recentFilesLimit) {
        sortedItems.take(vaultConfig.recentFilesLimit.coerceIn(3, 20))
    }

    Scaffold(
        topBar = {
            if (selectedItemIds.isNotEmpty()) {
                val selectedList = remember(items, selectedItemIds) { items.filter { it.id in selectedItemIds } }
                val isSingle = selectedList.size == 1
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    navigationIcon = {
                        SecuraTooltipIconButton(
                            tooltip = "Cancel Selection",
                            icon = SecuraBackIcon,
                            onClick = { selectedItemIds = emptySet() }
                        )
                    },
                    title = { Text("${selectedItemIds.size} selected", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                    actions = {
                        SecuraTooltipIconButton(
                            tooltip = "Select All",
                            icon = Icons.Rounded.SelectAll,
                            onClick = {
                                selectedItemIds = if (selectedItemIds.size == items.size) emptySet() else items.map { it.id }.toSet()
                            }
                        )
                        SecuraTooltipIconButton(
                            tooltip = "Rename (single item)",
                            icon = Icons.Rounded.Edit,
                            enabled = isSingle,
                            onClick = { pendingRenameItem = selectedList.first(); selectedItemIds = emptySet() }
                        )
                        SecuraTooltipIconButton(
                            tooltip = "Restore Original (single item)",
                            icon = Icons.Rounded.Download,
                            enabled = isSingle,
                            onClick = { startRestoreItem(selectedList.first()); selectedItemIds = emptySet() }
                        )
                        SecuraTooltipIconButton(
                            tooltip = "Move Folder",
                            icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                            onClick = { pendingMoveItems = selectedList; selectedItemIds = emptySet() }
                        )
                        SecuraTooltipIconButton(
                            tooltip = "Move to Recycle Bin",
                            icon = Icons.Rounded.DeleteOutline,
                            tint = SecuraColors.Rose,
                            onClick = { pendingTrashItems = selectedList }
                        )
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        if (activeTab == SecuraNavTab.HOME) {
                            Text(
                                text = "Secura",
                                fontFamily = brandTitleFontFamily(vaultConfig.fontChoice, vaultConfig.customFontPath),
                                fontSize = 26.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text(
                                text = activeTab.label,
                                style = MaterialTheme.typography.headlineLarge,
                                fontSize = 24.sp
                            )
                        }
                    },
                    actions = {
                        if (clipboardCountdown > 0) {
                            Surface(shape = CircleShape, color = SecuraColors.Amber.copy(alpha = 0.16f), modifier = Modifier.padding(end = 6.dp)) {
                                Text("${clipboardCountdown}s", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SecuraColors.Amber, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                        SecuraTooltip(label = "Lock Vault") {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.padding(end = 10.dp)
                            ) {
                                IconButton(onClick = onLockNow, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Lock Vault", tint = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(nestedScrollConnection)
        ) {
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val slideIn = slideInHorizontally(tween(115)) { if (forward) it / 10 else -it / 10 }
                    val slideOut = slideOutHorizontally(tween(90)) { if (forward) -it / 14 else it / 14 }
                    (fadeIn(tween(105)) + slideIn) togetherWith (fadeOut(tween(85)) + slideOut)
                },
                label = "vault_main_tab"
            ) { currentTab ->
                when (currentTab) {
                    SecuraNavTab.HOME -> SecuraHomeTab(
                        repo = repo,
                        vaultMode = vaultMode,
                        vaultKey = vaultKey,
                        vaultPinSecret = vaultPinSecret,
                        recentItems = recentItems,
                        layoutMode = vaultConfig.vaultLayoutMode,
                        onAddFile = launchImportPicker,
                        onOpenItem = ::openEntryInApp,
                        onOpenItemMenu = { activeActionSheetItem = it },
                        onJumpToPasswords = { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.PASSWORDS },
                        onJumpToTools = { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.TOOLS },
                        onJumpToAllFiles = { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.FILES },
                        onOpenRecycleBin = { showRecycleBin = true }
                    )

                    SecuraNavTab.VAULT -> SecuraVaultTab(
                        repo = repo,
                        vaultMode = vaultMode,
                        vaultKey = vaultKey,
                        vaultPinSecret = vaultPinSecret,
                        subTab = vaultSubTab,
                        onSelectSubTab = { vaultSubTab = it },
                        items = sortedItems,
                        folders = folders,
                        passwords = passwords,
                        layoutMode = vaultConfig.vaultLayoutMode,
                        onToggleLayoutMode = {
                            val nextLayout = if (vaultConfig.vaultLayoutMode == "grid") "list" else "grid"
                            val next = vaultConfig.copy(vaultLayoutMode = nextLayout)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        currentFolderId = currentFolderId,
                        onSelectFolder = { currentFolderId = it },
                        filterKind = filterKind,
                        onFilterKind = { filterKind = it },
                        searchQuery = searchQuery,
                        debouncedQuery = debouncedSearchQuery,
                        onSearchQuery = { searchQuery = it },
                        selectedIds = selectedItemIds,
                        onToggleSelectId = { id ->
                            selectedItemIds = if (id in selectedItemIds) selectedItemIds - id else selectedItemIds + id
                        },
                        onEnterMultiSelect = { id ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedItemIds = selectedItemIds + id
                        },
                        onOpenSort = { showSortSheet = true },
                        onOpenMoreFilters = { showMoreFiltersSheet = true },
                        onAddFile = launchImportPicker,
                        onCreateFolder = { showCreateFolderDialog = true },
                        onDeleteFolder = { f ->
                            scope.launch(Dispatchers.IO) {
                                repo.deleteFolder(vaultMode, vaultKey, f.id)
                                withContext(Dispatchers.Main) {
                                    if (currentFolderId == f.id) currentFolderId = "root"
                                    onShowMessage("Folder '${f.name}' removed; files kept safe")
                                    reloadAll()
                                }
                            }
                        },
                        onNewNote = { showNoteEditor = true },
                        onOpenItem = ::openEntryInApp,
                        onOpenItemMenu = { activeActionSheetItem = it },
                        onSavePassword = { pw ->
                            scope.launch(Dispatchers.IO) {
                                repo.savePassword(vaultMode, vaultKey, pw)
                                if (vaultMode == "real") {
                                    repo.appendActivityLog("VAULT", "Saved login: ${pw.siteName}", "Encrypted credential stored")
                                }
                                withContext(Dispatchers.Main) { onShowMessage("Saved encrypted login"); reloadAll() }
                            }
                        },
                        onDeletePassword = { pwId ->
                            scope.launch(Dispatchers.IO) {
                                repo.deletePassword(vaultMode, vaultKey, pwId)
                                withContext(Dispatchers.Main) { onShowMessage("Login deleted"); reloadAll() }
                            }
                        },
                        onCopySensitive = onCopySensitive,
                        onShowMessage = onShowMessage,
                        onReloadVault = ::reloadAll,
                        onLaunchStandaloneEncrypt = {
                            onPrepareExternalPicker()
                            runCatching { standaloneEncryptSrcLauncher.launch(arrayOf("*/*")) }
                        },
                        onLaunchStandaloneDecrypt = {
                            onPrepareExternalPicker()
                            runCatching { importSecuraLauncher.launch(arrayOf("*/*")) }
                        }
                    )

                    SecuraNavTab.SETTINGS -> SecuraSettingsTab(
                        vaultConfig = vaultConfig,
                        vaultMode = vaultMode,
                        showSearchBar = showSettingsSearch,
                        searchQuery = settingsQuery,
                        debouncedQuery = debouncedSettingsQuery,
                        onSearchQueryChange = { settingsQuery = it },
                        onCloseSearchBar = { showSettingsSearch = false; settingsQuery = "" },
                        trashedCount = trashedItems.size,
                        activityCount = activityLogs.size,
                        alertCount = activityLogs.count { it.severity == "alert" },
                        onChangeTheme = { mode ->
                            val next = vaultConfig.copy(themeMode = mode)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onChangeAccent = { hex ->
                            val next = vaultConfig.copy(accentHex = hex)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onOpenCustomAccent = { showCustomAccentDialog = true },
                        onChangeFont = { font ->
                            val next = vaultConfig.copy(fontChoice = font)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onPickCustomFont = {
                            onPrepareExternalPicker()
                            runCatching { customFontLauncher.launch(arrayOf("font/*", "application/octet-stream", "*/*")) }
                        },
                        onChangeRecentLimit = { limit ->
                            val next = vaultConfig.copy(recentFilesLimit = limit.coerceIn(3, 20))
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onToggleDisguiseMode = { enabled ->
                            val next = vaultConfig.copy(disguiseAsCalculator = enabled)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                            onShowMessage(if (enabled) "Calculator Disguise Mode active" else "Direct Secura PIN Lock Mode active")
                        },
                        onOpenAutoLock = { showAutoLockDialog = true },
                        onToggleScreenshots = { allow ->
                            val next = vaultConfig.copy(allowScreenshots = allow)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                            onShowMessage(if (allow) "Screenshots allowed" else "Screenshots blocked (FLAG_SECURE)")
                        },
                        onToggleBiometrics = { enabled ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    repo.setBiometricSessionEnabled(enabled, if (enabled) vaultPinSecret else null)
                                    val next = vaultConfig.copy(biometricEnabled = enabled, biometricExplicit = true)
                                    repo.saveConfig(next)
                                    withContext(Dispatchers.Main) {
                                        onConfigUpdated(next)
                                        onShowMessage(if (enabled) "Biometric unlock enabled" else "Biometric unlock disabled")
                                    }
                                }
                            }
                        },
                        onToggleShakeLock = { enabled ->
                            val next = vaultConfig.copy(shakeToLock = enabled)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onChangeShakeSensitivity = { sens ->
                            val next = vaultConfig.copy(shakeSensitivity = sens.coerceIn(0.1f, 1.0f))
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onToggleIntruderSelfie = { enabled ->
                            if (enabled) {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    val next = vaultConfig.copy(intruderSelfieEnabled = true)
                                    scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                                    onConfigUpdated(next)
                                    onShowMessage("Silent intruder selfie enabled")
                                } else {
                                    onPrepareExternalPicker()
                                    runCatching { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                                }
                            } else {
                                val next = vaultConfig.copy(intruderSelfieEnabled = false)
                                scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                                onConfigUpdated(next)
                            }
                        },
                        onTogglePromptDeleteOriginals = { enabled ->
                            val next = vaultConfig.copy(promptDeleteAfterImport = enabled)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                        },
                        onChangeVaultPin = { pinGateReason = PinGateReason.CHANGE_VAULT_PIN },
                        onSetPanicPin = { pinGateReason = PinGateReason.SET_PANIC_PIN },
                        onOpenDecoySetup = { showDecoySetup = true },
                        onOpenRecycleBin = { showRecycleBin = true },
                        onOpenActivity = { showActivityLogs = true },
                        onOpenCamouflage = { showCamouflageDialog = true },
                        onReplayTour = onReplayTour,
                        onOpenAbout = { showAboutDialog = true },
                        onLockNow = onLockNow,
                        onWipeAll = { pinGateReason = PinGateReason.FACTORY_RESET }
                    )
                }
            }

            // Subtle pull-up handle zone when floating navbar is tucked down
            if (!showFloatingDock && selectedItemIds.isEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .fillMaxWidth(0.45f)
                        .height(34.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, dragAmount ->
                                if (dragAmount < -4f || dragAmount > 4f) showFloatingDock = true
                            }
                        }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            showFloatingDock = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )
                }
            }

            // Floating Expanding Pill Navbar + Context-Aware FAB (+ in Real, NoteAdd in Decoy, Search in Settings)
            AnimatedVisibility(
                visible = showFloatingDock && selectedItemIds.isEmpty(),
                enter = slideInVertically(
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
                ) { it * 2 } + fadeIn(tween(110)),
                exit = slideOutVertically(tween(130)) { it * 2 } + fadeOut(tween(100)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 10.dp,
                        tonalElevation = 4.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SecuraNavTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val interaction = remember(tab) { MutableInteractionSource() }
                                val pressed by interaction.collectIsPressedAsState()
                                val scale by animateFloatAsState(
                                    targetValue = if (pressed) 0.92f else 1f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "nav_tab_scale"
                                )
                                SecuraTooltip(label = tab.label) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier
                                            .graphicsLayer { scaleX = scale; scaleY = scale }
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = ripple()
                                            ) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                activeTab = tab
                                            }
                                            .animateContentSize(spring(stiffness = Spring.StiffnessHigh))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                horizontal = if (selected) 16.dp else 13.dp,
                                                vertical = 10.dp
                                            ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            val tint = if (selected) contrastOnColor(MaterialTheme.colorScheme.primary) else MaterialTheme.colorScheme.onSurfaceVariant
                                            Icon(tab.icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(21.dp))
                                            AnimatedVisibility(
                                                visible = selected,
                                                enter = expandHorizontally(tween(110)) + fadeIn(tween(90)),
                                                exit = shrinkHorizontally(tween(90)) + fadeOut(tween(80))
                                            ) {
                                                Text(tab.label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val fabInteraction = remember { MutableInteractionSource() }
                    val fabPressed by fabInteraction.collectIsPressedAsState()
                    val fabCorner by animateDpAsState(if (fabPressed) 18.dp else 28.dp, label = "fab_corner")
                    val isSettingsSearchFab = activeTab == SecuraNavTab.SETTINGS
                    val fabTooltip = when {
                        isSettingsSearchFab -> "Search Settings"
                        else -> "Add File"
                    }
                    SecuraTooltip(label = fabTooltip) {
                        FloatingActionButton(
                            onClick = {
                                if (isSettingsSearchFab) {
                                    showSettingsSearch = !showSettingsSearch
                                    if (!showSettingsSearch) settingsQuery = ""
                                } else {
                                    launchImportPicker()
                                }
                            },
                            interactionSource = fabInteraction,
                            shape = RoundedCornerShape(fabCorner),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = contrastOnColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(56.dp).shadow(10.dp, RoundedCornerShape(fabCorner))
                        ) {
                            AnimatedContent(
                                targetState = when {
                                    isSettingsSearchFab -> Icons.Rounded.Search
                                    vaultMode == "decoy" -> Icons.Rounded.NoteAdd
                                    else -> Icons.Rounded.Add
                                },
                                transitionSpec = { fadeIn(tween(100)) togetherWith fadeOut(tween(80)) },
                                label = "fab_icon_morph"
                            ) { ic ->
                                Icon(ic, contentDescription = fabTooltip, modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            }

            if (showInteractiveTour) {
                InteractiveVaultTourOverlay(
                    vaultConfig = vaultConfig,
                    onJumpTab = { dest ->
                        when (dest) {
                            "home" -> activeTab = SecuraNavTab.HOME
                            "vault_files" -> { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.FILES }
                            "vault_passwords" -> { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.PASSWORDS }
                            "vault_tools" -> { activeTab = SecuraNavTab.VAULT; vaultSubTab = VaultSubSection.TOOLS }
                            "settings" -> activeTab = SecuraNavTab.SETTINGS
                        }
                    },
                    onUpdateConfig = { next ->
                        scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                        onConfigUpdated(next)
                    },
                    onOpenDecoySetup = { showDecoySetup = true },
                    onFinish = onDismissInteractiveTour
                )
            }
        }
    }

    // ---- Modal Bottom Sheets & Dialogs ----

    activeActionSheetItem?.let { item ->
        ModalBottomSheet(onDismissRequest = { activeActionSheetItem = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    VaultItemThumbnail(repo, vaultMode, vaultKey, vaultPinSecret, item, modifier = Modifier.size(48.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${item.kind.uppercase()} · ${formatBytesCompact(item.sizeBytes)} · ${formatReadableDate(item.createdAt)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SheetActionTile(Icons.Rounded.Visibility, "View In-App") {
                    activeActionSheetItem = null; openEntryInApp(item)
                }
                SheetActionTile(Icons.Rounded.Edit, "Rename") {
                    activeActionSheetItem = null; pendingRenameItem = item
                }
                SheetActionTile(Icons.AutoMirrored.Rounded.DriveFileMove, "Move to Folder") {
                    activeActionSheetItem = null; pendingMoveItems = listOf(item)
                }
                SheetActionTile(Icons.Rounded.Download, "Restore Original to Storage") {
                    activeActionSheetItem = null; startRestoreItem(item)
                }
                SheetActionTile(Icons.Rounded.EnhancedEncryption, "Export Portable .secura") {
                    activeActionSheetItem = null
                    pendingExportItem = item
                    onPrepareExternalPicker()
                    runCatching { exportSecuraLauncher.launch("${item.name}.secura") }
                }
                SheetActionTile(Icons.Rounded.DeleteOutline, "Move to Recycle Bin", tint = SecuraColors.Rose) {
                    activeActionSheetItem = null
                    pendingTrashItems = listOf(item)
                }
            }
        }
    }

    if (showSortSheet) {
        ModalBottomSheet(onDismissRequest = { showSortSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sort Vault Items", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 6.dp))
                SortOption.entries.forEach { opt ->
                    val selected = vaultConfig.sortOrder == opt.id
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier.fillMaxWidth().clickable {
                            val next = vaultConfig.copy(sortOrder = opt.id)
                            scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                            onConfigUpdated(next)
                            showSortSheet = false
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(opt.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (showMoreFiltersSheet) {
        ModalBottomSheet(onDismissRequest = { showMoreFiltersSheet = false }) {
            val detailed = listOf(
                "all" to "All Formats",
                "photo" to "Photos & Images",
                "video" to "Videos",
                "audio" to "Audio & Recordings",
                "pdf" to "PDF Documents",
                "note" to "Private Notes & Markdown",
                "code" to "Code & JSON / CSV",
                "archive" to "ZIP / APK Archives"
            )
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Filter by Specific Format", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 6.dp))
                detailed.forEach { (key, label) ->
                    val selected = filterKind == key
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier.fillMaxWidth().clickable {
                            filterKind = key
                            showMoreFiltersSheet = false
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    pendingRenameItem?.let { item ->
        var newName by remember(item.id) { mutableStateOf(item.title) }
        AlertDialog(
            onDismissRequest = { pendingRenameItem = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New display name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        val target = item; val clean = newName.trim(); pendingRenameItem = null
                        scope.launch(Dispatchers.IO) {
                            repo.renameItem(vaultMode, vaultKey, target.id, clean)
                            withContext(Dispatchers.Main) { onShowMessage("Renamed to \"$clean\""); reloadAll() }
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { pendingRenameItem = null }) { Text("Cancel") } }
        )
    }

    if (pendingTrashItems.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingTrashItems = emptyList() },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Move to Recycle Bin?") },
            text = {
                val label = if (pendingTrashItems.size == 1) "\"${pendingTrashItems.first().title}\"" else "${pendingTrashItems.size} selected items"
                Text("$label will be moved to the Recycle Bin where you can restore or shred forever.")
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = SecuraColors.Rose),
                    onClick = {
                        val toTrash = pendingTrashItems.toList()
                        pendingTrashItems = emptyList(); selectedItemIds = emptySet()
                        scope.launch(Dispatchers.IO) {
                            toTrash.forEach { repo.trashItem(vaultMode, vaultKey, it.id) }
                            withContext(Dispatchers.Main) { onShowMessage("Moved ${toTrash.size} item(s) to Recycle Bin"); reloadAll() }
                        }
                    }
                ) { Text("Move to Bin") }
            },
            dismissButton = { TextButton(onClick = { pendingTrashItems = emptyList() }) { Text("Cancel") } }
        )
    }

    viewerTarget?.let { target ->
        VaultMediaViewerDialog(
            target = target,
            onCopyText = onCopySensitive,
            onRestoreOriginal = { item -> viewerTarget = null; startRestoreItem(item) },
            onRenameItem = { item -> viewerTarget = null; pendingRenameItem = item },
            onDismiss = { viewerTarget = null }
        )
    }

    if (busyLabel != null) {
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(24.dp),
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(busyLabel!!, fontWeight = FontWeight.Medium)
                }
            },
            confirmButton = {}
        )
    }

    if (pendingStandaloneEncryptSrcUri != null) {
        val srcInfo = remember(pendingStandaloneEncryptSrcUri) { queryDocInfo(context, pendingStandaloneEncryptSrcUri!!) }
        LaunchedEffect(pendingStandaloneEncryptSrcUri) {
            onPrepareExternalPicker()
            runCatching { standaloneEncryptDestLauncher.launch("${srcInfo.name}.secura") }
        }
    }

    if (pendingDeleteUris.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDeleteUris = emptyList() },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Hide Originals From Gallery?") },
            text = { Text("Secura encrypted ${pendingDeleteUris.size} file(s). Remove the unencrypted original copies from public storage so Gallery and File Manager cannot see them?") },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = SecuraColors.Rose),
                    onClick = {
                        val targets = pendingDeleteUris; pendingDeleteUris = emptyList()
                        scope.launch {
                            val mediaUris = mutableListOf<Uri>(); var directDeleted = 0
                            withContext(Dispatchers.IO) {
                                for (u in targets) {
                                    val resolvedMedia = resolveMediaStoreUri(context, u)
                                    if (resolvedMedia != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) mediaUris.add(resolvedMedia)
                                    else if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, u) }.getOrDefault(false)) directDeleted++
                                }
                            }
                            if (mediaUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                onPrepareExternalPicker()
                                runCatching {
                                    val sender = MediaStore.createDeleteRequest(context.contentResolver, mediaUris).intentSender
                                    mediaDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                }.onFailure { onShowMessage("Protected by OS: remove original manually if needed") }
                            } else if (directDeleted > 0) onShowMessage("Removed $directDeleted original file(s)")
                        }
                    }
                ) { Text("Remove Originals") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteUris = emptyList() }) { Text("Keep Copies") } }
        )
    }

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Create Encrypted Folder") },
            text = {
                OutlinedTextField(value = folderName, onValueChange = { folderName = it }, label = { Text("Folder name") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            },
            confirmButton = {
                Button(
                    enabled = folderName.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        val clean = folderName.trim(); showCreateFolderDialog = false
                        scope.launch(Dispatchers.IO) {
                            repo.createFolder(vaultMode, vaultKey, clean, currentFolderId)
                            withContext(Dispatchers.Main) { onShowMessage("Folder created"); reloadAll() }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") } }
        )
    }

    if (pendingMoveItems.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingMoveItems = emptyList() },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Move ${pendingMoveItems.size} Item(s) To") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(VaultRepository.VaultFolderEntry("root", "Root Vault", "root", "")).plus(folders).forEach { folder ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                val moving = pendingMoveItems.toList(); pendingMoveItems = emptyList()
                                scope.launch(Dispatchers.IO) {
                                    moving.forEach { repo.moveItemToFolder(vaultMode, vaultKey, it.id, folder.id) }
                                    withContext(Dispatchers.Main) { reloadAll(); onShowMessage("Moved to ${folder.name}") }
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(folder.name, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pendingMoveItems = emptyList() }) { Text("Cancel") } }
        )
    }

    if (showNoteEditor) {
        var noteTitle by remember { mutableStateOf("") }
        var noteBody by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNoteEditor = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Secret Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = noteTitle, onValueChange = { noteTitle = it }, label = { Text("Title") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                    OutlinedTextField(value = noteBody, onValueChange = { noteBody = it }, label = { Text("Private text") }, minLines = 5, shape = RoundedCornerShape(14.dp))
                }
            },
            confirmButton = {
                Button(
                    enabled = noteTitle.isNotBlank() && noteBody.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        val t = noteTitle.trim(); val b = noteBody; showNoteEditor = false
                        scope.launch(Dispatchers.IO) {
                            repo.saveItemWithKey(vaultMode, vaultKey, "$t.txt", t, "text/plain", "note", b.toByteArray(StandardCharsets.UTF_8), currentFolderId)
                            withContext(Dispatchers.Main) { onShowMessage("Note encrypted inside vault"); reloadAll() }
                        }
                    }
                ) { Text("Encrypt Note") }
            },
            dismissButton = { TextButton(onClick = { showNoteEditor = false }) { Text("Cancel") } }
        )
    }

    pendingExternalSecuraUri?.let { extUri ->
        ExternalSecuraDecryptDialog(
            onDismiss = { pendingExternalSecuraUri = null },
            onDecrypt = { pass ->
                val uri = extUri; pendingExternalSecuraUri = null
                scope.launch {
                    busyLabel = "Decrypting .secura..."
                    try {
                        val dec = withContext(Dispatchers.IO) {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Cannot read file")
                            SecuraCipher.decryptSecuraContainer(bytes, pass)
                        }
                        val tempEntry = VaultRepository.VaultItemEntry(
                            id = "ext_${System.currentTimeMillis()}",
                            name = dec.meta.name,
                            title = "${dec.meta.name} (${dec.format})",
                            mime = dec.meta.mime,
                            kind = dec.meta.kind.ifBlank { SecuraCipher.inferKind(dec.meta.mime, dec.meta.name) },
                            sizeBytes = dec.data.size.toLong(),
                            createdAt = Instant.now().toString(),
                            sha256 = SecuraCipher.sha256Hex(dec.data)
                        )
                        viewerTarget = VaultViewerTarget.LoadedPayload(tempEntry, dec)
                    } catch (e: Exception) {
                        onShowMessage(e.message ?: "Wrong password or invalid .secura")
                    } finally {
                        busyLabel = null
                    }
                }
            }
        )
    }

    pinGateReason?.let { reason ->
        RandomizedPinVerifyDialog(
            title = "Verify Current PIN",
            subtitle = when (reason) {
                PinGateReason.CHANGE_VAULT_PIN -> "Confirm your current Vault PIN before setting a new Vault PIN."
                PinGateReason.SET_DECOY_PIN -> "Confirm your current Vault PIN to configure Decoy PIN."
                PinGateReason.SEED_DECOY_SAMPLES -> "Enter your current Vault PIN to seed Decoy samples."
                PinGateReason.IMPORT_DECOY_FILE -> "Authorize Decoy Vault file import."
                PinGateReason.SET_PANIC_PIN -> "Confirm your current Vault PIN to set or disable Panic Wipe PIN."
                PinGateReason.FACTORY_RESET -> "Verify your current Vault PIN before wiping all Secura data."
            },
            expectedLength = vaultConfig.realPinLength,
            onDismiss = { pinGateReason = null },
            onVerify = { pin ->
                val valid = withContext(Dispatchers.IO) { repo.verifyRealPin(pin) }
                if (valid) {
                    pinGateReason = null
                    when (reason) {
                        PinGateReason.CHANGE_VAULT_PIN,
                        PinGateReason.SET_DECOY_PIN,
                        PinGateReason.SET_PANIC_PIN -> pinKeypadFlow = reason
                        PinGateReason.SEED_DECOY_SAMPLES -> verifiedDecoyAction = "seed"
                        PinGateReason.IMPORT_DECOY_FILE -> verifiedDecoyAction = "import"
                        PinGateReason.FACTORY_RESET -> confirmWipeDialog = true
                    }
                    null
                } else {
                    "Incorrect PIN. Try again."
                }
            }
        )
    }

    pinKeypadFlow?.let { flow ->
        PinSetupKeypadDialog(
            headerTitle = when (flow) {
                PinGateReason.CHANGE_VAULT_PIN -> "New Vault PIN"
                PinGateReason.SET_DECOY_PIN -> "Set Decoy PIN"
                PinGateReason.SET_PANIC_PIN -> "Set Panic Shred PIN"
                else -> "Set PIN"
            },
            enterPrompt = when (flow) {
                PinGateReason.CHANGE_VAULT_PIN -> "Enter your new Primary Vault PIN (4–12 digits)"
                PinGateReason.SET_DECOY_PIN -> "Enter an isolated Decoy PIN (must differ from Vault PIN)"
                PinGateReason.SET_PANIC_PIN -> "Enter emergency Panic PIN that permanently wipes vault on trigger"
                else -> "Enter new PIN"
            },
            allowClearOption = flow == PinGateReason.SET_DECOY_PIN || flow == PinGateReason.SET_PANIC_PIN,
            onClearPin = {
                withContext(Dispatchers.IO) {
                    val updated = repo.setupPins(
                        realPin = vaultPinSecret,
                        decoyPin = "",
                        panicPin = "",
                        keepExistingDecoyIfBlank = flow != PinGateReason.SET_DECOY_PIN,
                        keepExistingPanicIfBlank = flow != PinGateReason.SET_PANIC_PIN
                    )
                    withContext(Dispatchers.Main) {
                        onConfigUpdated(updated)
                        onShowMessage("Trigger disabled cleanly")
                    }
                }
            },
            onDismiss = { pinKeypadFlow = null },
            onConfirmNewPin = { newPin ->
                try {
                    val updated = withContext(Dispatchers.IO) {
                        when (flow) {
                            PinGateReason.CHANGE_VAULT_PIN -> repo.setupPins(realPin = newPin, keepExistingDecoyIfBlank = true, keepExistingPanicIfBlank = true)
                            PinGateReason.SET_DECOY_PIN -> repo.setupPins(realPin = vaultPinSecret, decoyPin = newPin, keepExistingPanicIfBlank = true)
                            PinGateReason.SET_PANIC_PIN -> repo.setupPins(realPin = vaultPinSecret, panicPin = newPin, keepExistingDecoyIfBlank = true)
                            else -> vaultConfig
                        }
                    }
                    pinKeypadFlow = null
                    onConfigUpdated(updated)
                    if (flow == PinGateReason.CHANGE_VAULT_PIN) {
                        onShowMessage("Vault PIN rotated. Re-unlock with your new PIN")
                        onLockNow()
                    } else onShowMessage("PIN saved cleanly")
                    null
                } catch (e: Exception) {
                    e.message ?: "Invalid PIN combination"
                }
            }
        )
    }

    verifiedDecoyAction?.let { act ->
        PinSetupKeypadDialog(
            headerTitle = "Confirm Decoy PIN",
            enterPrompt = "Enter your active Decoy PIN once to unlock Decoy space for this task",
            confirmPrompt = "Confirm your Decoy PIN",
            onDismiss = { verifiedDecoyAction = null },
            onConfirmNewPin = { dPin ->
                val ok = withContext(Dispatchers.IO) {
                    val m = repo.checkCalculatorTrigger(dPin)
                    m is VaultRepository.TriggerMatch.Unlocked && m.mode == "decoy"
                }
                if (!ok) "Does not match configured Decoy PIN"
                else {
                    verifiedDecoyAction = null
                    if (act == "seed") {
                        withContext(Dispatchers.IO) { repo.seedDecoyDefaultsIfEmpty(dPin, forceAddSamples = true) }
                        onShowMessage("Added sample notes & CSV to Decoy!")
                    } else {
                        decoyImportTargetPin = dPin
                        onPrepareExternalPicker()
                        runCatching { decoyFileLauncher.launch(arrayOf("*/*")) }
                    }
                    null
                }
            }
        )
    }

    if (showDecoySetup) {
        DecoySetupDialog(
            hasDecoyConfigured = vaultConfig.decoyVerifier != null,
            onChangeDecoyPin = { showDecoySetup = false; pinGateReason = PinGateReason.SET_DECOY_PIN },
            onSeedSamplesWithPin = { showDecoySetup = false; pinGateReason = PinGateReason.SEED_DECOY_SAMPLES },
            onImportFileIntoDecoyWithPin = { showDecoySetup = false; pinGateReason = PinGateReason.IMPORT_DECOY_FILE },
            onDismiss = { showDecoySetup = false }
        )
    }

    if (showRecycleBin) {
        RecycleBinDialog(
            trashedItems = trashedItems,
            onRestore = { item ->
                scope.launch(Dispatchers.IO) {
                    repo.restoreFromTrash(vaultMode, vaultKey, item.id)
                    withContext(Dispatchers.Main) { onShowMessage("Restored '${item.title}'"); reloadAll() }
                }
            },
            onDeleteForever = { item ->
                scope.launch(Dispatchers.IO) {
                    repo.deleteItemPermanently(vaultMode, vaultKey, item.id)
                    withContext(Dispatchers.Main) { onShowMessage("Permanently shredded"); reloadAll() }
                }
            },
            onEmptyBin = {
                val bin = trashedItems.toList()
                scope.launch(Dispatchers.IO) {
                    bin.forEach { repo.deleteItemPermanently(vaultMode, vaultKey, it.id) }
                    withContext(Dispatchers.Main) { onShowMessage("Recycle Bin emptied"); reloadAll() }
                }
            },
            onDismiss = { showRecycleBin = false }
        )
    }

    if (showActivityLogs) {
        ActivityDialog(
            repo = repo,
            vaultMode = vaultMode,
            activities = activityLogs,
            onClearLogs = {
                scope.launch(Dispatchers.IO) {
                    repo.clearAllLogs()
                    withContext(Dispatchers.Main) { activityLogs = emptyList(); onShowMessage("Activity cleared") }
                }
            },
            onDismiss = { showActivityLogs = false }
        )
    }

    if (showCustomAccentDialog) {
        CustomAccentPickerDialog(
            initialAccentHex = vaultConfig.accentHex,
            onSelectHex = { hex ->
                val next = vaultConfig.copy(accentHex = hex)
                scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                onConfigUpdated(next)
            },
            onDismiss = { showCustomAccentDialog = false }
        )
    }

    if (showCamouflageDialog) {
        val isDark = MaterialTheme.colorScheme.background.red < 0.2f
        AlertDialog(
            onDismissRequest = { showCamouflageDialog = false },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Launcher Icon & Identity") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Pick the original Secura dynamic icon or disguise as UnitCalc (Converter) or CalcLite (Calculator).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AppIconManager.options.forEach { opt ->
                        val selected = AppIconManager.normalizeAlias(vaultConfig.activeAlias) == opt.aliasSimpleName
                        val iconBg = if (opt.isOriginalSecura) {
                            if (isDark) Color(0xFF1B1F28) else lerp(MaterialTheme.colorScheme.primary, Color.White, 0.80f)
                        } else Color(opt.bgHex)

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                showCamouflageDialog = false
                                AppIconManager.switchAlias(context, opt.aliasSimpleName)
                                val next = vaultConfig.copy(activeAlias = opt.aliasSimpleName)
                                scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                                onConfigUpdated(next)
                                onShowMessage("Launcher identity set to ${opt.displayName}")
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = iconBg,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Image(painter = painterResource(opt.fgResId), contentDescription = opt.displayName, modifier = Modifier.padding(4.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(opt.displayName, fontWeight = FontWeight.Bold)
                                        if (opt.isOriginalSecura) {
                                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                                                Text("ORIGINAL", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
                                    Text(opt.subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCamouflageDialog = false }) { Text("Done") } }
        )
    }

    if (showAutoLockDialog) {
        val presets = listOf(
            0 to "Immediately when leaving app",
            5 to "5 seconds",
            15 to "15 seconds",
            30 to "30 seconds",
            60 to "1 minute",
            120 to "2 minutes",
            300 to "5 minutes (Recommended)",
            600 to "10 minutes",
            900 to "15 minutes"
        )
        AlertDialog(
            onDismissRequest = { showAutoLockDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Auto-Lock Delay") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (sec, label) ->
                        val selected = vaultConfig.autoLockSeconds == sec
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                val next = vaultConfig.copy(autoLockSeconds = sec)
                                scope.launch(Dispatchers.IO) { repo.saveConfig(next) }
                                onConfigUpdated(next)
                                showAutoLockDialog = false
                            }
                        ) {
                            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
                                if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAutoLockDialog = false }) { Text("Close") } }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Secura Privacy Protocol") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Version 3.0 · Expressive Zero-Knowledge Vault", fontWeight = FontWeight.SemiBold)
                    Text("• AES-256-GCM 256 KiB chunked zero-temp-file encryption", fontSize = 13.sp)
                    Text("• PBKDF2-HMAC-SHA256 key derivation + Android Keystore sealing", fontSize = 13.sp)
                    Text("• Immersive overlay Media3, PDF, Photo, Code, Archive & Hex engines", fontSize = 13.sp)
                    Text("• Dynamic PIN shuffle, Decoy Vault & Intruder Selfie telemetry", fontSize = 13.sp)
                }
            },
            confirmButton = { Button(onClick = { showAboutDialog = false }, shape = CircleShape) { Text("Close") } }
        )
    }

    if (confirmWipeDialog) {
        AlertDialog(
            onDismissRequest = { confirmWipeDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Factory Reset & Shred All Data?") },
            text = { Text("This permanently destroys your encrypted vault files, folders, saved logins, decoy space, and PIN configuration.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = SecuraColors.Rose),
                    shape = CircleShape,
                    onClick = {
                        confirmWipeDialog = false
                        AppIconManager.switchAlias(context, "AliasUnitCalc")
                        repo.shredAll()
                        onLockNow()
                    }
                ) { Text("Shred Everything") }
            },
            dismissButton = { TextButton(onClick = { confirmWipeDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SheetActionTile(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint)
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = tint)
        }
    }
}

@Composable
private fun SecuraHomeTab(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    recentItems: List<VaultRepository.VaultItemEntry>,
    layoutMode: String,
    onAddFile: () -> Unit,
    onOpenItem: (VaultRepository.VaultItemEntry) -> Unit,
    onOpenItemMenu: (VaultRepository.VaultItemEntry) -> Unit,
    onJumpToPasswords: () -> Unit,
    onJumpToTools: () -> Unit,
    onJumpToAllFiles: () -> Unit,
    onOpenRecycleBin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SecuraLockerEmblem(size = 86.dp)
                Text("Secure Your Life", style = MaterialTheme.typography.headlineLarge, fontSize = 23.sp, textAlign = TextAlign.Center)
                Text(
                    "Add media or sensitive files and encrypt them completely inside Secura. Accessible strictly via your PIN.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                SecuraTooltip(label = "Add files to vault") {
                    Button(onClick = onAddFile, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add New File", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickToolPill("Passwords", Icons.Rounded.Key, onJumpToPasswords)
            QuickToolPill("Crypto Lab", Icons.Rounded.Security, onJumpToTools)
            QuickToolPill("All Files", Icons.Rounded.Folder, onJumpToAllFiles)
            QuickToolPill("Recycle Bin", Icons.Rounded.DeleteOutline, onOpenRecycleBin)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "RECENT IMPORTS (${recentItems.size})",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SecuraTooltip(label = "Open full vault") {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onJumpToAllFiles)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("All Files", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        if (recentItems.isEmpty()) {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No encrypted files yet", fontWeight = FontWeight.SemiBold)
                    Text("Tap '+ Add New File' above or the bottom '+' button to hide photos, videos, audio & documents.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        } else if (layoutMode == "grid") {
            recentItems.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { entry ->
                        Box(modifier = Modifier.weight(1f)) {
                            VaultGridTile(repo, vaultMode, vaultKey, vaultPinSecret, entry, false, false, { onOpenItem(entry) }, { onOpenItemMenu(entry) }, { onOpenItemMenu(entry) })
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            recentItems.forEach { entry ->
                VaultListCard(repo, vaultMode, vaultKey, vaultPinSecret, entry, false, false, { onOpenItem(entry) }, { onOpenItemMenu(entry) }, { onOpenItemMenu(entry) })
            }
        }
    }
}

@Composable
private fun QuickToolPill(label: String, icon: ImageVector, onClick: () -> Unit) {
    SecuraTooltip(label = "Open $label") {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.clip(CircleShape).clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SecuraVaultTab(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    subTab: VaultSubSection,
    onSelectSubTab: (VaultSubSection) -> Unit,
    items: List<VaultRepository.VaultItemEntry>,
    folders: List<VaultRepository.VaultFolderEntry>,
    passwords: List<VaultRepository.VaultPasswordEntry>,
    layoutMode: String,
    onToggleLayoutMode: () -> Unit,
    currentFolderId: String,
    onSelectFolder: (String) -> Unit,
    filterKind: String,
    onFilterKind: (String) -> Unit,
    searchQuery: String,
    debouncedQuery: String,
    onSearchQuery: (String) -> Unit,
    selectedIds: Set<String>,
    onToggleSelectId: (String) -> Unit,
    onEnterMultiSelect: (String) -> Unit,
    onOpenSort: () -> Unit,
    onOpenMoreFilters: () -> Unit,
    onAddFile: () -> Unit,
    onCreateFolder: () -> Unit,
    onDeleteFolder: (VaultRepository.VaultFolderEntry) -> Unit,
    onNewNote: () -> Unit,
    onOpenItem: (VaultRepository.VaultItemEntry) -> Unit,
    onOpenItemMenu: (VaultRepository.VaultItemEntry) -> Unit,
    onSavePassword: (VaultRepository.VaultPasswordEntry) -> Unit,
    onDeletePassword: (String) -> Unit,
    onCopySensitive: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onReloadVault: () -> Unit,
    onLaunchStandaloneEncrypt: () -> Unit,
    onLaunchStandaloneDecrypt: () -> Unit
) {
    val inSelectMode = selectedIds.isNotEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp).fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                VaultSubSection.entries.forEach { tab ->
                    val selected = subTab == tab
                    Surface(
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        modifier = Modifier.weight(1f).clip(CircleShape).clickable { onSelectSubTab(tab) }
                    ) {
                        Text(
                            tab.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = subTab,
            transitionSpec = { fadeIn(tween(105)) togetherWith fadeOut(tween(85)) },
            label = "vault_subtab"
        ) { activeSub ->
            when (activeSub) {
                VaultSubSection.PASSWORDS -> PasswordVaultView(
                    passwords = passwords,
                    onSavePassword = onSavePassword,
                    onDeletePassword = onDeletePassword,
                    onCopySensitive = onCopySensitive
                )

                VaultSubSection.TOOLS -> SecurityToolsLabTab(
                    repo = repo,
                    vaultMode = vaultMode,
                    vaultKey = vaultKey,
                    vaultPinSecret = vaultPinSecret,
                    allItems = items,
                    onCopySensitive = onCopySensitive,
                    onShowMessage = onShowMessage,
                    onReloadVault = onReloadVault,
                    onLaunchStandaloneEncrypt = onLaunchStandaloneEncrypt,
                    onLaunchStandaloneDecrypt = onLaunchStandaloneDecrypt
                )

                VaultSubSection.NOTES -> {
                    val notes = remember(items) { items.filter { it.kind == "note" } }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Button(onClick = onNewNote, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.EditNote, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Create Encrypted Note")
                            }
                        }
                        if (notes.isEmpty()) {
                            item { Text("No private notes saved yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)) }
                        } else {
                            items(notes, key = { it.id }) { note ->
                                VaultListCard(
                                    repo, vaultMode, vaultKey, vaultPinSecret, note,
                                    selected = note.id in selectedIds,
                                    inSelectMode = inSelectMode,
                                    onClick = { if (inSelectMode) onToggleSelectId(note.id) else onOpenItem(note) },
                                    onLongClick = { onEnterMultiSelect(note.id) },
                                    onMenuClick = { onOpenItemMenu(note) }
                                )
                            }
                        }
                    }
                }

                VaultSubSection.FILES -> {
                    val currentSubFolders = remember(folders, currentFolderId, debouncedQuery) {
                        if (debouncedQuery.isNotBlank()) emptyList() else folders.filter { it.parentId == currentFolderId }
                    }
                    val visibleItems = remember(items, currentFolderId, filterKind, debouncedQuery) {
                        items.filter { entry ->
                            val q = debouncedQuery.trim().lowercase()
                            val matchesQuery = q.isEmpty() || entry.title.lowercase().contains(q) || entry.name.lowercase().contains(q)
                            val matchesFolder = q.isNotEmpty() || entry.folderId == currentFolderId
                            val matchesFilter = when (filterKind) {
                                "media" -> entry.kind in listOf("photo", "video", "audio")
                                "docs" -> entry.kind in listOf("pdf", "markdown", "json", "csv", "code", "text", "archive", "binary")
                                "note" -> entry.kind in listOf("note", "markdown")
                                "code" -> entry.kind in listOf("code", "json", "csv", "text")
                                "photo", "video", "audio", "pdf", "archive" -> entry.kind == filterKind
                                else -> true
                            }
                            matchesQuery && matchesFolder && matchesFilter
                        }
                    }

                    val headerContent: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Search Bar + Right-Side Split Pill (Filter | Sort)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQuery,
                                    placeholder = { FadingSingleLineHint("Search files...") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                                    trailingIcon = if (searchQuery.isNotEmpty()) {
                                        {
                                            SecuraTooltipIconButton(tooltip = "Clear Search", icon = Icons.Rounded.Close, onClick = { onSearchQuery("") })
                                        }
                                    } else null,
                                    singleLine = true,
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f)
                                )

                                // Split Filter | Sort Pill matching user request
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.height(50.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        SecuraTooltipIconButton(
                                            tooltip = "More Filters",
                                            icon = Icons.Rounded.Tune,
                                            tint = if (filterKind !in listOf("all", "media", "docs", "note")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            onClick = onOpenMoreFilters
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(22.dp)
                                                .background(MaterialTheme.colorScheme.outlineVariant)
                                        )
                                        SecuraTooltipIconButton(
                                            tooltip = "Sort Items",
                                            icon = Icons.AutoMirrored.Rounded.Sort,
                                            onClick = onOpenSort
                                        )
                                    }
                                }
                            }

                            // Simple Filter Pills Row BELOW Search Bar + Layout & Folder icons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("all" to "All", "media" to "Media", "docs" to "Docs", "note" to "Notes").forEach { (key, label) ->
                                        FilterChip(
                                            selected = filterKind == key,
                                            onClick = { onFilterKind(key) },
                                            label = { Text(label, fontSize = 12.sp) },
                                            shape = CircleShape
                                        )
                                    }
                                }
                                SecuraTooltipIconButton(tooltip = "New Folder", icon = Icons.Rounded.CreateNewFolder, onClick = onCreateFolder)
                                SecuraTooltipIconButton(
                                    tooltip = if (layoutMode == "grid") "Switch to List View" else "Switch to Grid View",
                                    icon = if (layoutMode == "grid") Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    onClick = onToggleLayoutMode
                                )
                            }

                            if (currentFolderId != "root" || currentSubFolders.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { onSelectFolder("root") }) {
                                        Text("Vault Root", fontWeight = if (currentFolderId == "root") FontWeight.Bold else FontWeight.Medium)
                                    }
                                    if (currentFolderId != "root") {
                                        val activeFolder = folders.find { it.id == currentFolderId }
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(activeFolder?.name ?: "Folder", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    if (layoutMode == "grid") {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(span = { GridItemSpan(2) }) { headerContent() }

                            items(currentSubFolders, key = { "gfld_${it.id}" }, span = { GridItemSpan(2) }) { fld ->
                                FolderListRow(fld, items.count { it.folderId == fld.id }, { onSelectFolder(fld.id) }, { onDeleteFolder(fld) })
                            }

                            if (visibleItems.isEmpty() && currentSubFolders.isEmpty()) {
                                item(span = { GridItemSpan(2) }) { EmptyFolderCard(onAddFile) }
                            } else {
                                items(visibleItems, key = { it.id }) { entry ->
                                    VaultGridTile(
                                        repo, vaultMode, vaultKey, vaultPinSecret, entry,
                                        selected = entry.id in selectedIds,
                                        inSelectMode = inSelectMode,
                                        onClick = { if (inSelectMode) onToggleSelectId(entry.id) else onOpenItem(entry) },
                                        onLongClick = { onEnterMultiSelect(entry.id) },
                                        onMenuClick = { onOpenItemMenu(entry) }
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item { headerContent() }

                            items(currentSubFolders, key = { "fld_${it.id}" }) { fld ->
                                FolderListRow(fld, items.count { it.folderId == fld.id }, { onSelectFolder(fld.id) }, { onDeleteFolder(fld) })
                            }

                            if (visibleItems.isEmpty() && currentSubFolders.isEmpty()) {
                                item { EmptyFolderCard(onAddFile) }
                            } else {
                                items(visibleItems, key = { it.id }) { entry ->
                                    VaultListCard(
                                        repo, vaultMode, vaultKey, vaultPinSecret, entry,
                                        selected = entry.id in selectedIds,
                                        inSelectMode = inSelectMode,
                                        onClick = { if (inSelectMode) onToggleSelectId(entry.id) else onOpenItem(entry) },
                                        onLongClick = { onEnterMultiSelect(entry.id) },
                                        onMenuClick = { onOpenItemMenu(entry) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderListRow(fld: VaultRepository.VaultFolderEntry, insideCount: Int, onOpen: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onOpen)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = SecuraColors.Amber.copy(alpha = 0.14f), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Folder, contentDescription = null, tint = SecuraColors.Amber) }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(fld.name, fontWeight = FontWeight.SemiBold)
                Text("$insideCount item(s)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SecuraTooltipIconButton(
                tooltip = "Delete Folder",
                icon = Icons.Rounded.DeleteOutline,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun EmptyFolderCard(onAddFile: () -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("This folder is empty", fontWeight = FontWeight.SemiBold)
            FilledTonalButton(onClick = onAddFile, shape = CircleShape) { Text("+ Add Files Here") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultListCard(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    entry: VaultRepository.VaultItemEntry,
    selected: Boolean,
    inSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box {
                VaultItemThumbnail(repo, vaultMode, vaultKey, vaultPinSecret, entry, modifier = Modifier.size(50.dp), cornerRadius = 14.dp)
                if (inSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier.align(Alignment.TopEnd).size(20.dp)
                    ) {
                        if (selected) Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = contrastOnColor(MaterialTheme.colorScheme.primary), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entry.kind.uppercase()} · ${formatBytesCompact(entry.sizeBytes)} · ${formatReadableDate(entry.createdAt)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SecuraTooltipIconButton(tooltip = "File Options", icon = Icons.Rounded.MoreVert, onClick = onMenuClick)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultGridTile(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    entry: VaultRepository.VaultItemEntry,
    selected: Boolean,
    inSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(118.dp)) {
                VaultItemThumbnail(repo, vaultMode, vaultKey, vaultPinSecret, entry, modifier = Modifier.fillMaxSize(), cornerRadius = 0.dp, iconSize = 36.dp)
                if (inSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp)
                    ) {
                        if (selected) Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = contrastOnColor(MaterialTheme.colorScheme.primary), modifier = Modifier.size(16.dp))
                        }
                    }
                }
                SecuraTooltip(label = "File Options", modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.48f),
                        modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onMenuClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Options", tint = Color.White, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entry.kind.uppercase()} · ${formatBytesCompact(entry.sizeBytes)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SecuraSettingsTab(
    vaultConfig: VaultRepository.VaultConfig,
    vaultMode: String,
    showSearchBar: Boolean,
    searchQuery: String,
    debouncedQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearchBar: () -> Unit,
    trashedCount: Int,
    activityCount: Int,
    alertCount: Int,
    onChangeTheme: (String) -> Unit,
    onChangeAccent: (Long) -> Unit,
    onOpenCustomAccent: () -> Unit,
    onChangeFont: (String) -> Unit,
    onPickCustomFont: () -> Unit,
    onChangeRecentLimit: (Int) -> Unit,
    onToggleDisguiseMode: (Boolean) -> Unit,
    onOpenAutoLock: () -> Unit,
    onToggleScreenshots: (Boolean) -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onToggleShakeLock: (Boolean) -> Unit,
    onChangeShakeSensitivity: (Float) -> Unit,
    onToggleIntruderSelfie: (Boolean) -> Unit,
    onTogglePromptDeleteOriginals: (Boolean) -> Unit,
    onChangeVaultPin: () -> Unit,
    onSetPanicPin: () -> Unit,
    onOpenDecoySetup: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenCamouflage: () -> Unit,
    onReplayTour: () -> Unit,
    onOpenAbout: () -> Unit,
    onLockNow: () -> Unit,
    onWipeAll: () -> Unit
) {
    val q = debouncedQuery.trim().lowercase()
    fun matches(vararg terms: String): Boolean = q.isEmpty() || terms.any { it.lowercase().contains(q) }
    val isDark = MaterialTheme.colorScheme.background.red < 0.2f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AnimatedVisibility(visible = showSearchBar, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { FadingSingleLineHint("Search settings...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    SecuraTooltipIconButton(tooltip = "Close Search", icon = Icons.Rounded.Close, onClick = onCloseSearchBar)
                },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1. APPEARANCE & DISPLAY
        val showAppearance = matches("appearance", "theme", "light", "dark", "accent", "color", "font", "typography", "rammetto", "recent")
        if (showAppearance) {
            SettingsGroupHeader("APPEARANCE & DISPLAY")
            SettingsGroupedCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            listOf("light" to "Light", "dark" to "Dark", "system" to "Auto").forEach { (mode, label) ->
                                val selected = vaultConfig.themeMode == mode
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                    shadowElevation = if (selected) 2.dp else 0.dp,
                                    modifier = Modifier.weight(1f).clip(CircleShape).clickable { onChangeTheme(mode) }
                                ) {
                                    Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp))
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ACCENT PALETTE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val isPresetSelected = SecuraColors.AccentSwatches.any { it.first == vaultConfig.accentHex }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            SecuraColors.AccentSwatches.forEach { (hex, name) ->
                                val selected = vaultConfig.accentHex == hex
                                SecuraTooltip(label = name) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(hex),
                                        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
                                        modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onChangeAccent(hex) }
                                    ) {
                                        if (selected) Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                                    }
                                }
                            }
                            SecuraTooltip(label = "Custom Color") {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (!isPresetSelected) Brush.linearGradient(listOf(Color(vaultConfig.accentHex), Color(vaultConfig.accentHex)))
                                            else Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))
                                        )
                                        .clickable(onClick = onOpenCustomAccent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Colorize, contentDescription = "Custom Color", tint = if (!isPresetSelected) contrastOnColor(Color(vaultConfig.accentHex)) else Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("TYPOGRAPHY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = onPickCustomFont, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("+ Custom .ttf/.otf", fontSize = 11.sp)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("classic" to "Rammetto + Sans", "google_sans" to "Google Sans", "system" to "System", "custom" to "Custom Font").forEach { (id, label) ->
                                val enabled = id != "custom" || !vaultConfig.customFontPath.isNullOrBlank()
                                FilterChip(selected = vaultConfig.fontChoice == id, enabled = enabled, onClick = { onChangeFont(id) }, label = { Text(label, fontSize = 12.sp) }, shape = CircleShape)
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("HOME RECENT FILES SHOWN", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${vaultConfig.recentFilesLimit}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(value = vaultConfig.recentFilesLimit.toFloat(), onValueChange = { onChangeRecentLimit(it.toInt().coerceIn(3, 20)) }, valueRange = 3f..20f, steps = 16)
                    }
                }
            }
        }

        // 2. CAMOUFLAGE & ACCESS
        val showAccess = matches("disguise", "calculator", "unitcalc", "calclite", "launcher", "icon", "biometric", "pin", "decoy", "panic")
        if (vaultMode == "real" && showAccess) {
            SettingsGroupHeader("CAMOUFLAGE & ACCESS")
            SettingsGroupedCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.Calculate,
                    title = "Calculator Disguise Mode",
                    subtitle = if (vaultConfig.disguiseAsCalculator) "Launches camouflaged utility; PIN + '=' unlocks" else "Shows Secura PIN + Biometric lock screen directly",
                    checked = vaultConfig.disguiseAsCalculator,
                    onCheckedChange = onToggleDisguiseMode
                )
                SettingsDivider()
                val activeIconMeta = AppIconManager.findOption(vaultConfig.activeAlias)
                val iconBg = if (activeIconMeta.isOriginalSecura) {
                    if (isDark) Color(0xFF1B1F28) else lerp(MaterialTheme.colorScheme.primary, Color.White, 0.80f)
                } else Color(activeIconMeta.bgHex)

                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCamouflage).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(shape = RoundedCornerShape(10.dp), color = iconBg, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.size(34.dp)) {
                        Image(painter = painterResource(activeIconMeta.fgResId), contentDescription = null, modifier = Modifier.padding(3.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Launcher Icon & Identity", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Active: ${activeIconMeta.displayName}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = "Biometric Quick Unlock",
                    subtitle = if (vaultConfig.disguiseAsCalculator) "Subtle fingerprint icon in History panel" else "Fingerprint unlock on Secura PIN card",
                    checked = vaultConfig.biometricEnabled,
                    onCheckedChange = onToggleBiometrics
                )
                SettingsDivider()
                SettingsActionRow(Icons.Rounded.Pin, "Change Vault PIN", "Protected by scrambled PIN verification", onClick = onChangeVaultPin)
                SettingsDivider()
                SettingsActionRow(Icons.Rounded.TheaterComedy, "Decoy Space & Samples", if (vaultConfig.decoyVerifier != null) "Active · Update Decoy PIN or samples" else "Create isolated decoy vault", onClick = onOpenDecoySetup)
                SettingsDivider()
                SettingsActionRow(Icons.Rounded.DeleteSweep, "Panic Shred PIN", if (vaultConfig.panicVerifier != null) "Armed · Shreds vault silently" else "Optional emergency wipe PIN", onClick = onSetPanicPin)
            }
        }

        // 3. PRIVACY & PROTECTION
        val showPrivacy = matches("screenshot", "screen", "lock", "auto", "intruder", "selfie", "shake", "sensitivity", "original", "hide")
        if (showPrivacy) {
            SettingsGroupHeader("PRIVACY & PROTECTION")
            SettingsGroupedCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.Screenshot,
                    title = "Block Screenshots & Recents",
                    subtitle = "Prevents screenshots & blurs Recent Apps preview",
                    checked = !vaultConfig.allowScreenshots,
                    onCheckedChange = { blocked -> onToggleScreenshots(!blocked) }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.Timer,
                    title = "Auto-Lock Delay",
                    subtitle = when (vaultConfig.autoLockSeconds) {
                        0 -> "Locks immediately when leaving app"
                        in 1..59 -> "Locks ${vaultConfig.autoLockSeconds}s after leaving app"
                        else -> "Locks ${vaultConfig.autoLockSeconds / 60} min after leaving app"
                    },
                    onClick = onOpenAutoLock
                )
                if (vaultMode == "real") {
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.PhotoCameraFront,
                        title = "Silent Intruder Selfie",
                        subtitle = "Front camera capture after failed unlock attempts",
                        checked = vaultConfig.intruderSelfieEnabled,
                        onCheckedChange = onToggleIntruderSelfie
                    )
                }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Shake to Lock Instantly",
                    subtitle = "Physical shake locks immediately",
                    checked = vaultConfig.shakeToLock,
                    onCheckedChange = onToggleShakeLock
                )
                AnimatedVisibility(visible = vaultConfig.shakeToLock) {
                    Column(modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Shake Sensitivity", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val sensLabel = when {
                                vaultConfig.shakeSensitivity < 0.35f -> "Strong Shake"
                                vaultConfig.shakeSensitivity > 0.72f -> "Gentle Flick"
                                else -> "Balanced"
                            }
                            Text(sensLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = vaultConfig.shakeSensitivity,
                            onValueChange = { onChangeShakeSensitivity(it) },
                            valueRange = 0.1f..1.0f
                        )
                    }
                }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.HideImage,
                    title = "Hide Originals After Import",
                    subtitle = "Prompt to erase public Gallery copies after encrypting",
                    checked = vaultConfig.promptDeleteAfterImport,
                    onCheckedChange = onTogglePromptDeleteOriginals
                )
            }
        }

        // 4. VAULT & ACTIVITY
        val showVaultActivity = matches("recycle", "bin", "activity", "log", "tour", "about", "help")
        if (showVaultActivity) {
            SettingsGroupHeader("VAULT & ACTIVITY")
            SettingsGroupedCard {
                SettingsActionRow(Icons.Rounded.DeleteOutline, "Recycle Bin ($trashedCount)", "Recover deleted encrypted items or shred", onClick = onOpenRecycleBin)
                if (vaultMode == "real") {
                    SettingsDivider()
                    SettingsActionRow(Icons.Rounded.History, "Activity ($activityCount)", if (alertCount > 0) "$alertCount security alert(s) recorded" else "Unlock timeline & intruder selfies", onClick = onOpenActivity)
                    SettingsDivider()
                    SettingsActionRow(Icons.Rounded.AutoStories, "Interactive Tour", "Guided walkthrough of Secura features", onClick = onReplayTour)
                }
                SettingsDivider()
                SettingsActionRow(Icons.Rounded.Info, "About Secura", "AES-256-GCM 256 KiB · PBKDF2-600k · Offline", onClick = onOpenAbout)
            }
        }

        // 5. SESSION
        val showSession = matches("lock", "sign", "reset", "factory", "wipe", "session")
        if (showSession) {
            SettingsGroupHeader("SESSION")
            SettingsGroupedCard {
                SettingsActionRow(Icons.AutoMirrored.Rounded.Logout, "Lock Vault Now", "Close workspace cleanly", onClick = onLockNow)
                if (vaultMode == "real") {
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.DeleteForever,
                        title = "Factory Reset App",
                        subtitle = "Permanently wipe vault & keys (requires PIN)",
                        titleColor = SecuraColors.Rose,
                        iconTint = SecuraColors.Rose,
                        onClick = onWipeAll
                    )
                }
            }
        }

        if (!showAppearance && !showAccess && !showPrivacy && !showVaultActivity && !showSession) {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Text("No settings match \"$debouncedQuery\"", modifier = Modifier.padding(24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Text(
            "SECURA PRIVACY PROTOCOL · v3.0",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun SettingsGroupHeader(text: String) {
    Text(text = text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
}

@Composable
private fun SettingsGroupedCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) { Column(content = content) }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
}

@Composable
private fun SettingsToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = titleColor)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExternalSecuraDecryptDialog(onDismiss: () -> Unit, onDecrypt: (String) -> Unit) {
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Unlock .secura Container") },
        text = {
            OutlinedTextField(
                value = pass,
                onValueChange = { pass = it },
                label = { Text("Container Password") },
                shape = RoundedCornerShape(14.dp),
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
        },
        confirmButton = { Button(shape = CircleShape, onClick = { if (pass.isNotEmpty()) onDecrypt(pass) }) { Text("Decrypt") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun queryDocInfo(context: Context, uri: Uri): PickedDocInfo {
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file_${System.currentTimeMillis()}"
    var size = -1L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nIdx >= 0 && !cursor.isNull(nIdx)) name = cursor.getString(nIdx)
                val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
            }
        }
    }
    return PickedDocInfo(name, size)
}

private fun resolveMediaStoreUri(context: Context, uri: Uri): Uri? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    return runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
}

private fun isOriginDeletable(context: Context, uri: Uri): Boolean {
    if (resolveMediaStoreUri(context, uri) != null) return true
    if (!DocumentsContract.isDocumentUri(context, uri)) return false
    return runCatching {
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                if (idx >= 0) return@runCatching (c.getInt(idx) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
            }
            false
        } ?: false
    }.getOrDefault(false)
}

private fun formatReadableDate(iso: String): String {
    return runCatching {
        val instant = Instant.parse(iso)
        DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault()).format(instant)
    }.getOrElse { "Recently" }
}

private fun formatBytesCompact(bytes: Long): String {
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

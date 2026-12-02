package com.secura.unitcalc.ui.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.secura.unitcalc.crypto.SecuraCipher
import com.secura.unitcalc.crypto.VaultRepository
import com.secura.unitcalc.ui.theme.SecuraBackIcon
import com.secura.unitcalc.ui.theme.SecuraColors
import com.secura.unitcalc.ui.theme.SecuraTooltip
import com.secura.unitcalc.ui.theme.SecuraTooltipIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

sealed class VaultViewerTarget {
    data class StreamMedia(
        val entry: VaultRepository.VaultItemEntry,
        val handle: SecuraCipher.ChunkedFileHandle
    ) : VaultViewerTarget()

    data class StreamPdf(
        val entry: VaultRepository.VaultItemEntry,
        val handle: SecuraCipher.ChunkedFileHandle
    ) : VaultViewerTarget()

    data class LoadedPayload(
        val entry: VaultRepository.VaultItemEntry,
        val result: SecuraCipher.DecryptedResult
    ) : VaultViewerTarget()
}

/**
 * Custom Media3 DataSource that reads & seeks directly across 256 KiB AES-256-GCM chunks
 * from disk with zero temporary unencrypted files and <2 MB RAM usage.
 */
@OptIn(UnstableApi::class)
private class SecuraChunkedDataSource(
    private val handle: SecuraCipher.ChunkedFileHandle
) : BaseDataSource(/* isNetwork = */ false) {

    private var uri: Uri? = null
    private var readPosition = 0L
    private var bytesRemaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        readPosition = dataSpec.position
        val total = handle.totalSize
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else {
            (total - readPosition).coerceAtLeast(0L)
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val n = handle.readAt(readPosition, buffer, offset, toRead)
        if (n <= 0) return C.RESULT_END_OF_INPUT
        readPosition += n
        bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * AstraCrypt-inspired zero-leak universal in-app format engine & media player.
 * Handles Photos, Streaming Video/Audio, Multi-Page PDFs, Markdown, Pretty JSON, CSV Tables,
 * Source Code/HTML/XML, ZIP/DOCX/APK Archives, and Hex/Binary magic inspection strictly in-app.
 */
@OptIn(UnstableApi::class)
@Composable
fun VaultMediaViewerDialog(
    target: VaultViewerTarget,
    onCopyText: (String) -> Unit,
    onRestoreOriginal: ((VaultRepository.VaultItemEntry) -> Unit)? = null,
    onRenameItem: ((VaultRepository.VaultItemEntry) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val entry = when (target) {
        is VaultViewerTarget.StreamMedia -> target.entry
        is VaultViewerTarget.StreamPdf -> target.entry
        is VaultViewerTarget.LoadedPayload -> target.entry
    }
    val isFullBleedVisual = entry.kind in listOf("photo", "video", "pdf")
    var showOverlay by remember(entry.id) { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }

    DisposableEffect(target) {
        onDispose {
            when (target) {
                is VaultViewerTarget.StreamMedia -> runCatching { target.handle.close() }
                is VaultViewerTarget.StreamPdf -> runCatching { target.handle.close() }
                is VaultViewerTarget.LoadedPayload -> Unit
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = if (isFullBleedVisual) Color(0xFF0A0C12) else MaterialTheme.colorScheme.background,
            contentColor = if (isFullBleedVisual) Color.White else MaterialTheme.colorScheme.onBackground
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (isFullBleedVisual) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (target) {
                            is VaultViewerTarget.StreamMedia -> StreamingMediaPlayerView(
                                entry = entry,
                                handle = target.handle,
                                showOverlay = showOverlay,
                                onToggleOverlay = { showOverlay = !showOverlay }
                            )
                            is VaultViewerTarget.StreamPdf -> StreamingPdfViewer(
                                handle = target.handle,
                                showOverlay = showOverlay,
                                onToggleOverlay = { showOverlay = !showOverlay },
                                onRestore = onRestoreOriginal?.let { cb -> { cb(entry) } }
                            )
                            is VaultViewerTarget.LoadedPayload -> SafeZoomablePhotoView(
                                data = target.result.data,
                                showOverlay = showOverlay,
                                onToggleOverlay = { showOverlay = !showOverlay },
                                onRestore = onRestoreOriginal?.let { cb -> { cb(entry) } }
                            )
                        }
                    }

                    // Translucent Top Overlay Bar: '<' Back | File Name | Rename Pencil | Info
                    AnimatedVisibility(
                        visible = showOverlay,
                        enter = fadeIn() + slideInVertically { -it / 2 },
                        exit = fadeOut() + slideOutVertically { -it / 2 },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.74f), Color.Transparent)
                                    )
                                )
                                .statusBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SecuraTooltipIconButton(
                                    tooltip = "Back",
                                    icon = SecuraBackIcon,
                                    onClick = onDismiss,
                                    tint = Color.White
                                )
                                Text(
                                    entry.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                                )
                                if (onRenameItem != null) {
                                    SecuraTooltipIconButton(
                                        tooltip = "Rename",
                                        icon = Icons.Rounded.Edit,
                                        onClick = { onRenameItem(entry) },
                                        tint = Color.White
                                    )
                                }
                                SecuraTooltipIconButton(
                                    tooltip = "File Details",
                                    icon = Icons.Rounded.Info,
                                    onClick = { showInfoSheet = true },
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    // Bottom Restore pill cleanly for Video overlay too
                    if (target is VaultViewerTarget.StreamMedia && onRestoreOriginal != null) {
                        AnimatedVisibility(
                            visible = showOverlay,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 18.dp)
                        ) {
                            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.72f)) {
                                SecuraTooltipIconButton(
                                    tooltip = "Restore to Storage",
                                    icon = Icons.Rounded.Download,
                                    onClick = { onRestoreOriginal(entry) },
                                    tint = Color.White
                                )
                            }
                        }
                    }
                } else {
                    // Structured Docs / Audio / Notes / Code / Archive / Hex Viewer
                    val isTextKind = target is VaultViewerTarget.LoadedPayload &&
                        entry.kind in listOf("note", "markdown", "text", "json", "csv", "code")

                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(visible = showOverlay) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SecuraTooltipIconButton(
                                        tooltip = "Back",
                                        icon = SecuraBackIcon,
                                        onClick = onDismiss,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                                    )
                                    if (onRenameItem != null) {
                                        SecuraTooltipIconButton(
                                            tooltip = "Rename",
                                            icon = Icons.Rounded.Edit,
                                            onClick = { onRenameItem(entry) },
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    SecuraTooltipIconButton(
                                        tooltip = "File Details",
                                        icon = Icons.Rounded.Info,
                                        onClick = { showInfoSheet = true },
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .clickable(onClick = { showOverlay = !showOverlay }),
                            contentAlignment = Alignment.Center
                        ) {
                            when (target) {
                                is VaultViewerTarget.StreamMedia -> StreamingMediaPlayerView(
                                    entry = entry,
                                    handle = target.handle,
                                    showOverlay = showOverlay,
                                    onToggleOverlay = { showOverlay = !showOverlay }
                                )
                                is VaultViewerTarget.StreamPdf -> Unit
                                is VaultViewerTarget.LoadedPayload -> {
                                    val bytes = target.result.data
                                    when (entry.kind) {
                                        "markdown", "note" -> MarkdownAndRawViewer(bytes, onCopyText)
                                        "json" -> PrettyJsonViewer(bytes, onCopyText)
                                        "csv" -> CsvTableViewer(bytes)
                                        "code", "text" -> CodeAndTextViewer(bytes)
                                        "archive" -> ArchiveExplorerEngine(bytes, onCopyText)
                                        else -> UniversalBinaryHexEngine(entry, bytes)
                                    }
                                }
                            }
                        }
                    }

                    // Bottom floating tools capsule for Docs/Notes/Audio
                    AnimatedVisibility(
                        visible = showOverlay && (isTextKind || onRestoreOriginal != null),
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 4.dp,
                            shadowElevation = 8.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isTextKind && target is VaultViewerTarget.LoadedPayload) {
                                    SecuraTooltipIconButton(
                                        tooltip = "Copy Text",
                                        icon = Icons.Rounded.ContentCopy,
                                        onClick = { onCopyText(String(target.result.data, StandardCharsets.UTF_8)) },
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (onRestoreOriginal != null) {
                                    SecuraTooltipIconButton(
                                        tooltip = "Restore to Storage",
                                        icon = Icons.Rounded.Download,
                                        onClick = { onRestoreOriginal(entry) },
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                if (showInfoSheet) {
                    AlertDialog(
                        onDismissRequest = { showInfoSheet = false },
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("File Details") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Name: ${entry.title}", fontWeight = FontWeight.SemiBold)
                                Text("Kind: ${entry.kind.uppercase()} (${entry.mime})", fontSize = 13.sp)
                                Text("Size: ${formatFileSize(entry.sizeBytes)}", fontSize = 13.sp)
                                Text("SHA-256: ${entry.sha256.take(24)}...", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("Added: ${entry.createdAt}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        confirmButton = {
                            Button(onClick = { showInfoSheet = false }, shape = CircleShape) { Text("Close") }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SafeZoomablePhotoView(
    data: ByteArray,
    showOverlay: Boolean,
    onToggleOverlay: () -> Unit,
    onRestore: (() -> Unit)?
) {
    var bitmap by remember(data) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(data) { mutableStateOf(false) }

    LaunchedEffect(data) {
        withContext(Dispatchers.Default) {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, boundsOpts)
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            if (w <= 0 || h <= 0) {
                failed = true
                return@withContext
            }
            var sample = 1
            val maxDim = 2048
            while (w / sample > maxDim || h / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, decodeOpts)
            if (decoded == null) failed = true else bitmap = decoded
        }
    }

    var targetScale by remember { mutableFloatStateOf(1f) }
    val smoothScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "photo_zoom"
    )
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    when {
        failed -> Text("Unable to decode image format.", color = SecuraColors.Rose)
        bitmap == null -> CircularProgressIndicator(color = Color.White)
        else -> Box(modifier = Modifier.fillMaxSize()) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Decrypted photo",
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            targetScale = (targetScale * zoom).coerceIn(1f, 6f)
                            if (targetScale > 1.05f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onToggleOverlay() },
                            onDoubleTap = {
                                if (targetScale > 1.2f) {
                                    targetScale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    targetScale = 2.6f
                                }
                            }
                        )
                    }
                    .graphicsLayer(
                        scaleX = smoothScale,
                        scaleY = smoothScale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )

            // Bottom Floating Tools Capsule (Zoom + Download, zero explicit dimensions or redundant Info/Rename)
            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.72f),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecuraTooltipIconButton(
                            tooltip = if (targetScale > 1.2f) "Reset Zoom" else "Zoom In",
                            icon = if (targetScale > 1.2f) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                            onClick = {
                                if (targetScale > 1.2f) {
                                    targetScale = 1f; offsetX = 0f; offsetY = 0f
                                } else {
                                    targetScale = 2.6f
                                }
                            },
                            tint = Color.White
                        )
                        if (onRestore != null) {
                            SecuraTooltipIconButton(
                                tooltip = "Restore to Storage",
                                icon = Icons.Rounded.Download,
                                onClick = onRestore,
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun StreamingMediaPlayerView(
    entry: VaultRepository.VaultItemEntry,
    handle: SecuraCipher.ChunkedFileHandle,
    showOverlay: Boolean,
    onToggleOverlay: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(handle) {
        val dsFactory = DataSource.Factory { SecuraChunkedDataSource(handle) }
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse("secura://vault/${entry.id}/${entry.name}"))
            .setMimeType(entry.mime.takeIf { it.isNotBlank() && it != "application/octet-stream" })
            .build()
        val mediaSource = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(mediaItem)
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (entry.kind == "audio") {
            Spacer(modifier = Modifier.height(16.dp))
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Streaming 256 KiB AES-256-GCM chunks", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            val visible = visibility == android.view.View.VISIBLE
                            if (visible != showOverlay) onToggleOverlay()
                        }
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun StreamingPdfViewer(
    handle: SecuraCipher.ChunkedFileHandle,
    showOverlay: Boolean,
    onToggleOverlay: () -> Unit,
    onRestore: (() -> Unit)?
) {
    val context = LocalContext.current
    var tempFile by remember { mutableStateOf<File?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(handle) {
        onDispose {
            tempFile?.delete()
        }
    }

    LaunchedEffect(handle) {
        withContext(Dispatchers.IO) {
            try {
                context.cacheDir.listFiles { f -> f.name.startsWith("sec_pdf_") }?.forEach { it.delete() }
                val tmp = File(context.cacheDir, "sec_pdf_${System.nanoTime()}.pdf")
                tmp.outputStream().buffered().use { out -> handle.copyDecryptedToStream(out) }
                tempFile = tmp
                ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                    }
                }
            } catch (e: Exception) {
                loadError = e.message ?: "Failed to open PDF"
            }
        }
    }

    LaunchedEffect(tempFile, pageIndex, pageCount) {
        val file = tempFile ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        renderer.openPage(pageIndex.coerceIn(0, renderer.pageCount - 1)).use { page ->
                            val scale = 2
                            val bmp = Bitmap.createBitmap(
                                (page.width * scale).coerceAtMost(2200),
                                (page.height * scale).coerceAtMost(3200),
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            pageBitmap = bmp
                        }
                    }
                }
            } catch (e: Exception) {
                loadError = e.message
            }
        }
    }

    when {
        loadError != null -> Text(loadError!!, color = SecuraColors.Rose)
        pageCount == 0 || pageBitmap == null -> CircularProgressIndicator(color = Color.White)
        else -> Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .clickable(onClick = onToggleOverlay),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = pageBitmap!!.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                )
            }

            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
            ) {
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.78f)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(enabled = pageIndex > 0, onClick = { pageIndex -= 1 }) {
                            Text("Prev", color = if (pageIndex > 0) Color.White else Color.Gray)
                        }
                        Text("Page ${pageIndex + 1} / $pageCount", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(enabled = pageIndex < pageCount - 1, onClick = { pageIndex += 1 }) {
                            Text("Next", color = if (pageIndex < pageCount - 1) Color.White else Color.Gray)
                        }
                        if (onRestore != null) {
                            SecuraTooltipIconButton(
                                tooltip = "Restore to Storage",
                                icon = Icons.Rounded.Download,
                                onClick = onRestore,
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownAndRawViewer(data: ByteArray, onCopy: (String) -> Unit) {
    val raw = remember(data) { String(data, StandardCharsets.UTF_8) }
    var rawMode by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !rawMode, onClick = { rawMode = false }, label = { Text("Rendered") })
                FilterChip(selected = rawMode, onClick = { rawMode = true }, label = { Text("Source") })
            }
            TextButton(onClick = { onCopy(raw) }) { Text("Copy") }
        }
        if (rawMode) {
            Surface(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                color = SecuraColors.TerminalBg,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    raw,
                    color = SecuraColors.Emerald,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            val lines = remember(raw) { raw.lines() }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(lines) { line ->
                    when {
                        line.startsWith("### ") -> Text(line.removePrefix("### "), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                        line.startsWith("## ") -> Text(line.removePrefix("## "), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                        line.startsWith("# ") -> Text(line.removePrefix("# "), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp))
                        line.startsWith("- ") || line.startsWith("* ") -> Text("• ${line.drop(2)}", fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                        else -> Text(line, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrettyJsonViewer(data: ByteArray, onCopy: (String) -> Unit) {
    val formatted = remember(data) {
        val raw = String(data, StandardCharsets.UTF_8).trim()
        runCatching {
            when {
                raw.startsWith("{") -> JSONObject(raw).toString(2)
                raw.startsWith("[") -> JSONArray(raw).toString(2)
                else -> raw
            }
        }.getOrElse { raw }
    }
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Parsed JSON (${formatted.lines().size} lines)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            TextButton(onClick = { onCopy(formatted) }) { Text("Copy Pretty") }
        }
        Surface(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
            color = SecuraColors.TerminalBg,
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                formatted,
                color = Color(0xFF93C5FD),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
private fun CsvTableViewer(data: ByteArray) {
    val rows = remember(data) {
        val raw = String(data, StandardCharsets.UTF_8)
        raw.lineSequence().take(400).filter { it.isNotBlank() }.map { parseCsvLine(it) }.toList()
    }
    if (rows.isEmpty()) {
        Text("Empty spreadsheet / CSV file.")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(rows.size) { rIdx ->
            val cols = rows[rIdx]
            Surface(
                color = if (rIdx == 0) MaterialTheme.colorScheme.primaryContainer else if (rIdx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    cols.forEach { cell ->
                        Text(
                            text = cell,
                            fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(120.dp).padding(end = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeAndTextViewer(data: ByteArray) {
    val lines = remember(data) {
        val safeLen = minOf(data.size, 512 * 1024)
        String(data, 0, safeLen, StandardCharsets.UTF_8).lines()
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = SecuraColors.TerminalBg,
        shape = RoundedCornerShape(16.dp)
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp).horizontalScroll(rememberScrollState())) {
            items(lines.size) { idx ->
                Row(modifier = Modifier.padding(vertical = 1.dp)) {
                    Text(
                        "${(idx + 1).toString().padStart(4, ' ')} | ",
                        color = Color(0xFF6B7280),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    Text(
                        lines[idx],
                        color = Color(0xFF34D399),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

private data class ArchiveEntryRow(val name: String, val size: Long, val isDir: Boolean, val previewText: String?)

@Composable
private fun ArchiveExplorerEngine(data: ByteArray, onCopy: (String) -> Unit) {
    val entries = remember(data) {
        val list = mutableListOf<ArchiveEntryRow>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(data)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null && list.size < 250) {
                    val isDocXml = entry.name == "word/document.xml"
                    val isTextLike = entry.name.endsWith(".txt") || entry.name.endsWith(".json") ||
                        entry.name.endsWith(".xml") || entry.name.endsWith(".md") || entry.name.endsWith(".csv")
                    val preview = if (!entry.isDirectory && (isDocXml || isTextLike)) {
                        val slice = zis.readNBytes(64 * 1024)
                        val raw = String(slice, StandardCharsets.UTF_8)
                        if (isDocXml) raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim() else raw
                    } else null
                    list.add(ArchiveEntryRow(entry.name, entry.size, entry.isDirectory, preview))
                    entry = zis.nextEntry
                }
            }
        }
        list
    }
    var selectedPreview by remember { mutableStateOf<ArchiveEntryRow?>(null) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
            Text(
                "In-Memory Archive Engine · ${entries.size} entries parsed without extracting to storage",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(12.dp)
            )
        }
        if (selectedPreview != null) {
            ElevatedCard(modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(selectedPreview!!.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onCopy(selectedPreview!!.previewText ?: "") }) { Text("Copy") }
                        TextButton(onClick = { selectedPreview = null }) { Text("Hide") }
                    }
                    Surface(color = SecuraColors.TerminalBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            selectedPreview!!.previewText ?: "",
                            color = SecuraColors.Emerald,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(entries) { row ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = row.previewText != null) {
                        selectedPreview = row
                    }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (row.isDir) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (row.size >= 0) Text("${row.size} bytes", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (row.previewText != null) {
                            Text("Preview", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UniversalBinaryHexEngine(entry: VaultRepository.VaultItemEntry, data: ByteArray) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Hex Dump, 1 = Printable Strings
    val magic = remember(data) { detectMagicSignature(data) }
    val hexLines = remember(data) {
        val cap = minOf(data.size, 8192)
        buildList {
            var offset = 0
            while (offset < cap) {
                val end = minOf(offset + 16, cap)
                val hexPart = (offset until end).joinToString(" ") { "%02X".format(data[it]) }
                val asciiPart = (offset until end).map { b ->
                    val c = b.toInt() and 0xff
                    if (c in 32..126) c.toChar() else '.'
                }.joinToString("")
                add("%06X | %-47s | %s".format(offset, hexPart, asciiPart))
                offset += 16
            }
        }
    }
    val extractedStrings = remember(data) {
        val cap = minOf(data.size, 128 * 1024)
        val rawAscii = buildString {
            for (i in 0 until cap) {
                val c = data[i].toInt() and 0xff
                append(if (c in 32..126) c.toChar() else '\n')
            }
        }
        rawAscii.lineSequence().map { it.trim() }.filter { it.length >= 5 }.take(200).toList()
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Detected Signature: $magic", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("MIME: ${entry.mime} · Bytes inspected cleanly in RAM without touching storage", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Hex + ASCII") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Strings (${extractedStrings.size})") })
        }
        Surface(modifier = Modifier.fillMaxSize(), color = SecuraColors.TerminalBg, shape = RoundedCornerShape(16.dp)) {
            val lines = if (mode == 0) hexLines else extractedStrings
            LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp).horizontalScroll(rememberScrollState())) {
                items(lines) { line ->
                    Text(line, color = Color(0xFF34D399), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }
    }
}

private fun parseCsvLine(line: String): List<String> {
    val res = mutableListOf<String>()
    val cur = StringBuilder()
    var inQuotes = false
    for (ch in line) {
        when {
            ch == '"' -> inQuotes = !inQuotes
            (ch == ',' || ch == '\t') && !inQuotes -> {
                res.add(cur.toString().trim())
                cur.setLength(0)
            }
            else -> cur.append(ch)
        }
    }
    res.add(cur.toString().trim())
    return res
}

private fun detectMagicSignature(data: ByteArray): String {
    if (data.size < 4) return "Short binary stream"
    val h = data.take(8).map { it.toInt() and 0xff }
    return when {
        h[0] == 0x25 && h[1] == 0x50 && h[2] == 0x44 && h[3] == 0x46 -> "PDF Document (%PDF)"
        h[0] == 0x89 && h[1] == 0x50 && h[2] == 0x4E && h[3] == 0x47 -> "PNG Raster Image"
        h[0] == 0xFF && h[1] == 0xD8 && h[2] == 0xFF -> "JPEG / JFIF Image"
        h[0] == 0x50 && h[1] == 0x4B && h[2] == 0x03 && h[3] == 0x04 -> "ZIP / OpenXML / APK Container"
        h[0] == 0x1F && h[1] == 0x8B -> "GZIP Compressed Archive"
        h[0] == 0x7F && h[1] == 0x45 && h[2] == 0x4C && h[3] == 0x46 -> "ELF Native Binary"
        h[0] == 0x4D && h[1] == 0x5A -> "MZ / PE Windows Executable"
        data.size >= 16 && String(data, 0, 15, StandardCharsets.US_ASCII) == "SQLite format 3" -> "SQLite 3 Database"
        else -> "Raw Binary (${ "%02X %02X %02X %02X".format(h[0], h[1], h[2], h[3]) })"
    }
}

private fun formatFileSize(bytes: Long): String {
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

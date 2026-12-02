package com.secura.unitcalc.ui.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.secura.unitcalc.crypto.SecuraCipher
import com.secura.unitcalc.crypto.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.crypto.spec.SecretKeySpec

/**
 * Memory-only encrypted thumbnail cache. Zero plaintext thumbnails are ever persisted to disk.
 */
object VaultThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>(48) {}

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) {
        cache.put(key, bmp)
    }

    fun evictAll() {
        cache.evictAll()
    }
}

private class ChunkedMediaDataSource(
    private val handle: SecuraCipher.ChunkedFileHandle
) : MediaDataSource() {
    override fun getSize(): Long = handle.totalSize

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= handle.totalSize) return -1
        return handle.readAt(position, buffer, offset, size)
    }

    override fun close() {
        runCatching { handle.close() }
    }
}

@Composable
fun VaultItemThumbnail(
    repo: VaultRepository,
    vaultMode: String,
    vaultKey: SecretKeySpec,
    vaultPinSecret: String,
    entry: VaultRepository.VaultItemEntry,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    iconSize: Dp = 24.dp
) {
    val context = LocalContext.current
    val cacheKey = "${vaultMode}_${entry.id}_${entry.sizeBytes}"
    var thumbBitmap by remember(cacheKey) { mutableStateOf(VaultThumbnailCache.get(cacheKey)) }
    val supportsVisualThumb = entry.kind in listOf("photo", "video", "pdf")

    LaunchedEffect(cacheKey) {
        if (thumbBitmap != null || !supportsVisualThumb) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                when (entry.kind) {
                    "photo" -> {
                        if (entry.sizeBytes > 24L * 1024L * 1024L) return@runCatching null
                        val plain = repo.readItemDecrypted(vaultMode, entry.id, vaultKey, vaultPinSecret).data
                        decodeSampledBitmap(plain, 260)
                    }
                    "video" -> {
                        val handle = repo.openChunkedHandle(vaultMode, entry.id, vaultKey, vaultPinSecret)
                        val mmr = MediaMetadataRetriever()
                        try {
                            mmr.setDataSource(ChunkedMediaDataSource(handle))
                            val frame = mmr.getScaledFrameAtTime(
                                1_000_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                280,
                                280
                            ) ?: mmr.getFrameAtTime(0L)
                            frame
                        } finally {
                            runCatching { mmr.release() }
                            runCatching { handle.close() }
                        }
                    }
                    "pdf" -> {
                        if (entry.sizeBytes > 16L * 1024L * 1024L) return@runCatching null
                        val handle = repo.openChunkedHandle(vaultMode, entry.id, vaultKey, vaultPinSecret)
                        val tmp = File.createTempFile("secpdf_th_", ".pdf", context.cacheDir)
                        try {
                            tmp.outputStream().buffered().use { out -> handle.copyDecryptedToStream(out) }
                            val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                            pfd.use { fd ->
                                PdfRenderer(fd).use { renderer ->
                                    if (renderer.pageCount > 0) {
                                        val page = renderer.openPage(0)
                                        try {
                                            val w = 240
                                            val h = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * w).toInt().coerceIn(140, 340)
                                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(android.graphics.Color.WHITE)
                                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            bmp
                                        } finally {
                                            page.close()
                                        }
                                    } else null
                                }
                            }
                        } finally {
                            runCatching { handle.close() }
                            tmp.delete()
                        }
                    }
                    else -> null
                }
            }.getOrNull()
        }
        if (decoded != null) {
            VaultThumbnailCache.put(cacheKey, decoded)
            thumbBitmap = decoded
        }
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.clip(RoundedCornerShape(cornerRadius))
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val bmp = thumbBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (entry.kind == "video") {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                Icon(
                    imageVector = kindIconVector(entry.kind),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, targetSize: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val w = opts.outWidth
    val h = opts.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    while (w / sample > targetSize * 2 && h / sample > targetSize * 2) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
}

fun kindIconVector(kind: String): ImageVector = when (kind) {
    "photo" -> Icons.Rounded.Image
    "video" -> Icons.Rounded.Movie
    "audio" -> Icons.Rounded.AudioFile
    "pdf" -> Icons.Rounded.PictureAsPdf
    "note", "markdown" -> Icons.Rounded.Description
    "code", "json" -> Icons.Rounded.Code
    "csv" -> Icons.Rounded.TableChart
    "archive" -> Icons.Rounded.FolderZip
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ThumbnailManager {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = (maxMemoryKb / 8).coerceIn(16384, 24576)

    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount / 1024
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun getFromCache(uri: Uri): Bitmap? {
        return cache.get(uri.toString())
    }

    fun loadThumbnail(context: Context, uri: Uri, onLoaded: (Bitmap?) -> Unit) {
        val key = uri.toString()
        val cached = cache.get(key)
        if (cached != null && !cached.isRecycled) {
            onLoaded(cached)
            return
        }

        scope.launch {
            val bitmap = decodeThumbnailDirect(context, uri, 200, 200)
            if (bitmap != null) {
                cache.put(key, bitmap)
            }
            withContext(Dispatchers.Main) {
                onLoaded(bitmap)
            }
        }
    }

    private fun decodeThumbnailDirect(context: Context, uri: Uri, targetW: Int, targetH: Int): Bitmap? {
        return try {
            val direct = ImageDecoderUtils.decodeThumbnail(context, uri, targetW, targetH)
            if (direct != null) return direct

            if (ImageFormatDetector.detectFormat(context, uri) == com.example.model.ImageSourceFormat.AVIF) {
                var sampled: Bitmap? = null
                AvifDecoder.decodeAvifStreamed(
                    context = context,
                    uri = uri,
                    maxStripHeight = 512,
                    onStart = { _, _, _, _ -> },
                    onStrip = { strip ->
                        if (sampled == null && strip.stripWidthPx > 0 && strip.stripHeightPx > 0) {
                            val scale = kotlin.math.min(
                                targetW.toFloat() / strip.stripWidthPx.toFloat(),
                                targetH.toFloat() / strip.stripHeightPx.toFloat()
                            ).coerceAtMost(1f)
                            val outW = (strip.stripWidthPx * scale).toInt().coerceAtLeast(1)
                            val outH = (strip.stripHeightPx * scale).toInt().coerceAtLeast(1)
                            val srcSlice = if (strip.bitmapRowOffset == 0 && strip.stripHeightPx == strip.bitmap.height) {
                                strip.bitmap
                            } else {
                                Bitmap.createBitmap(strip.bitmap, 0, strip.bitmapRowOffset, strip.stripWidthPx, strip.stripHeightPx)
                            }
                            sampled = Bitmap.createScaledBitmap(srcSlice, outW, outH, true)
                            if (srcSlice !== strip.bitmap && !srcSlice.isRecycled) srcSlice.recycle()
                        }
                        if (strip.bitmapRowOffset == 0 && strip.stripHeightPx == strip.bitmap.height && !strip.bitmap.isRecycled) {
                            strip.bitmap.recycle()
                        }
                    }
                )
                return sampled
            }
            null
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            cache.evictAll()
            System.gc()
            null
        }
    }

    suspend fun loadThumbnailForFile(context: Context, file: File): Bitmap? = withContext(Dispatchers.IO) {
        val key = "file_${file.absolutePath}_${file.lastModified()}"
        val cached = cache.get(key)
        if (cached != null && !cached.isRecycled) return@withContext cached

        try {
            val companion = SavedThumbnailManager.getAssociatedThumbnail(context, file)
            val bitmap = if (companion != null && companion.exists()) {
                BitmapFactory.decodeFile(companion.absolutePath)
            } else if (file.name.endsWith(".pdf", ignoreCase = true)) {
                PdfUtils.renderPdfPageToBitmap(context, Uri.fromFile(file), pageIndex = 0, password = null, targetWidth = 200)
            } else {
                null
            }
            if (bitmap != null) {
                cache.put(key, bitmap)
            }
            bitmap
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    fun clear() {
        cache.evictAll()
    }
}

@Composable
fun FastThumbnail(
    uri: Uri,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf(ThumbnailManager.getFromCache(uri)) }
    var isLoading by remember(uri) { mutableStateOf(bitmap == null) }

    LaunchedEffect(uri) {
        if (bitmap == null) {
            ThumbnailManager.loadThumbnail(context, uri) { bm ->
                bitmap = bm
                isLoading = false
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val bm = bitmap
        if (bm != null && !bm.isRecycled) {
            Image(
                bitmap = bm.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop
            )
        } else if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(size / 3),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(size / 2)
            )
        }
    }
}

package com.kasirkupos.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfPreviewDialog(
    title: String,
    subtitle: String,
    pdfFile: File?,
    isGenerating: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onPrint: (File) -> Unit,
    onShare: (File) -> Unit
) {
    val fileKey = pdfFile?.let { "${it.absolutePath}|${it.lastModified()}|${it.length()}" }
    var pageCount by remember(fileKey) { mutableIntStateOf(0) }
    var currentPageIndex by remember(fileKey) { mutableIntStateOf(0) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPage by remember { mutableStateOf(false) }
    var renderError by remember(fileKey) { mutableStateOf<String?>(null) }

    var zoom by remember(fileKey, currentPageIndex) { mutableFloatStateOf(1f) }
    var panOffset by remember(fileKey, currentPageIndex) { mutableStateOf(Offset.Zero) }

    // Render current page using Android PdfRenderer safely off the main thread
    LaunchedEffect(fileKey, currentPageIndex, isGenerating) {
        if (isGenerating || pdfFile == null) {
            if (isGenerating) {
                isRenderingPage = false
                renderError = null
            }
            val old = renderedBitmap
            renderedBitmap = null
            pageCount = 0
            if (old != null && !old.isRecycled) {
                old.recycle()
            }
            return@LaunchedEffect
        }
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
            val old = renderedBitmap
            renderedBitmap = null
            pageCount = 0
            isRenderingPage = false
            renderError = "File PDF tidak ditemukan atau kosong"
            if (old != null && !old.isRecycled) {
                old.recycle()
            }
            return@LaunchedEffect
        }
        isRenderingPage = true
        renderError = null
        val targetPath = pdfFile.absolutePath
        val result = withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var page: PdfRenderer.Page? = null
            try {
                val targetFile = File(targetPath)
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    return@withContext Triple<Bitmap?, Int, String?>(null, 0, "File PDF tidak ditemukan atau kosong")
                }
                pfd = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val total = renderer.pageCount
                if (total <= 0) {
                    return@withContext Triple<Bitmap?, Int, String?>(null, 0, "Dokumen PDF kosong")
                }
                val safeIdx = currentPageIndex.coerceIn(0, total - 1)
                page = renderer.openPage(safeIdx)
                // Render at ~2.2x resolution for crisp monospace numbers while staying memory-safe
                val scale = minOf(2.2f, 1500f / maxOf(page.width, 1).toFloat())
                val bmpW = (page.width * scale).toInt().coerceAtLeast(1)
                val bmpH = (page.height * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(AndroidColor.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                Triple(bmp, total, null)
            } catch (e: Exception) {
                Triple<Bitmap?, Int, String?>(null, 0, e.message ?: "Gagal merender PDF")
            } finally {
                runCatching { page?.close() }
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
        if (!isActive) {
            val unused = result.first
            if (unused != null && !unused.isRecycled) unused.recycle()
            return@LaunchedEffect
        }
        val old = renderedBitmap
        renderedBitmap = result.first
        pageCount = result.second
        if (result.second > 0 && currentPageIndex >= result.second) {
            currentPageIndex = result.second - 1
        }
        renderError = result.third
        isRenderingPage = false
        if (old != null && old !== result.first && !old.isRecycled) {
            old.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val bmp = renderedBitmap
            renderedBitmap = null
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (pageCount > 0) "$subtitle • $pageCount hal." else subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (zoom > 1.05f) {
                                zoom = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoom = 1.9f
                            }
                        },
                        enabled = renderedBitmap != null,
                        modifier = Modifier.testTag("pdf_preview_zoom_btn")
                    ) {
                        Icon(
                            if (zoom > 1.05f) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                            contentDescription = if (zoom > 1.05f) "Perkecil" else "Perbesar",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("pdf_preview_close_btn")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Tutup Preview PDF",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                // Document canvas viewport
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clipToBounds()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val activeError = errorMessage ?: renderError
                    when {
                        isGenerating || (isRenderingPage && renderedBitmap == null) -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    "Menyiapkan preview PDF...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        activeError != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    "Preview PDF tidak dapat ditampilkan",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    activeError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        renderedBitmap != null -> {
                            val bmp = renderedBitmap!!
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                shadowElevation = 4.dp,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(currentPageIndex) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (zoom > 1.05f) {
                                                    zoom = 1f
                                                    panOffset = Offset.Zero
                                                } else {
                                                    zoom = 2f
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(currentPageIndex) {
                                        detectTransformGestures { _, pan, gestureZoom, _ ->
                                            val nextZoom = (zoom * gestureZoom).coerceIn(1f, 3.5f)
                                            zoom = nextZoom
                                            if (nextZoom <= 1.01f) {
                                                panOffset = Offset.Zero
                                            } else {
                                                val maxPanX = (size.width * (nextZoom - 1f)) / 2f
                                                val maxPanY = (size.height * (nextZoom - 1f)) / 2f
                                                panOffset = Offset(
                                                    x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                                    y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                                )
                                            }
                                        }
                                    }
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = "Halaman PDF ${currentPageIndex + 1} dari $pageCount",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(
                                            scaleX = zoom,
                                            scaleY = zoom,
                                            translationX = panOffset.x,
                                            translationY = panOffset.y
                                        )
                                )
                            }
                            if (isRenderingPage) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                            }
                        }
                    }
                }

                // Multi-page navigation bar
                if (pageCount > 1) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { if (currentPageIndex > 0) currentPageIndex -= 1 },
                            enabled = currentPageIndex > 0 && !isRenderingPage,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pdf_preview_prev_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Sebelumnya")
                        }
                        Text(
                            "Hal. ${currentPageIndex + 1} / $pageCount",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(
                            onClick = { if (currentPageIndex < pageCount - 1) currentPageIndex += 1 },
                            enabled = currentPageIndex < pageCount - 1 && !isRenderingPage,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pdf_preview_next_page_btn")
                        ) {
                            Text("Berikutnya")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
                        }
                    }
                }

                // Bottom action dock
                HorizontalDivider()
                val activeActionEnabled = pdfFile != null &&
                    !isGenerating &&
                    errorMessage == null &&
                    renderError == null &&
                    pdfFile.exists() &&
                    pdfFile.length() > 0L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { pdfFile?.let(onPrint) },
                        enabled = activeActionEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pdf_preview_print_btn")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print PDF")
                    }
                    FilledTonalButton(
                        onClick = { pdfFile?.let(onShare) },
                        enabled = activeActionEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pdf_preview_share_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan PDF")
                    }
                }
            }
        }
    }
}

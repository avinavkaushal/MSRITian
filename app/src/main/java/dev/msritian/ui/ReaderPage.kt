package dev.msritian.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Point
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ext.SdkExtensions
import dev.msritian.resources.PdfSearchMode
import dev.msritian.resources.findPdfHighlightBounds
import dev.msritian.resources.pdfExtensionMatches
import dev.msritian.resources.canSearchPdfOnExtension
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.toArgb
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.createBitmap
import dev.msritian.resources.PdfLink
import dev.msritian.resources.PdfSelectionResult
import dev.msritian.resources.pdfExtensionLinks
import dev.msritian.resources.pdfLinks
import dev.msritian.resources.readPdf
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val renderLock = Mutex()
internal const val MaxBitmapWidth = 2048
private const val MaxBitmapHeight = 3072
private const val MaxBitmapPixels = 4.0 * 1024 * 1024
private data class RenderedPage(val bitmap: Bitmap, val width: Int, val height: Int, val highlighted: Boolean)

@Composable
internal fun PdfPage(
    file: File,
    index: Int,
    pixels: Int,
    highlight: String,
    minAspectRatio: Float,
    selection: PdfSelectionResult.Text?,
    dimmed: Boolean,
    searchMode: PdfSearchMode = PdfSearchMode.NativePhrase,
    follow: (PdfLink) -> Unit,
    select: (Point, Point) -> Unit,
) {
    var rendered by remember(file, index) { mutableStateOf<RenderedPage?>(null) }
    var failed by remember(file, index) { mutableStateOf(false) }
    val selectText by rememberUpdatedState(select)
    val followLink by rememberUpdatedState(follow)
    val highlightColor = MsritianTheme.colors.accent.copy(alpha = .32f).toArgb()
    LaunchedEffect(file, index, pixels, highlight, searchMode, highlightColor) {
        failed = false
        // Debounce zoom renders, but clear stale highlights immediately.
        val clearing = rendered?.highlighted == true && highlight.isEmpty()
        if (rendered != null && !clearing) delay(120)
        val canHighlight = searchMode == PdfSearchMode.NativePhrase ||
            searchMode == PdfSearchMode.IndexedWithHighlights
        val page = withContext(Dispatchers.IO) {
            renderLock.withLock {
                // Searched before rendering, so only one renderer has the file open at a time.
                val matches = if (canHighlight && highlight.isNotBlank() &&
                    Build.VERSION.SDK_INT < 35 && canSearchPdfOnExtension()
                ) {
                    pdfResult { file.pdfExtensionMatches(index, highlight, searchMode) }.orEmpty()
                } else emptyList()
                pdfResult {
                    file.readPdf { pdf ->
                        if (index !in 0 until pdf.pageCount) return@readPdf null
                        pdf.openPage(index).use {
                            val found = if (canHighlight && highlight.isNotBlank() && Build.VERSION.SDK_INT >= 35) {
                                findPdfHighlightBounds(highlight, searchMode) { term ->
                                    pdfResult { it.searchText(term) }.orEmpty().flatMap { match -> match.bounds }
                                }
                            } else matches
                            RenderedPage(it.renderBitmap(pixels, found, highlightColor), it.width, it.height, found.isNotEmpty())
                        }
                    }
                }
            }
        }
        if (page != null) rendered = page
        else failed = true
    }
    val links by produceState(emptyList<PdfLink>(), file, index) {
        value = withContext(Dispatchers.IO) {
            renderLock.withLock {
                pdfResult {
                    when {
                        Build.VERSION.SDK_INT >= 35 -> file.readPdf { pdf ->
                            if (index !in 0 until pdf.pageCount) return@readPdf emptyList()
                            pdf.openPage(index).use { it.pdfLinks() }
                        }
                        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13 -> file.pdfExtensionLinks(index)
                        else -> emptyList()
                    }
                }.orEmpty()
            }
        }
    }
    val page = rendered
    if (page != null) {
        val aspectRatio = (page.width.toFloat() / page.height).coerceIn(minAspectRatio, 5f)
        val tint = MsritianTheme.colors.accent.copy(alpha = .32f)
        Image(
            page.bitmap.asImageBitmap(), "Page ${index + 1}",
            Modifier.fillMaxWidth().aspectRatio(aspectRatio)
                .semantics {
                    if (links.isNotEmpty()) customActions = links.distinctBy {
                        when (it) {
                            is PdfLink.Page -> it.number
                            is PdfLink.Web -> it.uri
                        }
                    }.take(20).map { link ->
                        val label = when (link) {
                            is PdfLink.Page -> "Go to page ${link.number}"
                            is PdfLink.Web -> "Open ${link.uri}"
                        }
                        CustomAccessibilityAction(label) { followLink(link); true }
                    }
                }
                .pointerInput(page.width, page.height, links) {
                    if (links.isEmpty()) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val point = pdfPoint(down.position, size.width, size.height, page)
                        val link = links.firstOrNull { link -> link.bounds.any { it.contains(point.x, point.y) } }
                            ?: return@awaitEachGesture
                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            waitForUpOrCancellation()
                        } ?: return@awaitEachGesture
                        if ((up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                            up.consume()
                            followLink(link)
                        }
                    }
                }
                .pointerInput(page.width, page.height) {
                    fun point(position: Offset): Point {
                        val point = pdfPoint(position, size.width, size.height, page)
                        return Point(
                            point.x.roundToInt().coerceIn(0, page.width - 1),
                            point.y.roundToInt().coerceIn(0, page.height - 1),
                        )
                    }
                    var start = Offset.Zero
                    var end = Offset.Zero
                    detectDragGesturesAfterLongPress(
                        onDragStart = { start = it; end = it; selectText(point(it), point(it)) },
                        onDrag = { change, delta ->
                            change.consume()
                            end += delta
                            selectText(point(start), point(end))
                        },
                    )
                }
                .drawWithContent {
                    drawContent()
                    val scale = minOf(size.width / page.width, size.height / page.height)
                    val x = (size.width - page.width * scale) / 2
                    val y = (size.height - page.height * scale) / 2
                    selection?.bounds?.forEach { rect ->
                        drawRect(tint, Offset(x + rect.left * scale, y + rect.top * scale),
                            Size(rect.width() * scale, rect.height() * scale), blendMode = BlendMode.Multiply)
                    }
                    if (dimmed) drawRect(GlassBlack.copy(alpha = .32f), Offset(x, y),
                        Size(page.width * scale, page.height * scale))
                },
        )
    } else {
        Box(Modifier.fillMaxWidth().aspectRatio(maxOf(0.707f, minAspectRatio)), contentAlignment = Alignment.Center) {
            if (failed) Text("Page ${index + 1} unavailable") else CircularProgressIndicator()
        }
    }
}

private fun pdfPoint(position: Offset, width: Int, height: Int, page: RenderedPage): Offset {
    val scale = minOf(width.toFloat() / page.width, height.toFloat() / page.height)
    val origin = Offset((width - page.width * scale) / 2, (height - page.height * scale) / 2)
    return (position - origin) / scale
}

internal suspend fun renderPdfThumbnail(file: File, index: Int): Bitmap? = renderLock.withLock {
    pdfResult {
        file.readPdf { pdf ->
            if (index !in 0 until pdf.pageCount) return@readPdf null
            pdf.openPage(index).use { it.renderBitmap(216) }
        }
    }
}

private fun PdfRenderer.Page.renderBitmap(
    pixels: Int,
    matches: List<RectF> = emptyList(),
    matchColor: Int = 0,
): Bitmap {
    val pageWidth = width.toDouble()
    val pageHeight = height.toDouble()
    check(pageWidth > 0 && pageHeight > 0)
    val scale = minOf(pixels / pageWidth, MaxBitmapHeight / pageHeight, sqrt(MaxBitmapPixels / (pageWidth * pageHeight)))
    val bitmapWidth = ceil(pageWidth * scale).toInt().coerceIn(1, pixels)
    val bitmapHeight = ceil(pageHeight * scale).toInt().coerceIn(1, MaxBitmapHeight)
    val transform = Matrix().apply { setScale(scale.toFloat(), scale.toFloat()) }
    return createBitmap(bitmapWidth, bitmapHeight).apply {
        eraseColor(Color.WHITE)
        render(this, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        if (matches.isNotEmpty()) {
            val canvas = Canvas(this)
            canvas.concat(transform)
            val paint = Paint().apply {
                color = matchColor
                blendMode = android.graphics.BlendMode.MULTIPLY
            }
            matches.forEach { canvas.drawRect(it, paint) }
        }
    }
}

internal inline fun <T> pdfResult(read: () -> T): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

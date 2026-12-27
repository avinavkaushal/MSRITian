package dev.msritian.resources

import android.graphics.Point
import android.graphics.RectF
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import java.io.File

internal sealed interface PdfSelectionResult {
    data class Text(val value: String, val bounds: List<RectF>) : PdfSelectionResult
    data object NoText : PdfSelectionResult
    data object MissedText : PdfSelectionResult
}

internal fun supportsPdfTextSelection(): Boolean =
    Build.VERSION.SDK_INT >= 35 || SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13

internal fun File.selectPdfText(page: Int, start: Point, end: Point): PdfSelectionResult = when {
    Build.VERSION.SDK_INT >= 35 -> selectPlatformText(page, start, end)
    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13 -> selectExtensionText(page, start, end)
    else -> PdfSelectionResult.MissedText
}

@RequiresApi(35)
private fun File.selectPlatformText(page: Int, start: Point, end: Point) = readPdf { pdf ->
    pdf.openPage(page).use { content ->
        chooseText(start, end, { content.textContents }, content::selectContent)
    }
}

@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun File.selectExtensionText(page: Int, start: Point, end: Point): PdfSelectionResult =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRendererPreV(descriptor).use { pdf ->
            pdf.openPage(page).use { content ->
                chooseText(start, end, { content.textContents }, content::selectContent)
            }
        }
    }

@Suppress("NewApi") // Both callers guard the corresponding platform or SDK extension.
private fun chooseText(
    start: Point,
    end: Point,
    contents: () -> List<PdfPageTextContent>,
    select: (SelectionBoundary, SelectionBoundary) -> PageSelection?,
): PdfSelectionResult {
    val selected = select(SelectionBoundary(start), SelectionBoundary(end))?.selectedTextContents.orEmpty()
    val text = selected.joinToString("\n") { it.text }.trim()
    if (text.isNotEmpty()) return PdfSelectionResult.Text(text, selected.flatMap { it.bounds })
    return if (contents().any { it.text.isNotBlank() }) PdfSelectionResult.MissedText else PdfSelectionResult.NoText
}

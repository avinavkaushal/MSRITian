package dev.msritian.resources

import android.graphics.RectF
import android.graphics.pdf.PdfRendererPreV
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresExtension
import java.io.File

private val PdfIndexWordPattern = Regex("[a-z0-9]+")

internal enum class PdfSearchMode {
    /** Exact trimmed phrase matching and highlighting via platform PDF text search. */
    NativePhrase,

    /** Whole-word AND matching via bundled `.idx`, with aligned phrase-first/term highlighting. */
    IndexedWithHighlights,

    /** Whole-word AND matching via bundled `.idx`; platform cannot supply highlight geometry. */
    IndexedPagesOnly,

    Unavailable,
}

internal fun pdfSearchMode(hasIndex: Boolean, nativeSearchSupported: Boolean): PdfSearchMode = when {
    hasIndex && nativeSearchSupported -> PdfSearchMode.IndexedWithHighlights
    hasIndex -> PdfSearchMode.IndexedPagesOnly
    nativeSearchSupported -> PdfSearchMode.NativePhrase
    else -> PdfSearchMode.Unavailable
}

/** Text search is in the platform from API 35, and on API 31-34 through S extension 13. */
@ChecksSdkIntAtLeast(api = 13, extension = Build.VERSION_CODES.S)
internal fun canSearchPdfOnExtension(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13

internal fun supportsNativePdfSearch(): Boolean =
    Build.VERSION.SDK_INT >= 35 || canSearchPdfOnExtension()

/** Tokenizes [query] identically to [searchPages] without dropping trailing terms. */
internal fun pdfSearchTerms(query: String): List<String> =
    PdfIndexWordPattern.findAll(query.lowercase()).map { it.value }.distinct().toList()

/**
 * Computes highlight geometry aligned with the active [mode]:
 * - [PdfSearchMode.NativePhrase]: exact trimmed phrase only (matches page search 1:1).
 * - [PdfSearchMode.IndexedWithHighlights]: exact phrase when present on the page, otherwise all
 *   distinct index terms (no word cap).
 * - [PdfSearchMode.IndexedPagesOnly] / [PdfSearchMode.Unavailable]: no geometry available.
 */
internal fun <T> findPdfHighlightBounds(
    query: String,
    mode: PdfSearchMode,
    search: (String) -> List<T>,
): List<T> {
    val phrase = query.trim()
    if (phrase.isEmpty()) return emptyList()
    return when (mode) {
        PdfSearchMode.NativePhrase -> search(phrase)
        PdfSearchMode.IndexedWithHighlights -> {
            val terms = pdfSearchTerms(phrase)
            when (terms.size) {
                0 -> emptyList()
                1 -> search(terms.single())
                else -> search(phrase).ifEmpty { terms.flatMap(search) }
            }
        }
        PdfSearchMode.IndexedPagesOnly, PdfSearchMode.Unavailable -> emptyList()
    }
}

/** Keeps distinct, sorted one-based page numbers within `1..pageCount`. */
internal fun sanitizePdfMatchPages(pages: Iterable<Int>, pageCount: Int): List<Int> {
    if (pageCount < 1) return emptyList()
    return pages.filter { it in 1..pageCount }.distinct().sorted()
}

/**
 * Validates indexed search hits against [pageCount].
 * Returns `null` when [pageCount] is invalid or when every returned hit falls outside the PDF.
 */
internal fun resolveIndexedSearchPages(rawPages: List<Int>, pageCount: Int): List<Int>? {
    if (pageCount < 1) return null
    val valid = sanitizePdfMatchPages(rawPages, pageCount)
    if (rawPages.isNotEmpty() && valid.isEmpty()) return null
    return valid
}

internal fun formatPdfMatchCount(
    query: String,
    results: List<Int>?,
    failed: Boolean,
    currentPage: Int,
): String = when {
    query.isBlank() -> ""
    failed -> "!"
    results == null -> "…"
    results.isEmpty() -> "0"
    currentPage in results -> "${results.indexOf(currentPage) + 1}/${results.size}"
    else -> "—/${results.size}"
}

internal fun formatPdfMatchDescription(
    query: String,
    results: List<Int>?,
    failed: Boolean,
    currentPage: Int,
    mode: PdfSearchMode,
): String = when {
    failed -> "Couldn’t search this PDF"
    query.isBlank() -> ""
    results == null -> "Searching…"
    results.isEmpty() -> "No matching pages"
    else -> {
        val base = if (currentPage in results) {
            "${results.indexOf(currentPage) + 1} of ${results.size} matching pages"
        } else {
            "${results.size} matching pages"
        }
        if (mode == PdfSearchMode.IndexedPagesOnly) "$base, highlights unavailable" else base
    }
}

internal fun pdfSearchNotice(mode: PdfSearchMode): String? =
    if (mode == PdfSearchMode.IndexedPagesOnly) {
        "Page matches only · Highlights unavailable on this Android version"
    } else null

/** Match rectangles, in PDF page coordinates, aligned with [mode] on one page. */
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
internal fun File.pdfExtensionMatches(index: Int, query: String, mode: PdfSearchMode): List<RectF> {
    if (index < 0 || query.isBlank()) return emptyList()
    return ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRendererPreV(fd).use { pdf ->
            if (index !in 0 until pdf.pageCount) return emptyList()
            pdf.openPage(index).use { page ->
                findPdfHighlightBounds(query, mode) { term ->
                    page.searchText(term).flatMap { it.bounds }
                }
            }
        }
    }
}

/** One-based numbers of the pages containing [term]. */
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
internal fun File.pdfExtensionPages(term: String, checkActive: () -> Unit): List<Int> =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRendererPreV(fd).use { pdf ->
            (0 until pdf.pageCount).filter { index ->
                checkActive()
                pdf.openPage(index).use { it.searchText(term).isNotEmpty() }
            }.map { it + 1 }
        }
    }

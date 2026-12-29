package dev.msritian.resources

import android.graphics.RectF
import android.graphics.pdf.PdfRendererPreV
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresExtension
import java.io.File

/** Text search is in the platform from API 35, and on API 31-34 through S extension 13. */
@ChecksSdkIntAtLeast(api = 13, extension = Build.VERSION_CODES.S)
internal fun canSearchPdfOnExtension(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13

/** Match rectangles, in PDF page coordinates, for every word on one page. */
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
internal fun File.pdfExtensionMatches(index: Int, words: List<String>): List<RectF> =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRendererPreV(fd).use { pdf ->
            pdf.openPage(index).use { page -> words.flatMap { word -> page.searchText(word).flatMap { it.bounds } } }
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

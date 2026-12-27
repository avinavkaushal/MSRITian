package dev.msritian.resources

import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageGotoLinkContent
import android.graphics.pdf.content.PdfPageLinkContent
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import java.io.File

internal sealed interface PdfLink {
    val bounds: List<RectF>

    data class Page(override val bounds: List<RectF>, val number: Int) : PdfLink
    data class Web(override val bounds: List<RectF>, val uri: Uri) : PdfLink
}

@RequiresApi(35)
internal fun PdfRenderer.Page.pdfLinks(): List<PdfLink> = pdfLinks(gotoLinks, linkContents)

@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
internal fun File.pdfExtensionLinks(index: Int): List<PdfLink> =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRendererPreV(fd).use { pdf ->
            pdf.openPage(index).use { pdfLinks(it.gotoLinks, it.linkContents) }
        }
    }

@Suppress("NewApi") // Called only through the guarded API 35 and extension 13 entry points.
private fun pdfLinks(destinations: List<PdfPageGotoLinkContent>, urls: List<PdfPageLinkContent>): List<PdfLink> =
    buildList {
        destinations.forEach { add(PdfLink.Page(it.bounds, it.destination.pageNumber + 1)) }
        urls.forEach {
            val uri = it.uri
            if (uri.scheme.equals("https", true) || uri.scheme.equals("http", true) || uri.scheme.equals("mailto", true)) {
                add(PdfLink.Web(it.bounds, uri))
            }
        }
    }

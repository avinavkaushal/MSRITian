package dev.msritian.export

import android.graphics.Canvas
import androidx.compose.ui.graphics.toArgb
import dev.msritian.ui.msritianLightColors
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.room.withTransaction
import dev.msritian.data.AcademicDatabase
import dev.msritian.ui.belongsToAccount
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate

internal data class PdfExportSummary(
    val semester: Int,
    val courseCount: Int,
    val pageCount: Int,
)

internal object AndroidPdfExporter {
    private const val PAGE_WIDTH = 595 // A4 width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN_X = 40f
    private const val MARGIN_TOP = 42f
    private const val MARGIN_BOTTOM = 48f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)

    // Printed reports always use the light palette.
    private val paper = msritianLightColors()
    private val ACCENT_COLOR = paper.accent.toArgb()
    private val TEXT_COLOR = paper.textPrimary.toArgb()
    private val MUTED_COLOR = paper.textSecondary.toArgb()
    private val BORDER_COLOR = paper.divider.toArgb()
    private val CARD_BG_COLOR = paper.background.toArgb()

    suspend fun buildAndRenderSemesterPdfBytes(
        database: AcademicDatabase,
        accountId: String,
        accountUsn: String?,
        profileId: String,
        options: PdfReportOptions,
        clock: Clock,
    ): Pair<ByteArray, PdfExportSummary> {
        val dao = database.academicDao()
        val (profile, snapshots) = database.withTransaction {
            val prof = requireNotNull(dao.findProfile(profileId)) { "Selected semester was not found." }
            require(!prof.demo && prof.belongsToAccount(accountId)) {
                "Only active account semesters can be exported."
            }
            val codes = dao.findCourseCodes(prof.id)
            val list = codes.mapNotNull { code -> dao.findCourse("${prof.id}:$code") }
            prof to list
        }

        val report = AcademicPdfReportBuilder.build(
            accountId = accountId,
            accountUsn = accountUsn,
            profile = profile,
            snapshots = snapshots,
            today = LocalDate.now(clock),
            generatedAtMillis = clock.millis(),
            zoneId = clock.zone,
            options = options,
        )
        val buffer = ByteArrayOutputStream()
        val pageCount = writePdfToStream(report, buffer)
        return buffer.toByteArray() to PdfExportSummary(
            semester = profile.semester,
            courseCount = report.courses.size,
            pageCount = pageCount,
        )
    }

    suspend fun exportSemesterPdf(
        database: AcademicDatabase,
        accountId: String,
        accountUsn: String?,
        profileId: String,
        options: PdfReportOptions,
        clock: Clock,
        output: OutputStream,
    ): PdfExportSummary {
        val (bytes, summary) = buildAndRenderSemesterPdfBytes(
            database = database,
            accountId = accountId,
            accountUsn = accountUsn,
            profileId = profileId,
            options = options,
            clock = clock,
        )
        output.write(bytes)
        output.flush()
        return summary
    }

    internal fun writePdfToStream(report: PdfReportDocument, output: OutputStream): Int {
        val doc = PdfDocument()
        try {
            val renderer = Renderer(doc, report)
            val totalPages = renderer.render()
            doc.writeTo(output)
            output.flush()
            return totalPages
        } finally {
            doc.close()
        }
    }

    private class Renderer(
        private val doc: PdfDocument,
        private val report: PdfReportDocument,
    ) {
        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_COLOR
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val h2Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_COLOR
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_COLOR
            textSize = 10.5f
            typeface = Typeface.DEFAULT
        }
        private val bodyBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_COLOR
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED_COLOR
            textSize = 9.5f
            typeface = Typeface.DEFAULT
        }
        private val accentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT_COLOR
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            strokeWidth = 1f
        }
        private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CARD_BG_COLOR
            style = Paint.Style.FILL
        }
        private val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT_COLOR
            style = Paint.Style.FILL
        }

        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = MARGIN_TOP

        fun render(): Int {
            startPage()
            drawHeaderBlock()
            drawOverallSummaryBlock()
            if (report.courses.isEmpty()) {
                ensureSpace(32f)
                y = drawWrappedText("No courses saved in this semester.", mutedPaint, MARGIN_X, y, CONTENT_WIDTH) + 8f
            } else {
                for (course in report.courses) {
                    drawCourseSection(course)
                }
            }
            finishCurrentPage()
            return pageNumber
        }

        private fun startPage() {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = doc.startPage(info)
            currentPage = page
            canvas = page.canvas.apply {
                drawColor(paper.surface.toArgb())
                drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 6f, accentBarPaint)
            }
            y = MARGIN_TOP
        }

        private fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            val footerY = PAGE_HEIGHT - 26f
            c.drawLine(MARGIN_X, footerY - 12f, PAGE_WIDTH - MARGIN_X, footerY - 12f, linePaint)
            val pageLabel = "Page $pageNumber"
            val labelWidth = mutedPaint.measureText(pageLabel)
            val maxDisclaimerWidth = (CONTENT_WIDTH - labelWidth - 12f).coerceAtLeast(120f)
            val disclaimerLayout = buildLayout(report.footerDisclaimer, mutedPaint, maxDisclaimerWidth)
            disclaimerLayout.drawAt(c, MARGIN_X, footerY - 9f)
            c.drawText(pageLabel, PAGE_WIDTH - MARGIN_X - labelWidth, footerY, mutedPaint)
            doc.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
                startPage()
            }
        }

        private fun drawHeaderBlock() {
            val c = requireNotNull(canvas)
            c.drawText("MSRITIAN", MARGIN_X, y + 10f, accentPaint)
            y += 18f
            y = drawWrappedText(report.title, titlePaint, MARGIN_X, y, CONTENT_WIDTH) + 4f
            val identityParts = listOfNotNull(
                report.studentName,
                report.semesterLabel,
                report.metadataLine,
                report.usnLine,
            ).joinToString(" · ")
            y = drawWrappedText(identityParts, bodyBoldPaint, MARGIN_X, y, CONTENT_WIDTH) + 2f
            y = drawWrappedText(report.generatedLabel, mutedPaint, MARGIN_X, y, CONTENT_WIDTH) + 12f
        }

        private fun drawOverallSummaryBlock() {
            val headlineLayout = buildLayout(
                "Overall attendance: ${report.overallPercentText}",
                h2Paint,
                CONTENT_WIDTH - 24f,
            )
            val detailLayout = buildLayout(
                "${report.overallCoverageText} · ${report.belowTargetText}",
                mutedPaint,
                CONTENT_WIDTH - 24f,
            )
            val boxHeight = maxOf(54f, 12f + headlineLayout.height + 5f + detailLayout.height + 12f)
            ensureSpace(boxHeight + 16f)
            val c = requireNotNull(canvas)
            val boxTop = y
            c.drawRoundRect(
                MARGIN_X,
                boxTop,
                PAGE_WIDTH - MARGIN_X,
                boxTop + boxHeight,
                8f,
                8f,
                cardBgPaint,
            )
            c.drawRoundRect(
                MARGIN_X,
                boxTop,
                PAGE_WIDTH - MARGIN_X,
                boxTop + boxHeight,
                8f,
                8f,
                cardBorderPaint,
            )
            var innerY = boxTop + 11f
            headlineLayout.drawAt(c, MARGIN_X + 12f, innerY)
            innerY += headlineLayout.height + 5f
            detailLayout.drawAt(c, MARGIN_X + 12f, innerY)
            y = boxTop + boxHeight + 16f
        }

        private fun drawCourseSection(course: PdfCourseSection) {
            val rightText = "${course.attendanceText} · ${course.finalCieText}"
            val rightW = bodyBoldPaint.measureText(rightText)
            val stackHeaderRight = rightW > CONTENT_WIDTH * 0.48f
            val titleWidth = if (stackHeaderRight) CONTENT_WIDTH else (CONTENT_WIDTH - rightW - 14f).coerceAtLeast(140f)
            val titleLayout = buildLayout("${course.code} · ${course.name}", h2Paint, titleWidth)
            val metaHeight = 36f + if (stackHeaderRight) 16f else 0f
            val assessHeight = if (course.assessments.isEmpty()) 18f else course.assessments.size * 18f + 6f
            val totalBlockHeight = titleLayout.height + metaHeight + assessHeight + 16f
            ensureSpace(totalBlockHeight.coerceAtMost(260f))

            val c = requireNotNull(canvas)
            c.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, linePaint)
            y += 10f

            if (!stackHeaderRight) {
                c.drawText(rightText, PAGE_WIDTH - MARGIN_X - rightW, y + 12f, bodyBoldPaint)
            }
            titleLayout.drawAt(c, MARGIN_X, y)
            y += titleLayout.height + 4f
            if (stackHeaderRight) {
                y = drawWrappedText(rightText, bodyBoldPaint, MARGIN_X, y, CONTENT_WIDTH) + 3f
            }

            val details = listOfNotNull(
                course.typeLabel,
                course.countsText,
                course.thresholdText,
                course.sourceDateText,
            ).joinToString(" · ")
            y = drawWrappedText(details, mutedPaint, MARGIN_X, y, CONTENT_WIDTH) + 4f

            if (course.assessments.isEmpty()) {
                ensureSpace(18f)
                y = drawWrappedText("Assessments: None recorded", mutedPaint, MARGIN_X + 10f, y, CONTENT_WIDTH - 10f) + 4f
            } else {
                for (item in course.assessments) {
                    val left = item.label
                    val right = listOfNotNull(item.scoreText, item.classAverageText).joinToString(" · ")
                    val rW = bodyPaint.measureText(right)
                    if (rW > CONTENT_WIDTH * 0.52f) {
                        val leftLayout = buildLayout(left, bodyPaint, CONTENT_WIDTH - 10f)
                        val rightLayout = buildLayout(right, mutedPaint, CONTENT_WIDTH - 10f)
                        val rowHeight = leftLayout.height + rightLayout.height + 5f
                        ensureSpace(rowHeight + 2f)
                        val cNow = requireNotNull(canvas)
                        leftLayout.drawAt(cNow, MARGIN_X + 10f, y)
                        rightLayout.drawAt(cNow, MARGIN_X + 10f, y + leftLayout.height + 2f)
                        y += rowHeight
                    } else {
                        val leftWidth = (CONTENT_WIDTH - 10f - rW - 12f).coerceAtLeast(120f)
                        val leftLayout = buildLayout(left, bodyPaint, leftWidth)
                        val rowHeight = maxOf(16f, leftLayout.height + 3f)
                        ensureSpace(rowHeight + 2f)
                        val cNow = requireNotNull(canvas)
                        leftLayout.drawAt(cNow, MARGIN_X + 10f, y)
                        cNow.drawText(right, PAGE_WIDTH - MARGIN_X - rW, y + 11f, bodyPaint)
                        y += rowHeight
                    }
                }
            }
            y += 8f
        }

        private fun buildLayout(text: String, paint: TextPaint, width: Float): StaticLayout =
            StaticLayout.Builder
                .obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()

        private fun drawWrappedText(
            text: String,
            paint: TextPaint,
            x: Float,
            topY: Float,
            width: Float,
        ): Float {
            val layout = buildLayout(text, paint, width)
            layout.drawAt(requireNotNull(canvas), x, topY)
            return topY + layout.height
        }

        private fun StaticLayout.drawAt(target: Canvas, x: Float, y: Float) {
            target.save()
            target.translate(x, y)
            draw(target)
            target.restore()
        }
    }
}

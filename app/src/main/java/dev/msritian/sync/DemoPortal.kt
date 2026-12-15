package dev.msritian.sync

import dev.msritian.data.*
import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads only packaged, fictional XHTML. All links resolve inside the fixture set. */
class DemoPortal(private val open: (String) -> InputStream) {
    suspend fun read(updated: Boolean, progress: suspend (Int, Int) -> Unit): AcademicBatch = withContext(Dispatchers.IO) {
        fun page(file: String): Element = open(file).use { stream ->
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream).documentElement
            root.children("body").single().also { require(it.getAttribute("data-profile") == DEMO_PROFILE) }
        }
        val dashboard = page("dashboard.xhtml")
        val profile = Profile(DEMO_PROFILE, dashboard.getAttribute("data-student"),
            dashboard.getAttribute("data-semester").toInt(), dashboard.getAttribute("data-section"), demo = true)
        val rows = dashboard.rows("courses")
        require(rows.isNotEmpty())
        val courses = rows.mapIndexed { index, row ->
            progress(index, rows.size)
            val code = row.getAttribute("data-code")
            require(code.matches(Regex("[A-Z0-9]+")))
            val links = row.getElementsByTagName("a")
            fun detail(index: Int, kind: String): Element {
                val file = (links.item(index) as Element).getAttribute("href")
                require(file == "$code-$kind.xhtml")
                val revision = if (updated && file == "CS301-marks.xhtml") "updated-" else ""
                return page(revision + file).also { require(it.getAttribute("data-code") == code) }
            }
            val attendance = detail(0, "attendance")
            val marks = detail(1, "marks")
            val counts = attendance.rows("counts").single().cells(3)
            val final = marks.rows("final").single().cells(2)
            val id = courseKey(profile.id, code)
            val course = Course(id, profile.id, code, row.children("th").single().textContent,
                CourseType.valueOf(row.getAttribute("data-type")), counts[0].optionalInt(), counts[1].optionalInt(),
                counts[2].optionalInt(), row.children("td").first().textContent.optionalNumber(),
                equalWeight = row.getAttribute("data-counting") == "equal", finalCie = final[0].optionalNumber(),
                maxCie = final[1].optionalNumber(), sourceDate = dashboard.getAttribute("data-date"))
            val assessments = marks.rows("assessments").map {
                val cells = it.cells(6)
                Assessment(id, it.getAttribute("key"), cells[0], cells[1], Publication.valueOf(cells[2]),
                    cells[3].optionalNumber(), cells[4].optionalNumber(), cells[5].optionalNumber())
            }
            val slots = attendance.rows("slots").map {
                val cells = it.cells(4)
                require(cells[3] in setOf("Present", "Absent"))
                AttendanceSlot(id, cells[0], cells[1].toInt(), cells[2].toInt(), cells[3] == "Present")
            }
            CourseSnapshot(course, assessments, slots)
        }
        AcademicBatch(profile, courses)
    }
}

private fun Element.children(tag: String) = (0 until childNodes.length).mapNotNull {
    (childNodes.item(it) as? Element)?.takeIf { child -> child.tagName == tag }
}
private fun Element.rows(id: String) = children("table").single { it.getAttribute("id") == id }.children("tr")
private fun Element.cells(size: Int) = children("td").also { require(it.size == size) }.map { it.textContent.trim() }
private fun String.optionalInt() = takeIf { it.isNotBlank() }?.toInt()
private fun String.optionalNumber() = takeIf { it.isNotBlank() }?.toDouble()

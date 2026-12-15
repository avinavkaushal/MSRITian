package dev.msritian

import dev.msritian.data.*

private val numeric = Regex("[0-9]{1,5}(\\.[0-9]{1,3})?")

// Local lab schema only. Every identifier and label is owned by the app.
internal fun browserSemester(text: String?): AcademicBatch? {
    if (text == null || text.length > 2048) return null
    return try {
        val parts = text.split('|')
        require(parts.size == 5 && parts[0] == "MSRITIAN-LAB/3")
        val date = parts[1]
        require(date in setOf("2026-06-10", "2026-06-11"))
        val revised = date == "2026-06-11"
        val profile = Profile(BROWSER_DEMO, "Firefox demo", 3, demo = true)
        fun row(index: Int, code: String, name: String, type: CourseType): CourseSnapshot {
            val fields = parts[index].split(';').iterator()
            fun next() = fields.next()
            fun number() = next().let { if (it == "-") null else it.also { require(numeric.matches(it)) }.toDouble() }
            fun count() = next().let { if (it == "-") null else it.toInt() }
            require(next() == code)
            val id = courseKey(profile.id, code)
            val percent = number()
            val course = Course(id, profile.id, code, name, type, count(), count(), count(), percent,
                equalWeight = index == 2, finalCie = number(), maxCie = number(), sourceDate = date)
            require(course.conducted != null)
            if (index != 4) require(percent != null && course.present != null && course.absent != null &&
                course.maxCie != null && course.finalCie != null)
            val slots = if (index == 2) listOf("2026-06-08","2026-06-09").map { day ->
                require(next() == day)
                val start = next().toInt()
                val end = next().toInt()
                val state = next()
                require(state in setOf("Present", "Absent"))
                AttendanceSlot(id, day, start, end, state == "Present")
            } else emptyList()
            fun mark(key: String, label: String, category: String, expected: Publication = Publication.PUBLISHED): Assessment {
                require(next() == key && next() == expected.name)
                val item = Assessment(id, key, label, category, expected, number(), number(), number())
                require(expected == Publication.INAPPLICABLE || item.maximum != null)
                return item
            }
            val marks = when (index) {
                2 -> listOf(mark("t1","T1","Test"), mark("aq1","A/Q1","Quiz"),
                    mark("t2","T2","Test", if (revised) Publication.PUBLISHED else Publication.PENDING))
                3 -> listOf(mark("check1","Practical 1","Practical"),
                    mark("exam","Written test","Test",Publication.INAPPLICABLE))
                else -> emptyList()
            }
            require(!fields.hasNext())
            return CourseSnapshot(course, marks, slots)
        }
        AcademicBatch(profile, listOf(row(2,"CS301","Data Structures",CourseType.THEORY),
            row(3,"CSL302","Digital Systems Lab",CourseType.LAB),
            row(4,"HS303","Technical Communication",CourseType.OTHER))).also {
            it.courses.forEach { snapshot -> validateCourse(profile.id, snapshot, java.time.LocalDate.now()) }
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: NoSuchElementException) {
        null
    }
}

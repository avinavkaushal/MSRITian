package dev.msritian.data

fun demoBatch(): AcademicBatch {
    val profile = Profile(DEMO_PROFILE, "Asha Rao", 3, "B", demo = true)
    val structures = Course(
        courseKey(profile.id, "CS301"), profile.id, "CS301", "Data Structures", CourseType.THEORY,
        present = 33, absent = 4, conducted = 37, reportedPercent = 89.19, equalWeight = true,
        finalCie = 47.0, maxCie = 50.0, sourceDate = "2026-06-10",
    )
    val systems = Course(
        courseKey(profile.id, "CSL302"), profile.id, "CSL302", "Digital Systems Lab", CourseType.LAB,
        present = 8, absent = 2, conducted = 10, reportedPercent = 82.5,
        finalCie = 31.0, maxCie = 40.0, sourceDate = "2026-06-10",
    )
    val seminar = Course(
        courseKey(profile.id, "HS303"), profile.id, "HS303", "Technical Communication", CourseType.OTHER,
        conducted = 0,
    )
    return AcademicBatch(profile, listOf(
        CourseSnapshot(structures, assessments = listOf(
            Assessment(structures.id, "t1", "T1", "Test", Publication.PUBLISHED, 25.0, 30.0, 22.0),
            Assessment(structures.id, "aq1", "A/Q1", "Quiz", Publication.PUBLISHED, 9.0, 10.0),
            Assessment(structures.id, "t2", "T2", "Test", Publication.PENDING, maximum = 30.0),
        ), slots = listOf(
            AttendanceSlot(structures.id, "2026-06-08", 540, 595, true),
            AttendanceSlot(structures.id, "2026-06-09", 540, 650, false),
        )),
        CourseSnapshot(systems, assessments = listOf(
            Assessment(systems.id, "check1", "Practical 1", "Practical", Publication.PUBLISHED, 0.0, 10.0),
            Assessment(systems.id, "exam", "Written test", "Test", Publication.INAPPLICABLE),
        )),
        CourseSnapshot(seminar),
    ))
}

package dev.msritian.data

import androidx.room.withTransaction

// Both fictional revisions have the same source date. Only the second publishes T2.
internal suspend fun AcademicRepository.applyDemo(batch: AcademicBatch): Boolean = database.withTransaction {
    require(batch.profile.id in setOf(DEMO_PROFILE, BROWSER_DEMO) && batch.profile.demo)
    require(batch.courses.map { it.course.code }.sorted() == listOf("CS301", "CSL302", "HS303"))
    val theory = batch.courses.single { it.course.code == "CS301" }
    val incoming = theory.assessments.single { it.key == "t2" }
    val stored = database.academicDao().findCourse(theory.course.id)?.assessments?.find { it.key == "t2" }
    if (stored?.publication == Publication.PUBLISHED && incoming.publication != Publication.PUBLISHED) {
        return@withTransaction false
    }
    applyBatch(batch)
    true
}

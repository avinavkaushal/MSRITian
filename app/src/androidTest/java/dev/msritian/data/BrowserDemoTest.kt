package dev.msritian.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.browserSemester
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BrowserDemoTest {
    @Test fun validateReplayCorrectRejectStaleAndReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = "MSRITIAN-LAB/3|2026-06-10|CS301;89.19;33;4;37;47;50;" +
            "2026-06-08;540;595;Present;2026-06-09;540;650;Absent;" +
            "t1;PUBLISHED;25;30;22;aq1;PUBLISHED;9;10;-;t2;PENDING;-;30;-|" +
            "CSL302;82.5;8;2;10;31;40;check1;PUBLISHED;0;10;-;exam;INAPPLICABLE;-;-;-|" +
            "HS303;-;-;-;0;-;-"
        val updated = original.replace("06-10","06-11").replace("PENDING;-","PUBLISHED;28.5")
            .replace("82.5","83.75")
        val name = "browser-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, AcademicDatabase::class.java, name)
            .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
            .build()
        var db = open()
        try {
            val repo = AcademicRepository(db)
            val personal = Profile("fictional", "Personal sample", 2)
            repo.applyBatch(AcademicBatch(personal))
            val initial = requireNotNull(browserSemester(original))
            assertTrue(repo.applyDemo(initial))
            val snapshot = repo.courses(BROWSER_DEMO).first()
            assertNull(snapshot.first().assessments.single { it.key == "t2" }.marks)
            assertNull(browserSemester(original.substringBeforeLast('|')))
            assertNull(browserSemester(original.replace("CS301", "CSL302")))
            assertNull(browserSemester(original.replace("25;30", "99;30")))
            assertTrue(repo.applyDemo(initial))
            assertEquals(snapshot, repo.courses(BROWSER_DEMO).first())
            assertTrue(repo.applyDemo(requireNotNull(browserSemester(updated))))
            assertFalse(repo.applyDemo(initial))
            db.close()
            db = open()
            val saved = AcademicRepository(db).courses(BROWSER_DEMO).first()
            assertEquals(3, saved.size)
            assertEquals(28.5, saved.first().assessments.single { it.key == "t2" }.marks!!, 0.0)
            assertEquals(0.0, saved[1].assessments.single { it.key == "check1" }.marks!!, 0.0)
            assertEquals(83.75, saved[1].course.reportedPercent!!, 0.0)
            assertEquals(40.0, saved[1].course.maxCie!!, 0.0)
            assertNull(saved.last().course.reportedPercent)
            assertEquals(personal, db.academicDao().findProfile(personal.id))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}

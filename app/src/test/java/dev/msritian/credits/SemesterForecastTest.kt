package dev.msritian.credits

import dev.msritian.data.Course
import dev.msritian.data.CourseType
import org.junit.Assert.*
import org.junit.Test

class SemesterForecastTest {
    @Test fun absoluteCutoffsAndExamMinimum() {
        assertNull(predictGrade(19.5, 50.0))
        assertEquals(AbsoluteGrade.A, predictGrade(20.0, 50.0))
        assertEquals(AbsoluteGrade.F, predictGrade(49.0, 17.0))
        assertEquals(AbsoluteGrade.P, predictGrade(22.5, 17.5))
        assertEquals(AbsoluteGrade.F, predictGrade(20.0, 19.5))
        assertEquals(AbsoluteGrade.O, predictGrade(40.0, 50.0))
        assertNull(AbsoluteGrade.O.requiredSee(39.5))
        assertEquals(40.5, AbsoluteGrade.A_PLUS.requiredSee(39.75))
        assertEquals(17.5, AbsoluteGrade.P.requiredSee(50.0))
        for (cie in 20..50) {
            for (grade in AbsoluteGrade.entries) {
                val need = grade.requiredSee(cie.toDouble()) ?: continue
                assertTrue(predictGrade(cie.toDouble(), need)!!.points >= grade.points)
                assertTrue(predictGrade(cie.toDouble(), need - 0.5)!!.points < grade.points)
            }
        }
    }

    @Test fun courseScopeAndPublishedEligibility() {
        val course = Course("a", "demo", "CS", "Compilers", CourseType.THEORY, finalCie = 20.0, maxCie = 50.0)
        val unknown = PublishedExamEligibility.UNKNOWN
        assertNull(course.predictionBlock(unknown))
        assertNotNull(course.predictionBlock(PublishedExamEligibility.INELIGIBLE))
        assertNotNull(course.copy(finalCie = null).predictionBlock(unknown))
        assertNotNull(course.copy(finalCie = 0.0).predictionBlock(unknown))
        assertNotNull(course.copy(maxCie = 40.0).predictionBlock(unknown))
        assertEquals(PredictionBlock.CIE_ONLY, course.copy(name = "Mini Project").predictionBlock(unknown))
        assertTrue(PredictionBlock.PENDING.manual)
        assertFalse(PredictionBlock.LOW_CIE.manual)
        assertFalse(PredictionBlock.DENIED.manual)
    }

    @Test fun weightsFailuresAndIncompleteRecords() {
        val courses = listOf(
            ForecastCourse(4.0, AbsoluteGrade.O), ForecastCourse(2.0, AbsoluteGrade.B),
            ForecastCourse(2.0, AbsoluteGrade.F), ForecastCourse(0.0, null),
        )
        assertEquals(Forecast(6.5, 8.25, 0), forecast(courses, 10.0, 8.0))
        assertNull(forecast(courses, null, 8.0).cgpa)
        assertEquals(52.0 / 6.0, forecast(courses, 0.0, null).cgpa)
        assertEquals(Forecast(null, null, 1), forecast(courses + ForecastCourse(null, AbsoluteGrade.O), 10.0, 8.0))
        assertEquals(Forecast(null, null, 1), forecast(courses + ForecastCourse(1.0, null), 10.0, 8.0))
    }
}

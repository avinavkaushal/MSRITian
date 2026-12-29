package dev.msritian.ui

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickerDateInputTest {
    private val years = 1900..2100

    @Test fun impossibleDaysNeverResolveToMonthEnd() {
        for (input in listOf("31042027", "29022027", "29021900", "00012027", "31132027")) {
            assertNull(input, parsePickerDigits(input, years))
        }
    }

    @Test fun dayFirstIncludingLeapYears() {
        assertEquals(LocalDate.of(2028, 2, 29), parsePickerDigits("29022028", years))
        assertEquals(LocalDate.of(2027, 4, 3), parsePickerDigits("03042027", years))
    }

    @Test fun rejectsIncompleteAndOutOfRangeDates() {
        for (input in listOf("", "1205", "010120270", "01011899", "01012101", "abcd2027")) {
            assertNull(input, parsePickerDigits(input, years))
        }
    }

    @Test fun typingAndPastingKeepDayFirstOrder() {
        var text = ""
        for (digit in "29022028") {
            text = requireNotNull(editPickerDate(text, text + digit, text.length + 1)).text
        }
        assertEquals("29/02/2028", text)
        assertEquals(PickerEdit(text, 10), editPickerDate("", "29022028", 8))
        assertEquals(LocalDate.of(2028, 2, 29), parsePickerText(text, years))
        assertNull(parsePickerText("29/02/2027", years))
        assertNull(parsePickerText("31/04/2027", years))
    }

    @Test fun deletingAcrossSeparatorsPreservesOtherSegments() {
        val text = "15/12/2026"
        assertEquals(PickerEdit(text, 2), editPickerDate(text, "1512/2026", 2))
        assertEquals(PickerEdit(text, 5), editPickerDate(text, "15/122026", 5))
        assertEquals(PickerEdit("1/12/2026", 1), editPickerDate(text, "1/12/2026", 1))
        assertNull(parsePickerText("1/12/2026", years))
        assertNull(editPickerDate(text, "15/12/20267", 11))
    }

    @Test fun sixMondayFirstRowsIncludeAllDatesOnce() {
        for (year in 1900..2100) for (number in 1..12) {
            val month = YearMonth.of(year, number)
            val cells = monthCells(month)
            assertEquals(42, cells.size)
            assertEquals(month.atDay(1).dayOfWeek.value - 1, cells.indexOfFirst { it != null })
            assertEquals((1..month.lengthOfMonth()).map(month::atDay), cells.filterNotNull())
        }
    }
}

package dev.msritian.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

private val inputFormat = DateTimeFormatter.ofPattern("ddMMuuuu", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun parsePickerDigits(digits: String, years: IntRange): LocalDate? {
    if (digits.length != 8) return null
    return try {
        LocalDate.parse(digits, inputFormat).takeIf { it.year in years }
    } catch (_: DateTimeParseException) {
        null
    }
}

internal data class PickerEdit(val text: String, val cursor: Int)

// Keep separators in the editable value so editing a day cannot shift the month or year.
internal fun editPickerDate(old: String, raw: String, cursor: Int): PickerEdit? {
    if (raw.any { it !in '0'..'9' && it != '/' }) return null
    if (old.length == raw.length + 1 && old.getOrNull(cursor) == '/' &&
        old.removeRange(cursor, cursor + 1) == raw && cursor < raw.length
    ) return PickerEdit(old, cursor)

    if ('/' !in raw && raw.length > 2) {
        if (raw.length > 8) return null
        val formatted = listOf(raw.take(2), raw.drop(2).take(2), raw.drop(4))
            .filter { it.isNotEmpty() }.joinToString("/")
        return PickerEdit(formatted, cursor + listOf(2, 4).count { cursor > it })
    }
    val parts = raw.split('/')
    if (parts.size > 3 || parts[0].length > 2) return null
    if (parts.size == 2 && parts[1].length == 3 && cursor == raw.length) {
        return PickerEdit(raw.dropLast(1) + "/" + raw.last(), cursor + 1)
    }
    if (parts.getOrNull(1).orEmpty().length > 2 || parts.getOrNull(2).orEmpty().length > 4) return null
    return PickerEdit(raw, cursor)
}

internal fun parsePickerText(text: String, years: IntRange): LocalDate? {
    if (text.length != 10 || text[2] != '/' || text[5] != '/') return null
    return parsePickerDigits(text.replace("/", ""), years)
}

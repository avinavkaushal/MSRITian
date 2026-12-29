package dev.msritian.resources

import java.io.IOException

private val entity = Regex("""&(#x[\da-fA-F]+|#\d+|amp|quot|apos|lt|gt|nbsp|ndash|mdash);""")
private val whitespace = Regex("""[\s\u00a0]+""")

private fun String.decoded(): String {
    if ('&' !in this) return this
    return entity.replace(this) {
        val name = it.groupValues[1]
        when (name) {
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            "lt" -> "<"
            "gt" -> ">"
            "nbsp" -> " "
            "ndash" -> "–"
            "mdash" -> "—"
            else -> {
                val number = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else name.drop(1).toIntOrNull()
                if (number != null && number in 1..0x10ffff && number !in 0xd800..0xdfff)
                    String(Character.toChars(number)) else it.value
            }
        }
    }
}

private fun String.cleanText(): String {
    val value = decoded().trim()
    for (i in value.indices) {
        val c = value[i]
        if (c == ' ' && value.getOrNull(i + 1) == ' ' || c != ' ' && c.isWhitespace()) {
            return value.replace(whitespace, " ")
        }
    }
    return value
}

// Extract only catalogue fields. Quoted attributes can contain '>' and unrelated
// data attributes must never be interpreted as class names or destinations.
private class Markup(private val html: String) {
    private var cursor = 0
    var tag = ""
    var closing = false
    private var attrs = 0
    private var end = 0

    fun attribute(key: String): String {
        var i = attrs
        while (i < end) {
            while (i < end && html[i].isWhitespace()) i++
            val start = i
            while (i < end && !html[i].isWhitespace() && html[i] != '=') i++
            val matches = i - start == key.length && html.regionMatches(start, key, 0, key.length, true)
            while (i < end && html[i].isWhitespace()) i++
            if (i >= end || html[i] != '=') continue
            i++
            while (i < end && html[i].isWhitespace()) i++
            if (i >= end) break
            val quote = html[i].takeIf { it == '"' || it == '\'' }
            if (quote != null) i++
            val value = i
            while (i < end && (if (quote != null) html[i] != quote else !html[i].isWhitespace())) i++
            if (matches) return html.substring(value, i).decoded()
            if (quote != null) i++
        }
        return ""
    }

    fun hasClass(key: String): Boolean = attribute("class").let {
        it == key || (it.contains(key) && key in it.split(whitespace))
    }

    fun next(text: StringBuilder?): Boolean {
        while (cursor < html.length) {
            val start = html.indexOf('<', cursor)
            if (start < 0) return false
            if (start > cursor) text?.append(html, cursor, start)
            if (html.startsWith("<!--", start)) {
                val close = html.indexOf("-->", start + 4)
                if (close < 0) return false
                cursor = close + 3
                continue
            }
            closing = html.startsWith("</", start)
            val name = start + if (closing) 2 else 1
            attrs = name
            while (attrs < html.length && html[attrs].isLetterOrDigit()) attrs++
            tag = when {
                attrs - name == 4 && html.startsWith("span", name) -> "span"
                attrs - name == 3 && html.startsWith("div", name) -> "div"
                attrs - name == 1 && html[name] == 'a' -> "a"
                attrs - name == 2 && html.startsWith("li", name) -> "li"
                else -> html.substring(name, attrs).lowercase()
            }
            end = attrs
            while (end < html.length && html[end] != '>') {
                val c = html[end++]
                if (c == '"' || c == '\'') {
                    val finish = html.indexOf(c, end)
                    if (finish < 0) return false
                    end = finish + 1
                }
            }
            if (end >= html.length) return false
            cursor = end + 1
            if (!closing && (tag == "script" || tag == "style")) {
                val marker = "</$tag"
                do {
                    cursor = html.indexOf("</", cursor)
                    if (cursor < 0) return false
                    if (html.regionMatches(cursor, marker, 0, marker.length, ignoreCase = true)) break
                    cursor += 2
                } while (true)
                continue
            }
            return true
        }
        return false
    }
}

private val degreeNames = setOf("B.E.", "B.Arch", "M.Tech", "M.Arch", "MBA", "MCA")
private val driveLink = Regex("""https://drive\.google\.com/file/d/([A-Za-z0-9_-]{10,100})/view(?:[?#].*)?""")
private val advertised = Regex("""\b(\d{1,3}(?:,\d{3})+|\d+)\s*papers?\b""", RegexOption.IGNORE_CASE)
private val subjectsCount = Regex("""\b([\d,]+)\s*subjects?\b""", RegexOption.IGNORE_CASE)
private fun Regex.countIn(text: String) = find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()

internal class IncompleteListing : IOException("Incomplete archive listing")

internal fun catalogueRows(html: String, strict: Boolean): List<ArchivePaper> {
    val page = Markup(html)
    val rows = linkedMapOf<String, ArchivePaper>()
    val text = StringBuilder()
    var field = ""
    var expected: Int? = null
    var groups: Int? = null
    var group = -1
    var inCourse = false
    var summary = false
    var paperDepth = 0
    var startSize = 0
    var title = ""
    var codes = ""
    var degree = ""
    var terms = emptyList<Int>()
    var id = ""
    var session = ""
    var kind = ""
    var file = ""

    fun begin(name: String) {
        text.clear()
        field = name
    }
    fun finish() {
        val raw = text.toString()
        val value = if (field == "file") raw.decoded().trim() else raw.cleanText()
        when (field) {
            "count" -> {
                if (strict && expected != null) throw IncompleteListing()
                expected = advertised.countIn(value)
                groups = subjectsCount.countIn(value)
            }
            "title" -> title = value
            "codes" -> codes = value
            "meta" -> when {
                value in degreeNames -> {
                    if (strict && degree.isNotEmpty() && degree != value) throw IncompleteListing()
                    degree = value
                }
                value.startsWith("Semester ", true) -> {
                    val parts = value.substringAfter(' ').split(',')
                    terms = parts.mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..10 } }
                    if (strict && terms.size != parts.size) throw IncompleteListing()
                }
            }
            "session" -> session = value
            "tag" -> kind = value
            "file" -> file = value
        }
        field = ""
    }
    while (page.next(if (field.isEmpty()) null else text)) {
        val tag = page.tag
        if (page.closing) {
            when (tag) {
                "main" -> break
                "p" -> if (field == "count") finish()
                "h3" -> if (field == "title") finish()
                "b" -> if (field == "codes") finish()
                "span" -> if (field == "meta" || field == "tag" || field == "session") finish()
                "small" -> if (field == "file") finish()
                "summary" -> summary = false
                "div" -> if (paperDepth > 0 && --paperDepth == 0) {
                    if (strict && (id.isEmpty() || title.isEmpty() || degree.isEmpty() ||
                            summary || field.isNotEmpty() || id in rows)) throw IncompleteListing()
                    if (id.isNotEmpty() && title.isNotEmpty() && id !in rows) {
                        rows[id] = ArchivePaper(id, title, codes, terms, session, kind, file, group,
                            if (degree.isEmpty()) emptySet() else setOf(degree))
                    }
                }
                "details" -> if (inCourse) {
                    if (strict && (paperDepth != 0 || summary || rows.size == startSize)) throw IncompleteListing()
                    inCourse = false
                }
            }
        } else when {
            tag == "p" && page.hasClass("count") -> begin("count")
            tag == "details" && page.hasClass("course") -> {
                if (strict && inCourse) throw IncompleteListing()
                inCourse = true
                group++
                startSize = rows.size
                title = ""
                codes = ""
                degree = ""
                terms = emptyList()
            }
            !inCourse -> continue
            tag == "summary" -> summary = true
            summary && tag == "h3" -> begin("title")
            summary && tag == "b" -> begin("codes")
            summary && tag == "span" && field.isEmpty() -> begin("meta")
            tag == "div" && paperDepth > 0 -> paperDepth++
            tag == "div" && page.hasClass("paper") -> {
                paperDepth = 1
                id = ""
                session = ""
                kind = ""
                file = ""
            }
            paperDepth == 0 -> continue
            tag == "span" && page.hasClass("name") -> begin("session")
            tag == "span" && page.hasClass("tag") -> {
                if (field == "session") finish()
                begin("tag")
            }
            tag == "small" -> {
                if (field == "session") finish()
                begin("file")
            }
            tag == "a" -> {
                val found = driveLink.matchEntire(page.attribute("href"))?.groupValues?.get(1) ?: continue
                if (strict && id.isNotEmpty() && found != id) throw IncompleteListing()
                id = found
            }
        }
    }
    if (strict && (rows.isEmpty() || expected != rows.size || inCourse || paperDepth != 0 ||
            (groups != null && groups != group + 1))) throw IncompleteListing()
    return rows.values.toList()
}

private val directoryLink = Regex("""/\?dept=([a-z][a-z0-9_-]{0,31})(?:&year=([1-5]|other))?""")
internal data class DirectoryLinks(val counts: Map<String, Int>, val complete: Boolean)

internal fun directoryLinks(html: String, department: String? = null): DirectoryLinks {
    val page = Markup(html)
    val result = linkedMapOf<String, Int>()
    val text = StringBuilder()
    val label = if (department == null) "small" else "em"
    var key = ""
    var capture = false
    var closed = false
    var valid = true
    while (page.next(if (capture) text else null)) {
        when {
            page.tag == "main" && page.closing -> { closed = true; break }
            page.tag == "a" && !page.closing -> {
                val href = page.attribute("href")
                val match = directoryLink.matchEntire(href)
                key = ""
                if (match == null) {
                    if (page.hasClass("dept") || href.startsWith("/?dept=")) valid = false
                    continue
                }
                val dept = match.groupValues[1]
                val year = match.groupValues[2]
                if (department == null && year.isEmpty()) key = dept
                if (department == dept && ArchiveRoute.valid(dept, year)) key = year
                if (key in result) valid = false
                if (key.isNotEmpty()) result[key] = -1
            }
            page.tag == "a" -> { key = ""; capture = false }
            key.isNotEmpty() && page.tag == label && !page.closing -> { text.clear(); capture = true }
            capture && page.tag == label && page.closing -> {
                val count = text.toString().cleanText().substringBefore(' ').replace(",", "").toIntOrNull()
                if (count != null && count >= 0) result[key] = count
                capture = false
            }
        }
    }
    return DirectoryLinks(result, closed && valid && result.isNotEmpty() && result.values.all { it >= 0 })
}

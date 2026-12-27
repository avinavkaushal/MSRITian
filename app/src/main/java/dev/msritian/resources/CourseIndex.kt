package dev.msritian.resources

import android.content.res.AssetManager
import java.io.File
import java.security.MessageDigest

internal enum class CourseGroup(val label: String) {
    CORE("Core"), ELECTIVES("Electives"), LABS("Labs"), GENERAL("General"), UNCLASSIFIED("Unclassified"),
}

internal data class CoursePage(
    val number: Int,
    val code: String,
    val title: String,
    val group: CourseGroup = CourseGroup.UNCLASSIFIED,
    val schemeSemester: Int? = null,
) {
    fun matches(input: String): Boolean {
        val key = input.uppercase().filterNot { it.isWhitespace() || it == '-' }
        if (key == code) return true
        val first = code.substringBefore('/')
        val suffix = code.substringAfter('/', "")
        if (suffix.isEmpty()) return false
        val prefix = first.dropLastWhile { it.isDigit() }
        val variant = suffix.dropWhile { it.isDigit() }
        return key == first + variant || key == prefix + suffix
    }
}

internal data class CourseIndex(val id: String, val digest: String, val pages: List<CoursePage>) {
    fun verifies(file: File): Boolean = file.pdfDigest() == digest
}

internal fun File.pdfDigest(): String {
    val hash = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            hash.update(buffer, 0, count)
        }
    }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

internal fun parseIndexes(lines: List<String>): Map<String, CourseIndex> {
    val result = mutableMapOf<String, CourseIndex>()
    var pages = mutableListOf<CoursePage>()
    for (line in lines) {
        val fields = line.split('|', limit = 5)
        if (line.startsWith('@')) {
            val id = fields[0].drop(1)
            pages = mutableListOf()
            result[id] = CourseIndex(id, fields[1], pages)
        } else {
            val group = CourseGroup.entries.firstOrNull { it.name == fields.getOrNull(3) } ?: CourseGroup.UNCLASSIFIED
            pages.add(CoursePage(fields[0].toInt(), fields[1], fields[2], group, fields.getOrNull(4)?.toIntOrNull()))
        }
    }
    return result
}

internal fun AssetManager.courseIndexes() =
    open("syllabus/courses.txt").bufferedReader().use { parseIndexes(it.readLines()) }

// The bundled inverted index contains word-to-page references only, with no PDF body.
internal fun searchPages(lines: Sequence<String>, query: String): List<Int> {
    val words = Regex("[a-z0-9]+").findAll(query.lowercase()).map { it.value }.toMutableSet()
    if (words.isEmpty()) return emptyList()
    var hits: Set<Int>? = null
    for (line in lines) {
        if (!words.remove(line.substringBefore(' '))) continue
        val pages = line.substringAfter(' ').split(',').map { it.toInt() }.toSet()
        hits = hits?.intersect(pages) ?: pages
        if (words.isEmpty()) return hits.sorted()
    }
    return emptyList()
}

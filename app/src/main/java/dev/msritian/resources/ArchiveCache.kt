package dev.msritian.resources

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal class ArchiveCache(private val directory: File) {
    private fun file(department: String, year: Int): AtomicFile {
        require(department in archiveDepartments && year in 1..4)
        val key = if (year == 1) "fy" else department
        return AtomicFile(File(directory, "$key-$year.json"))
    }

    suspend fun read(department: String, year: Int): List<ArchivePaper>? = withContext(Dispatchers.IO) {
        runCatching {
            val array = JSONArray(file(department, year).readFully().decodeToString())
            List(array.length()) { index ->
                val entry = array.getJSONObject(index)
                val semesters = entry.getJSONArray("semesters")
                ArchivePaper(
                    id = entry.getString("id"), subject = entry.getString("subject"), codes = entry.getString("codes"),
                    semesters = List(semesters.length()) { semesters.getInt(it) },
                    session = entry.getString("session"), tag = entry.getString("tag"), filename = entry.getString("filename"),
                    listingGroup = entry.optInt("listingGroup", -1).takeIf { it >= 0 },
                )
            }
        }.getOrNull()
    }

    suspend fun write(department: String, year: Int, papers: List<ArchivePaper>) = withContext(Dispatchers.IO) {
        val array = JSONArray()
        papers.forEach { paper ->
            array.put(JSONObject().put("id", paper.id).put("subject", paper.subject).put("codes", paper.codes)
                .put("semesters", JSONArray(paper.semesters)).put("session", paper.session)
                .put("tag", paper.tag).put("filename", paper.filename).put("listingGroup", paper.listingGroup))
        }
        val target = file(department, year)
        val output = target.startWrite()
        try {
            output.write(array.toString().encodeToByteArray())
            target.finishWrite(output)
        } catch (failure: Exception) {
            target.failWrite(output)
            throw failure
        }
    }
}

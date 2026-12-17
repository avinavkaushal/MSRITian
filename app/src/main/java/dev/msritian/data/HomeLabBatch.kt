package dev.msritian.data

// The portal sends both "BATCH 1" and "A1 BATCH". Keep alphanumeric groups distinct.
private val labGroup = Regex("""(?i)^(?:batch\s*[:–-]?\s*([a-z0-9]{1,8})|([a-z0-9]{1,8})\s+batch|([a-z]?\d+))$""")

internal fun labBatchId(label: String?): String? =
    labGroup.matchEntire(label?.trim() ?: "")?.groupValues?.drop(1)
        ?.firstOrNull { it.isNotEmpty() }?.uppercase()

internal fun homeBatchEntries(entries: List<TimetableEntry>, selected: String?): List<TimetableEntry> {
    val wanted = labBatchId(selected) ?: return entries
    return entries.filter { entry ->
        entry.source != EntrySource.PORTAL || labBatchId(entry.batch)?.let { it == wanted } != false
    }
}

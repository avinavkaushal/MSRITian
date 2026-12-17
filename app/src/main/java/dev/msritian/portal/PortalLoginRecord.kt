package dev.msritian.portal

import java.time.LocalDate

// Keep login secrets out of generated toString methods.
internal class SecondaryVerification(val method: String, val digits: String) {
    init {
        require(method in setOf("father", "mother", "abc"))
        require(digits.length == 4 && digits.all { it in '0'..'9' })
    }
}

internal class PortalLoginRecord(
    val usn: String,
    val dob: LocalDate,
    val verification: SecondaryVerification?,
) {
    fun encode(): ByteArray = buildString {
        append(usn).append('\n').append(dob)
        verification?.let { append('\n').append(it.method).append('\n').append(it.digits) }
    }.encodeToByteArray()

    companion object {
        fun decode(bytes: ByteArray): PortalLoginRecord {
            val fields = bytes.decodeToString().split('\n')
            require(fields.size == 2 || fields.size == 4)
            val verification = if (fields.size == 4) SecondaryVerification(fields[2], fields[3]) else null
            return PortalLoginRecord(fields[0], LocalDate.parse(fields[1]), verification)
        }
    }
}

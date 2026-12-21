package dev.msritian.portal

import java.io.DataInputStream
import java.io.InputStream

internal fun readLocalBody(input: InputStream, length: Int): String {
    require(length in 100..240_000)
    val bytes = ByteArray(length)
    DataInputStream(input).readFully(bytes)
    return String(bytes, Charsets.US_ASCII)
}

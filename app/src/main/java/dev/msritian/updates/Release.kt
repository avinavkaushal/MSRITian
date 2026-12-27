package dev.msritian.updates

import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val REPO = "avinavkaushal/MSRITian"

internal fun checkDue(lastCheck: Long, now: Long): Boolean =
    lastCheck <= 0 || now < lastCheck || now - lastCheck >= TimeUnit.DAYS.toMillis(1)

private val versionPattern = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")

internal fun newerRelease(tag: String, installed: String): Boolean {
    require(tag.startsWith("v"))
    fun parts(value: String) = requireNotNull(versionPattern.matchEntire(value))
        .groupValues.drop(1).map(String::toInt)
    val next = parts(tag.drop(1))
    val current = parts(installed)
    for (i in next.indices) if (next[i] != current[i]) return next[i] > current[i]
    return false
}

internal data class Release(
    val version: String,
    val notes: String,
    val size: Long,
    val digest: String,
) {
    val url = "https://github.com/$REPO/releases/download/v$version/MSRITian-v$version.apk"

    init {
        require(versionPattern.matches(version))
        require(size in 1..512L * 1024 * 1024)
        require(Regex("sha256:[0-9a-f]{64}").matches(digest))
    }
}

internal fun assetRedirect(location: String): URI {
    val uri = URI(location)
    require(uri.scheme == "https" && uri.host in setOf("release-assets.githubusercontent.com",
        "objects.githubusercontent.com") && uri.port == -1 && uri.userInfo == null)
    return uri
}

internal class InvalidUpdate : Exception()

internal suspend fun copyVerified(
    input: InputStream,
    output: OutputStream,
    release: Release,
    progress: (Int) -> Unit,
) {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = -1
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        if (total > release.size) throw InvalidUpdate()
        hash.update(buffer, 0, count)
        output.write(buffer, 0, count)
        val percent = (total * 100 / release.size).toInt()
        if (last != percent) progress(percent)
        last = percent
    }
    val digest = hash.digest().joinToString("") { "%02x".format(it) }
    if (total != release.size || release.digest != "sha256:$digest") throw InvalidUpdate()
}

internal fun Release.partialName() = "partial-$version-$size-${digest.removePrefix("sha256:")}.apk"

internal fun resumeResponse(code: Int, offset: Long, size: Long, range: String?): Boolean {
    if (code == 200) return false
    if (code != 206 || offset !in 1 until size || range != "bytes $offset-${size - 1}/$size") {
        throw InvalidUpdate()
    }
    return true
}

internal object DiscardBytes : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

internal suspend fun saveResponse(
    part: java.io.File, input: InputStream, release: Release, offset: Long, progress: (Int) -> Unit,
) {
    if (offset != 0L && part.length() != offset) throw InvalidUpdate()
    java.io.FileOutputStream(part, offset > 0).use { output ->
        val buffer = ByteArray(64 * 1024)
        var total = offset
        var last = -1
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > release.size) throw InvalidUpdate()
            output.write(buffer, 0, n)
            val percent = (100 * total / release.size).toInt()
            if (percent != last) progress(percent)
            last = percent
        }
        if (total < release.size) throw java.io.EOFException()
    }
}

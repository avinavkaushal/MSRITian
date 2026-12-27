package dev.msritian.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

class UpdateProvider : FileProvider()

internal fun latestRelease(json: JSONObject, installed: String): Release? {
    require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
    val tag = json.getString("tag_name")
    if (!newerRelease(tag, installed)) return null
    val assets = json.getJSONArray("assets")
    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
        .single { it.getString("name") == "MSRITian-$tag.apk" }
    val notes = json.optString("body", "").substringBefore("\n## Install")
        .replace(Regex("(?m)^#+ +"), "").replace("**", "").trim().take(2000)
    val release = Release(tag.drop(1), notes, apk.getLong("size"), apk.getString("digest"))
    require(apk.getString("state") == "uploaded" && apk.getString("browser_download_url") == release.url)
    return release
}

private suspend fun <T> request(url: String, asset: Boolean, offset: Long = 0, size: Long = 0, read: suspend (InputStream, Boolean) -> T): T {
    var target = URL(url)
    repeat(4) {
        currentCoroutineContext().ensureActive()
        val connection = target.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "MSRITian-Android")
            connection.setRequestProperty("Accept", if (asset) "application/octet-stream" else "application/vnd.github+json")
            if (asset) {
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            }
            when (val code = connection.responseCode) {
                200, 206 -> {
                    val append = if (asset) resumeResponse(code, offset, size, connection.getHeaderField("Content-Range"))
                        else if (code == 200) false else throw IOException()
                    return connection.inputStream.use { read(it, append) }
                }
                416 -> if (asset) throw InvalidUpdate() else throw IOException()
                301, 302, 303, 307, 308 -> {
                    if (!asset) throw IOException()
                    target = assetRedirect(connection.getHeaderField("Location") ?: throw IOException()).toURL()
                }
                else -> throw IOException()
            }
        } finally {
            connection.disconnect()
        }
    }
    throw IOException()
}

internal suspend fun checkGitHub(installed: String): Release? =
    request("https://api.github.com/repos/$REPO/releases/latest", asset = false) { input, _ ->
        val data = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (data.size() + count > 1024 * 1024) throw IOException()
            data.write(buffer, 0, count)
        }
        latestRelease(JSONObject(data.toString("UTF-8")), installed)
    }

internal fun matchesUpdate(installed: PackageInfo, candidate: PackageInfo, release: Release): Boolean {
    val signers = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
    return candidate.packageName == installed.packageName &&
        candidate.longVersionCode > installed.longVersionCode &&
        candidate.versionName == release.version && signers.isNotEmpty() &&
        candidate.signingInfo?.apkContentsSigners?.toSet() == signers
}

@Suppress("DEPRECATION")
internal fun Context.installedApp(): PackageInfo =
    packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)

@Suppress("DEPRECATION")
internal suspend fun downloadUpdate(context: Context, release: Release, progress: (Int) -> Unit): File {
    val root = File(context.cacheDir, "updates")
    val verified = File(root, "verified").apply { mkdirs() }
    val part = File(root, release.partialName())
    val file = File(verified, "MSRITian-v${release.version}.apk")
    // Previously completed files are also untrusted on process restart.
    if (file.exists() && !file.renameTo(part)) throw IOException()
    try {
        val offset = part.length()
        if (offset > release.size) throw InvalidUpdate()
        if (offset < release.size) {
            request(release.url, true, offset, release.size) { input, append ->
                saveResponse(part, input, release, if (append) offset else 0, progress)
            }
        }
        progress(100)
        part.inputStream().use { copyVerified(it, DiscardBytes, release) {} }
        currentCoroutineContext().ensureActive()
        val archive = context.packageManager.getPackageArchiveInfo(
            part.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES,
        ) ?: throw InvalidUpdate()
        if (!matchesUpdate(context.installedApp(), archive, release)) throw InvalidUpdate()
        currentCoroutineContext().ensureActive()
        if (!part.renameTo(file)) throw IOException()
        return file
    } catch (invalid: InvalidUpdate) {
        part.delete()
        throw invalid
    }
}

internal fun installerIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    return Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

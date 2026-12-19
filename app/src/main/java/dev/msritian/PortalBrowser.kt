package dev.msritian

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

internal fun android.content.Context.openPortal(): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://parents.msrit.edu/newparents/"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    // Resolve an unregistered domain locally to identify the default general browser.
    val probe = Intent(intent).setData(Uri.parse("https://example.invalid/"))
    val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
    val selected = probe.resolveActivity(packageManager) ?: return false
    val browsers = packageManager.queryIntentActivities(probe, flags)
    if (browsers.none { it.activityInfo.packageName == selected.packageName }) return false
    intent.setPackage(selected.packageName)
    return try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

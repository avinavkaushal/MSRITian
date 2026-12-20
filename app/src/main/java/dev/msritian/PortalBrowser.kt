package dev.msritian

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

internal fun android.content.Context.openPortal(): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://parents.msrit.edu/newparents/"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    // Resolve an unregistered domain locally to identify the default general browser.
    val probe = Intent(intent).setData(Uri.parse("https://example.invalid/"))
    val selected = probe.resolveActivity(packageManager) ?: return false
    val browsers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
        packageManager.queryIntentActivities(probe, flags)
    } else {
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
    }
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

package dev.odindeck.launcher.core.plugin

import android.content.pm.PackageManager

internal fun isTrustedPluginPackage(
    pm: PackageManager,
    hostPackageName: String,
    targetPackageName: String,
): Boolean =
    runCatching {
        pm.checkSignatures(hostPackageName, targetPackageName) == PackageManager.SIGNATURE_MATCH
    }.getOrDefault(false)

internal fun pluginComponentKey(
    packageName: String,
    serviceClassName: String,
): String = "$packageName/$serviceClassName"

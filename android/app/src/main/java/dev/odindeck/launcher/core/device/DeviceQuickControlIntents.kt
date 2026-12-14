package dev.odindeck.launcher.core.device

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import dev.odindeck.launcher.core.network.TailscaleManager

internal fun isTailscaleAppInstalled(context: Context): Boolean =
    runCatching {
        context.packageManager.getPackageInfo(TailscaleManager.TAILSCALE_PACKAGE, 0)
        true
    }.getOrDefault(false)

@Suppress("DEPRECATION")
internal fun isAnyVpnActive(context: Context): Boolean =
    runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }.getOrDefault(false)

internal fun openCastSettings(context: Context) {
    val castIntent = Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(castIntent) }
        .onFailure { runCatching { context.startActivity(fallback) } }
}

internal fun openVpnSettings(context: Context) {
    val vpnIntent = Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(vpnIntent) }
        .onFailure { runCatching { context.startActivity(fallback) } }
}

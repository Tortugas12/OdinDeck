package dev.odindeck.launcher.data.pc

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.network.EndpointResolver
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class UsbAnywhereDeviceEndpoints(
    val lanIp: String?,
    val tailscaleIp: String?,
    val usbIpPort: Int = UsbAnywhereClient.DEFAULT_USBIP_PORT,
    val handoffPort: Int = UsbAnywhereClient.DEFAULT_HANDOFF_PORT,
    val routingMode: String = LauncherPreferences.DEFAULT_TAILSCALE_ROUTING_MODE,
)

/**
 * Optional companion bridge for USBAnywhere-Android (USB-over-IP controller sharing).
 * Zero GPL code: communicates strictly via Android launch intents and best-effort local HTTP
 * handoff webhooks (`127.0.0.1:<port>/do` and `/undo`) with short non-blocking timeouts.
 */
@Singleton
class UsbAnywhereClient
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val okHttpClient: OkHttpClient,
        private val themePackRepository: ThemePackRepository,
        private val tailscaleManager: TailscaleManager,
    ) {
        fun findInstalledPackage(): String? {
            val installed =
                PREFERRED_PACKAGES.filter { pkg ->
                    runCatching {
                        context.packageManager.getPackageInfo(pkg, 0)
                        true
                    }.getOrDefault(false)
                }
            return selectBestInstalledPackage(installed)
        }

        fun buildLaunchOrDownloadIntent(): Intent {
            val pkg = findInstalledPackage()
            if (pkg != null) {
                val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
                if (launch != null) {
                    return launch.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                }
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_RELEASES_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        fun resolveDeviceEndpoints(
            handoffPort: Int = DEFAULT_HANDOFF_PORT,
            routingMode: String = LauncherPreferences.DEFAULT_TAILSCALE_ROUTING_MODE,
        ): UsbAnywhereDeviceEndpoints {
            val tsIp = tailscaleManager.currentStatus().tailscaleIp
            val lanIp = findActiveLanIpv4()
            return UsbAnywhereDeviceEndpoints(
                lanIp = lanIp,
                tailscaleIp = tsIp,
                usbIpPort = DEFAULT_USBIP_PORT,
                handoffPort = sanitizePort(handoffPort),
                routingMode = routingMode,
            )
        }

        suspend fun triggerHandoffDoIfEnabled(): Boolean = triggerHandoffIfEnabled("do")

        suspend fun triggerHandoffUndoIfEnabled(): Boolean = triggerHandoffIfEnabled("undo")

        private suspend fun triggerHandoffIfEnabled(action: String): Boolean {
            val prefs =
                runCatching {
                    themePackRepository.observePreferences().first()
                }.getOrNull() ?: return false
            if (!prefs.usbAnywhereEnabled || !prefs.usbAnywhereAutoHandoff) {
                return false
            }
            val endpoints = resolveDeviceEndpoints(prefs.usbAnywherePort, prefs.tailscaleRoutingMode)
            val candidateUrls =
                buildCandidateHandoffUrls(
                    port = prefs.usbAnywherePort,
                    action = action,
                    lanIp = endpoints.lanIp,
                    tailscaleIp = endpoints.tailscaleIp,
                    routingMode = prefs.tailscaleRoutingMode,
                    isOnWifi = tailscaleManager.isOnWifiOrEthernet(),
                )
            return withContext(Dispatchers.IO) {
                val client =
                    okHttpClient
                        .newBuilder()
                        .connectTimeout(HANDOFF_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .readTimeout(HANDOFF_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .callTimeout(HANDOFF_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .build()
                for (url in candidateUrls) {
                    val ok =
                        runCatching {
                            val req =
                                Request
                                    .Builder()
                                    .url(url)
                                    .get()
                                    .build()
                            client.newCall(req).execute().use { it.isSuccessful }
                        }.getOrDefault(false)
                    if (ok) return@withContext true
                }
                false
            }
        }

        private fun findActiveLanIpv4(): String? = findConnectivityManagerLanIpv4() ?: findNetworkInterfaceLanIpv4()

        private fun findConnectivityManagerLanIpv4(): String? =
            runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
                val network = cm.activeNetwork ?: return null
                val caps = cm.getNetworkCapabilities(network) ?: return null
                val isLan =
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                        (
                            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                        )
                if (isLan) extractPrivateIpv4(cm.getLinkProperties(network)) else null
            }.getOrNull()

        private fun extractPrivateIpv4(linkProperties: LinkProperties?): String? =
            linkProperties
                ?.linkAddresses
                ?.mapNotNull { (it.address as? Inet4Address)?.hostAddress }
                ?.firstOrNull { isPrivateLanIpv4(it) }

        private fun findNetworkInterfaceLanIpv4(): String? =
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addresses = nif.inetAddresses
                    while (addresses.hasMoreElements()) {
                        val host = (addresses.nextElement() as? Inet4Address)?.hostAddress ?: continue
                        if (isPrivateLanIpv4(host)) return host
                    }
                }
                null
            }.getOrNull()

        companion object {
            const val DEFAULT_USBIP_PORT = 3240
            const val DEFAULT_HANDOFF_PORT = 3242
            const val MIN_PORT = 1024
            const val MAX_PORT = 65535
            const val HANDOFF_TIMEOUT_MS = 800L
            const val HANDOFF_CALL_TIMEOUT_MS = 1000L
            const val GITHUB_RELEASES_URL = "https://github.com/oscarlosu-lab/USBAnywhere-Android/releases"
            val PREFERRED_PACKAGES =
                listOf(
                    "com.usbanywhere",
                    "com.usbanywhere.android",
                    "com.oscarlosu.usbanywhere",
                    "io.github.oscarlosulab.usbanywhere",
                )

            fun sanitizePort(port: Int): Int = if (port in MIN_PORT..MAX_PORT) port else DEFAULT_HANDOFF_PORT

            fun buildHandoffUrl(
                host: String,
                port: Int,
                action: String,
            ): String {
                val safePort = sanitizePort(port)
                val normalizedAction = action.trim().trimStart('/').ifBlank { "do" }
                val cleanHost = EndpointResolver.extractHost(host).ifBlank { "127.0.0.1" }
                return "http://$cleanHost:$safePort/$normalizedAction"
            }

            fun buildCandidateHandoffUrls(
                port: Int,
                action: String,
                lanIp: String? = null,
                tailscaleIp: String? = null,
                routingMode: String = LauncherPreferences.DEFAULT_TAILSCALE_ROUTING_MODE,
                isOnWifi: Boolean = true,
            ): List<String> {
                val loopback = buildHandoffUrl("127.0.0.1", port, action)
                val remoteHosts =
                    EndpointResolver.resolveOrderedEndpoints(
                        lanEndpoint = lanIp,
                        tailscaleEndpoint = tailscaleIp,
                        isTailscaleConnected = !tailscaleIp.isNullOrBlank(),
                        mode = TailscaleRoutingMode.fromName(routingMode),
                        isOnWifi = isOnWifi,
                    )
                return (listOf(loopback) + remoteHosts.map { buildHandoffUrl(it, port, action) }).distinct()
            }

            fun selectBestInstalledPackage(installedPackages: Collection<String>): String? {
                val lowerSet = installedPackages.associateBy { it.lowercase() }
                PREFERRED_PACKAGES.forEach { preferred ->
                    lowerSet[preferred]?.let { return it }
                }
                return installedPackages
                    .filter { it.contains("usbanywhere", ignoreCase = true) }
                    .sorted()
                    .firstOrNull()
            }

            fun isPrivateLanIpv4(ip: String): Boolean {
                val parts = ip.trim().split('.')
                if (parts.size != 4) return false
                val octets = parts.map { it.toIntOrNull() ?: return false }
                if (octets.any { it !in 0..255 }) return false
                return when (octets[0]) {
                    10 -> true
                    172 -> octets[1] in 16..31
                    192 -> octets[1] == 168
                    else -> false
                }
            }
        }
    }

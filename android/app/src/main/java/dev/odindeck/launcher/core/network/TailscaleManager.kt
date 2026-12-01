package dev.odindeck.launcher.core.network

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class TailscaleStatus(
    val isInstalled: Boolean = false,
    val isConnected: Boolean = false,
    val tailscaleIp: String? = null,
)

/**
 * Monitors the official Tailscale Android VPN app (`com.tailscale.ipn`), detects active
 * `100.64.0.0/10` Tailscale tunnel interfaces via [ConnectivityManager], and provides
 * connect/disconnect/open-app intents.
 */
@Singleton
class TailscaleManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val trackedVpnIps = ConcurrentHashMap<Network, String>()

        fun isInstalled(): Boolean =
            runCatching {
                context.packageManager.getPackageInfo(TAILSCALE_PACKAGE, 0)
                true
            }.getOrDefault(false)

        fun currentStatus(): TailscaleStatus {
            val installed = isInstalled()
            val tailscaleIp = trackedVpnIps.values.firstOrNull() ?: findActiveNetworkTailscaleIp()
            return TailscaleStatus(
                isInstalled = installed,
                isConnected = tailscaleIp != null,
                tailscaleIp = tailscaleIp,
            )
        }

        fun isOnWifiOrEthernet(): Boolean =
            runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
                val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }.getOrDefault(false)

        fun observeStatus(): Flow<TailscaleStatus> =
            callbackFlow {
                trySend(currentStatus())
                val cm = context.getSystemService(ConnectivityManager::class.java)
                if (cm == null) {
                    awaitClose { }
                    return@callbackFlow
                }
                val callback =
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            updateTrackedVpnNetwork(cm, network, cm.getLinkProperties(network))
                            trySend(currentStatus())
                        }

                        override fun onLost(network: Network) {
                            trackedVpnIps.remove(network)
                            trySend(currentStatus())
                        }

                        override fun onCapabilitiesChanged(
                            network: Network,
                            networkCapabilities: NetworkCapabilities,
                        ) {
                            updateTrackedVpnNetwork(cm, network, cm.getLinkProperties(network))
                            trySend(currentStatus())
                        }

                        override fun onLinkPropertiesChanged(
                            network: Network,
                            linkProperties: LinkProperties,
                        ) {
                            updateTrackedVpnNetwork(cm, network, linkProperties)
                            trySend(currentStatus())
                        }
                    }
                val request =
                    NetworkRequest
                        .Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build()
                runCatching { cm.registerNetworkCallback(request, callback) }
                awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
            }.distinctUntilChanged()

        /**
         * Targets Tailscale's manifest-registered `IPNReceiver` explicitly so Android 8+ / Android 15
         * does not drop the broadcast. If Android 15 killed Tailscale in the background and VPN state
         * does not connect, callers should offer [buildOpenAppIntent] as a fallback.
         */
        fun buildConnectIntent(): Intent = Intent(ACTION_CONNECT_VPN).setClassName(TAILSCALE_PACKAGE, TAILSCALE_RECEIVER_CLASS)

        fun buildDisconnectIntent(): Intent = Intent(ACTION_DISCONNECT_VPN).setClassName(TAILSCALE_PACKAGE, TAILSCALE_RECEIVER_CLASS)

        fun buildOpenAppIntent(): Intent? =
            runCatching {
                context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }.getOrNull()

        fun connect(): Boolean {
            if (!isInstalled()) return false
            return runCatching {
                context.sendBroadcast(buildConnectIntent())
                true
            }.getOrDefault(false)
        }

        fun disconnect(): Boolean {
            if (!isInstalled()) return false
            return runCatching {
                context.sendBroadcast(buildDisconnectIntent())
                true
            }.getOrDefault(false)
        }

        private fun updateTrackedVpnNetwork(
            cm: ConnectivityManager,
            network: Network,
            linkProperties: LinkProperties?,
        ) {
            val caps = cm.getNetworkCapabilities(network)
            val ip =
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
                    extractTailscaleIp(linkProperties)
                } else {
                    null
                }
            if (ip != null) {
                trackedVpnIps[network] = ip
            } else {
                trackedVpnIps.remove(network)
            }
        }

        private fun findActiveNetworkTailscaleIp(): String? =
            runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
                val network = cm.activeNetwork ?: return null
                val caps = cm.getNetworkCapabilities(network) ?: return null
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null
                extractTailscaleIp(cm.getLinkProperties(network))
            }.getOrNull()

        private fun extractTailscaleIp(linkProperties: LinkProperties?): String? =
            linkProperties
                ?.linkAddresses
                ?.mapNotNull { (it.address as? Inet4Address)?.hostAddress }
                ?.firstOrNull { EndpointResolver.isTailscaleIpv4(it) }

        companion object {
            const val TAILSCALE_PACKAGE = "com.tailscale.ipn"
            const val TAILSCALE_RECEIVER_CLASS = "com.tailscale.ipn.IPNReceiver"
            const val ACTION_CONNECT_VPN = "com.tailscale.ipn.CONNECT_VPN"
            const val ACTION_DISCONNECT_VPN = "com.tailscale.ipn.DISCONNECT_VPN"
        }
    }

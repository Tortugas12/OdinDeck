package dev.odindeck.launcher.core.network

import android.annotation.SuppressLint
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.net.Socket
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Configures OkHttp TLS for self-hosted LAN servers (RomM, Apollo, Jellyfin) that use self-signed certificates.
 * Permissive trust is strictly scoped to verified LAN/local/Tailscale hosts; any non-LAN host delegates to the
 * platform default X509TrustManager, and cross-host HTTPS redirects from LAN to non-LAN hosts are blocked.
 */
object TlsHelper {
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private class LanScopedTrustManager(
        private val systemTrustManager: X509TrustManager,
    ) : X509ExtendedTrustManager() {
        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ) = systemTrustManager.checkClientTrusted(chain, authType)

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?,
        ) = systemTrustManager.checkClientTrusted(chain, authType)

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?,
        ) = systemTrustManager.checkClientTrusted(chain, authType)

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ) = systemTrustManager.checkServerTrusted(chain, authType)

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?,
        ) {
            if (shouldTrustSelfSignedPeer(requestedHost(socket))) return
            systemTrustManager.checkServerTrusted(chain, authType)
        }

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?,
        ) {
            if (shouldTrustSelfSignedPeer(engine?.peerHost)) return
            systemTrustManager.checkServerTrusted(chain, authType)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = systemTrustManager.acceptedIssuers
    }

    /**
     * The host as the user entered it. Never `inetAddress.hostName`: for a plain address that asks the network for a
     * name, and one such as `gaming-pc.fritz.box` would make a PC at home look like a server on the internet.
     */
    internal fun requestedHost(socket: Socket?): String? =
        (socket as? SSLSocket)?.handshakeSession?.peerHost?.takeIf { it.isNotBlank() }
            ?: socket?.inetAddress?.hostAddress

    internal fun shouldTrustSelfSignedPeer(hostname: String?): Boolean = !hostname.isNullOrBlank() && isLanOrLocalHost(hostname)

    internal fun isDisallowedLanRedirect(
        fromHost: String,
        toScheme: String,
        toHost: String,
    ): Boolean = toScheme.equals("https", ignoreCase = true) && isLanOrLocalHost(fromHost) && !isLanOrLocalHost(toHost)

    private fun defaultSystemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private fun lanRedirectGuardInterceptor(): Interceptor =
        Interceptor { chain ->
            val request = chain.request()
            val response: Response = chain.proceed(request)
            if (response.isRedirect) {
                val location = response.header("Location")
                val targetUrl = location?.let { request.url.resolve(it) }
                if (targetUrl != null &&
                    isDisallowedLanRedirect(
                        fromHost = request.url.host,
                        toScheme = targetUrl.scheme,
                        toHost = targetUrl.host,
                    )
                ) {
                    response.close()
                    throw SSLPeerUnverifiedException(
                        "Blocked LAN-trusted HTTPS redirect to non-LAN host: ${targetUrl.host}",
                    )
                }
            }
            response
        }

    fun applyLanSelfSignedTrust(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val trustManager = LanScopedTrustManager(defaultSystemTrustManager())
        val sslContext =
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
            }
        return builder
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(
                HostnameVerifier { hostname, session ->
                    isLanOrLocalHost(hostname) ||
                        HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
                },
            ).addNetworkInterceptor(lanRedirectGuardInterceptor())
    }

    /** Returns true only for loopback, `.local`, RFC1918 private IPv4, Tailscale CGNAT IPv4, or `*.ts.net` MagicDNS hosts. */
    fun isLanOrLocalHost(host: String): Boolean {
        val normalized = host.trim().trimStart('[').trimEnd(']')
        if (normalized.isEmpty()) return false
        return normalized.equals("localhost", ignoreCase = true) ||
            normalized.endsWith(".local", ignoreCase = true) ||
            isPrivateIpv4(normalized) ||
            EndpointResolver.isTailscaleAddress(normalized)
    }

    /**
     * Determines probe URL order: http:// first for LAN IPs/localhost, https:// first for hostnames.
     */
    fun buildProbeUrls(rawInput: String): List<String> {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return listOf(trimmed)
        }
        val hostPart = trimmed.substringBefore('/').substringBefore(':')
        val preferHttpFirst =
            hostPart.equals("localhost", ignoreCase = true) ||
                hostPart.endsWith(".local", ignoreCase = true) ||
                isPrivateIpv4(hostPart) ||
                EndpointResolver.isTailscaleIpv4(hostPart)
        return if (preferHttpFirst) {
            listOf("http://$trimmed", "https://$trimmed")
        } else {
            listOf("https://$trimmed", "http://$trimmed")
        }
    }

    private fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        return nums[0] == 10 ||
            nums[0] == 127 ||
            (nums[0] == 192 && nums[1] == 168) ||
            (nums[0] == 172 && nums[1] in 16..31)
    }
}

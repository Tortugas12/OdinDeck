package dev.odindeck.launcher.core.network

import android.annotation.SuppressLint
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Configures OkHttp TLS for self-hosted LAN servers (RomM, Apollo) that use self-signed certificates.
 * Strict system CA verification remains the default unless the user explicitly enables LAN self-signed trust.
 */
object TlsHelper {
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private class LanPermissiveTrustManager : X509TrustManager {
        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ) = Unit

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    fun applyLanSelfSignedTrust(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val trustManager = LanPermissiveTrustManager()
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
            )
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

package dev.odindeck.launcher.core.network

/**
 * Controls how OdinDeck orders LAN vs Tailscale endpoints when both are configured.
 */
enum class TailscaleRoutingMode(
    val displayName: String,
) {
    AUTO("Auto"),
    PREFER_LAN("Prefer LAN"),
    FORCE_TAILSCALE("Force Tailscale"),
    ;

    companion object {
        fun fromName(raw: String?): TailscaleRoutingMode = entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

/**
 * Pure, deterministic resolver for LAN vs Tailscale endpoint ordering and address validation.
 */
object EndpointResolver {
    private const val CGNAT_FIRST_OCTET = 100
    private const val CGNAT_SECOND_MIN = 64
    private const val CGNAT_SECOND_MAX = 127
    private const val MAGIC_DNS_SUFFIX = ".ts.net"

    /**
     * Returns true iff [ip] is a valid IPv4 address within Tailscale's CGNAT range 100.64.0.0/10
     * (100.64.0.0 through 100.127.255.255).
     */
    fun isTailscaleIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == CGNAT_FIRST_OCTET && octets[1] in CGNAT_SECOND_MIN..CGNAT_SECOND_MAX
    }

    /**
     * Returns true if [hostOrUrl] uses a Tailscale MagicDNS hostname (*.ts.net).
     */
    fun isMagicDnsHost(hostOrUrl: String): Boolean {
        val host = extractHost(hostOrUrl)
        return host.endsWith(MAGIC_DNS_SUFFIX, ignoreCase = true) && host.length > MAGIC_DNS_SUFFIX.length
    }

    /**
     * Returns true if [hostOrUrl] resolves to a Tailscale CGNAT IPv4 address or MagicDNS hostname.
     */
    fun isTailscaleAddress(hostOrUrl: String): Boolean {
        val host = extractHost(hostOrUrl)
        if (host.isBlank()) return false
        return isTailscaleIpv4(host) || isMagicDnsHost(host)
    }

    fun extractHost(hostOrUrl: String): String {
        val trimmed = hostOrUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withoutScheme =
            when {
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring(7)
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
                else -> trimmed
            }
        return withoutScheme.substringBefore('/').substringBefore(':').trim()
    }

    /**
     * Orders non-blank LAN and Tailscale endpoints for automatic primary + fallback connection attempts.
     */
    fun resolveOrderedEndpoints(
        lanEndpoint: String?,
        tailscaleEndpoint: String?,
        isTailscaleConnected: Boolean,
        mode: TailscaleRoutingMode,
        isOnWifi: Boolean = true,
    ): List<String> {
        val lan = lanEndpoint?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        val ts = tailscaleEndpoint?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        val ordered =
            when (mode) {
                TailscaleRoutingMode.FORCE_TAILSCALE -> listOfNotNull(ts, lan)
                TailscaleRoutingMode.PREFER_LAN -> listOfNotNull(lan, ts)
                TailscaleRoutingMode.AUTO ->
                    if (isTailscaleConnected && !isOnWifi) {
                        listOfNotNull(ts, lan)
                    } else {
                        listOfNotNull(lan, ts)
                    }
            }
        return ordered.distinct()
    }

    /**
     * Normalizes a host/IP/URL into a full base URL using [defaultScheme] and [defaultPort] when omitted.
     */
    fun normalizeHostToUrl(
        rawHostOrUrl: String,
        defaultScheme: String,
        defaultPort: Int,
    ): String {
        val trimmed = rawHostOrUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val authority = trimmed.substringBefore('/')
        return if (authority.contains(':')) {
            "$defaultScheme://$trimmed"
        } else {
            "$defaultScheme://$trimmed:$defaultPort"
        }
    }
}

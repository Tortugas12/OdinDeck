package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.network.EndpointResolver
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Serializable
data class DiscoveredPcHost(
    val hostName: String = "",
    val lanIp: String = "",
    val tailscaleIp: String = "",
    val port: Int = PlayniteBridgeClient.DEFAULT_BRIDGE_PORT,
)

@Serializable
data class PcPairRequest(
    val code: String,
)

@Serializable
data class PcPairResponse(
    val ok: Boolean = false,
    val token: String = "",
    val port: Int = PlayniteBridgeClient.DEFAULT_BRIDGE_PORT,
    val lanIp: String = "",
    val tailscaleIp: String = "",
    val macAddress: String = "",
    val hostName: String = "",
    val steamBigPictureAppUuid: String = "",
    val error: String = "",
)

/**
 * UDP LAN auto-discovery (port 47996) and 6-digit HTTP pairing client (POST /api/v1/pair)
 * for OdinDeckPlayniteBridge.
 */
@Singleton
class PcDiscoveryClient
    @Inject
    constructor(
        @param:Named("lan") private val lanClient: OkHttpClient,
        private val json: Json,
    ) {
        fun discoverHostsOnLan(
            timeoutMs: Int = DEFAULT_DISCOVERY_TIMEOUT_MS,
            discoveryPort: Int = DEFAULT_DISCOVERY_PORT,
            broadcastHost: String = DEFAULT_BROADCAST_HOST,
        ): List<DiscoveredPcHost> {
            val found = linkedMapOf<String, DiscoveredPcHost>()
            val probeBytes = DISCOVERY_PROBE.toByteArray(Charsets.UTF_8)
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    sendDiscoveryProbes(socket, probeBytes, discoveryPort, broadcastHost)
                    val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(200)
                    val buf = ByteArray(2048)
                    var remaining = (deadline - System.currentTimeMillis()).toInt()
                    while (remaining > 0) {
                        socket.soTimeout = remaining
                        val packet = DatagramPacket(buf, buf.size)
                        val received =
                            try {
                                socket.receive(packet)
                                true
                            } catch (_: SocketTimeoutException) {
                                false
                            }
                        if (!received) {
                            remaining = 0
                        } else {
                            parseDiscoveryPacket(packet)?.let { host ->
                                val key = "${host.lanIp.ifBlank { host.tailscaleIp }}:${host.port}"
                                found[key] = host
                            }
                            remaining = (deadline - System.currentTimeMillis()).toInt()
                        }
                    }
                }
            }
            return found.values.toList()
        }

        fun pairWithCode(
            hostIpOrTailscale: String,
            port: Int = PlayniteBridgeClient.DEFAULT_BRIDGE_PORT,
            sixDigitCode: String,
            baseUrlOverride: String? = null,
        ): Result<PcPairResponse> {
            val normalizedCode = sixDigitCode.filter { it.isDigit() }
            if (normalizedCode.length != 6) {
                return Result.failure(IllegalArgumentException("Enter the 6-digit pairing code shown in Playnite."))
            }
            val baseUrl =
                if (!baseUrlOverride.isNullOrBlank()) {
                    baseUrlOverride.trim().trimEnd('/')
                } else {
                    val trimmedHost = hostIpOrTailscale.trim()
                    if (trimmedHost.isBlank()) {
                        return Result.failure(IllegalArgumentException("Enter a PC LAN/Tailscale IP or run Discover PC first."))
                    }
                    EndpointResolver.normalizeHostToUrl(trimmedHost, "http", port)
                }
            return executePairRequest(baseUrl, normalizedCode)
        }

        private fun executePairRequest(
            baseUrl: String,
            normalizedCode: String,
        ): Result<PcPairResponse> =
            runCatching {
                val payload = json.encodeToString(PcPairRequest.serializer(), PcPairRequest(normalizedCode))
                val request =
                    Request
                        .Builder()
                        .url("$baseUrl/api/v1/pair")
                        .post(payload.toByteArray(Charsets.UTF_8).toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                lanClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body.string()
                    val parsed =
                        runCatching { json.decodeFromString(PcPairResponse.serializer(), bodyStr) }.getOrNull()
                    val validPair = parsed?.takeIf { it.ok && it.token.isNotBlank() }
                    if (response.isSuccessful && validPair != null) {
                        validPair
                    } else {
                        val errMsg =
                            parsed?.error?.takeIf { it.isNotBlank() }
                                ?: ErrorUnwrapper.mapHttpCode(response.code).message
                        error(errMsg)
                    }
                }
            }

        private fun sendDiscoveryProbes(
            socket: DatagramSocket,
            probeBytes: ByteArray,
            discoveryPort: Int,
            broadcastHost: String,
        ) {
            val targets = linkedSetOf<InetAddress>()
            runCatching { targets.add(InetAddress.getByName(broadcastHost)) }
            if (broadcastHost == DEFAULT_BROADCAST_HOST) {
                collectSubnetBroadcasts(targets)
            }
            for (target in targets) {
                runCatching {
                    socket.send(DatagramPacket(probeBytes, probeBytes.size, target, discoveryPort))
                }
            }
        }

        private fun collectSubnetBroadcasts(out: MutableSet<InetAddress>) {
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return
                while (interfaces.hasMoreElements()) {
                    val nic = interfaces.nextElement()
                    if (!nic.isUp || nic.isLoopback) continue
                    for (ifaceAddr in nic.interfaceAddresses) {
                        ifaceAddr.broadcast?.let { out.add(it) }
                    }
                }
            }
        }

        private fun parseDiscoveryPacket(packet: DatagramPacket): DiscoveredPcHost? {
            val raw = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
            if (!raw.startsWith("{")) return null
            val parsed = runCatching { json.decodeFromString(DiscoveredPcHost.serializer(), raw) }.getOrNull() ?: return null
            val senderIp = packet.address?.hostAddress.orEmpty()
            return parsed.copy(
                lanIp = parsed.lanIp.trim().ifBlank { senderIp },
                tailscaleIp = parsed.tailscaleIp.trim(),
                hostName = parsed.hostName.trim().ifBlank { senderIp.ifBlank { "Gaming-PC" } },
                port = parsed.port.takeIf { it in 1024..65535 } ?: PlayniteBridgeClient.DEFAULT_BRIDGE_PORT,
            )
        }

        companion object {
            const val DEFAULT_DISCOVERY_PORT = 47996
            const val DEFAULT_DISCOVERY_TIMEOUT_MS = 2_000
            const val DISCOVERY_PROBE = "ODINDECK_DISCOVER_V1"
            private const val DEFAULT_BROADCAST_HOST = "255.255.255.255"
            private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        }
    }

data class PcConnectionTestReport(
    val playniteConnected: Boolean,
    val playniteStatus: String,
    val apolloConnected: Boolean,
    val apolloStatus: String,
) {
    val bannerMessage: String get() = "$playniteStatus • $apolloStatus"
    val isError: Boolean get() = !playniteConnected && !apolloConnected
}

data class PcPairAndSyncOutcome(
    val hostLabel: String,
    val syncMessage: String,
)

@Singleton
class PcStreamingFacade
    @Inject
    constructor(
        val apollo: ApolloAdminClient,
        val playnite: PlayniteBridgeClient,
        val discovery: PcDiscoveryClient,
        val launchCoordinator: GameLaunchCoordinator,
    ) {
        suspend fun pairAndSync(
            targetHost: String,
            targetPort: Int,
            sixDigitCode: String,
            existingApolloUser: String,
            existingTailscaleHost: String,
            existingMac: String,
            existingSteamBpUuid: String,
            existingPlayniteFsUuid: String,
        ): Result<PcPairAndSyncOutcome> =
            discovery.pairWithCode(targetHost, targetPort, sixDigitCode).map { resp ->
                val effectiveLan = resp.lanIp.trim().ifBlank { targetHost }
                val effectiveTs = resp.tailscaleIp.trim().ifBlank { existingTailscaleHost }
                val effectiveMac = resp.macAddress.trim().ifBlank { existingMac }
                val effectiveSteamBp = resp.steamBigPictureAppUuid.trim().ifBlank { existingSteamBpUuid }
                playnite.saveConfig(
                    hostIp = effectiveLan,
                    port = resp.port,
                    lanToken = resp.token,
                    tailscaleHost = effectiveTs,
                )
                apollo.saveConfig(
                    hostIp = effectiveLan,
                    username = existingApolloUser,
                    password = "",
                    macAddress = effectiveMac,
                    steamBigPictureUuid = effectiveSteamBp,
                    playniteFullscreenUuid = existingPlayniteFsUuid,
                    tailscaleHost = effectiveTs,
                )
                val syncMsg =
                    launchCoordinator
                        .syncPcLibrary()
                        .fold(
                            onSuccess = { it.message },
                            onFailure = { "paired, but the first sync failed: ${ErrorUnwrapper.unwrap(it).message}" },
                        )
                PcPairAndSyncOutcome(
                    hostLabel = resp.hostName.ifBlank { effectiveLan },
                    syncMessage = syncMsg,
                )
            }

        suspend fun testConnections(): PcConnectionTestReport {
            val playniteRes = playnite.checkHealth()
            val playniteOk = playniteRes.isSuccess
            val playniteMsg =
                playniteRes.fold(
                    onSuccess = { "Playnite: Connected (${it.gameCount} games)" },
                    onFailure = { "Playnite: ${ErrorUnwrapper.unwrap(it).message}" },
                )
            val apolloRes = apollo.fetchApps()
            val apolloOk = apolloRes.isSuccess
            if (apolloOk && apollo.getExtraConfig().hostUuid.isBlank()) {
                apollo.fetchServerInfo()
            }
            val apolloMsg =
                apolloRes.fold(
                    onSuccess = { resp ->
                        val detected = ApolloAdminClient.autoDetectUuids(resp.apps)
                        val bpNote =
                            if (detected.steamBigPictureAppUuid.isNotBlank()) {
                                " • Steam Big Picture detected"
                            } else {
                                ""
                            }
                        "Apollo: Connected (${resp.apps.size} apps$bpNote)"
                    },
                    onFailure = { "Apollo: ${ErrorUnwrapper.unwrap(it).message}" },
                )
            return PcConnectionTestReport(
                playniteConnected = playniteOk,
                playniteStatus = playniteMsg,
                apolloConnected = apolloOk,
                apolloStatus = apolloMsg,
            )
        }
    }

package dev.odindeck.launcher.data.telemetry

import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

enum class RetroArchCommand(
    val wireCommand: String,
    val label: String,
) {
    SAVE_STATE("SAVE_STATE", "Save State"),
    LOAD_STATE("LOAD_STATE", "Load State"),
    STATE_SLOT_MINUS("STATE_SLOT_MINUS", "Slot -"),
    STATE_SLOT_PLUS("STATE_SLOT_PLUS", "Slot +"),
    FAST_FORWARD("FAST_FORWARD", "Fast Forward"),
    SCREENSHOT("SCREENSHOT", "Screenshot"),
    PAUSE_TOGGLE("PAUSE_TOGGLE", "Pause"),
    MENU_TOGGLE("MENU_TOGGLE", "Menu"),
}

enum class RetroArchPlayState {
    PLAYING,
    PAUSED,
    CONTENTLESS,
    OFFLINE,
}

data class RetroArchStatus(
    val state: RetroArchPlayState = RetroArchPlayState.OFFLINE,
    val system: String = "",
    val contentName: String = "",
    val version: String = "",
    val lastError: String? = null,
)

@Singleton
class RetroArchUdpClient
    @Inject
    constructor() {
        suspend fun queryStatus(port: Int = LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT): RetroArchStatus =
            withContext(Dispatchers.IO) {
                val safePort = sanitizePort(port)
                val statusReply = sendAndReceive("GET_STATUS", safePort)
                if (statusReply == null) {
                    return@withContext RetroArchStatus(
                        state = RetroArchPlayState.OFFLINE,
                        lastError = "No reply on 127.0.0.1:$safePort",
                    )
                }
                val versionReply = sendAndReceive("VERSION", safePort).orEmpty().trim()
                parseStatusReply(raw = statusReply, version = versionReply)
            }

        suspend fun sendCommand(
            command: RetroArchCommand,
            port: Int = LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT,
        ): Boolean =
            withContext(Dispatchers.IO) {
                val safePort = sanitizePort(port)
                runCatching {
                    val address = InetAddress.getByName(LOCALHOST)
                    val payload = command.wireCommand.toByteArray(Charsets.UTF_8)
                    DatagramSocket().use { socket ->
                        socket.soTimeout = SOCKET_TIMEOUT_MS
                        socket.send(DatagramPacket(payload, payload.size, address, safePort))
                    }
                    true
                }.getOrDefault(false)
            }

        private fun sendAndReceive(
            command: String,
            port: Int,
        ): String? =
            runCatching {
                val address = InetAddress.getByName(LOCALHOST)
                val payload = command.toByteArray(Charsets.UTF_8)
                DatagramSocket().use { socket ->
                    socket.soTimeout = SOCKET_TIMEOUT_MS
                    socket.send(DatagramPacket(payload, payload.size, address, port))
                    val buffer = ByteArray(MAX_REPLY_BYTES)
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    String(response.data, 0, response.length, Charsets.UTF_8).trim()
                }
            }.getOrNull()

        companion object {
            private const val LOCALHOST = "127.0.0.1"
            private const val SOCKET_TIMEOUT_MS = 300
            private const val MAX_REPLY_BYTES = 1024

            fun sanitizePort(port: Int): Int = port.takeIf { it in 1024..65535 } ?: LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT

            fun parseStatusReply(
                raw: String,
                version: String = "",
            ): RetroArchStatus {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) {
                    return RetroArchStatus(state = RetroArchPlayState.OFFLINE, version = version)
                }
                val body = trimmed.removePrefix("GET_STATUS").trim()
                val firstSpace = body.indexOf(' ')
                val token = (if (firstSpace >= 0) body.substring(0, firstSpace) else body).uppercase()
                val rest = if (firstSpace >= 0) body.substring(firstSpace + 1).trim() else ""
                val parts = rest.split(",").map { it.trim() }
                val system = parts.getOrNull(0).orEmpty()
                val content = parts.getOrNull(1).orEmpty()
                return when (token) {
                    "PLAYING" ->
                        RetroArchStatus(
                            state = RetroArchPlayState.PLAYING,
                            system = system,
                            contentName = content,
                            version = version,
                        )
                    "PAUSED" ->
                        RetroArchStatus(
                            state = RetroArchPlayState.PAUSED,
                            system = system,
                            contentName = content,
                            version = version,
                        )
                    "CONTENTLESS" ->
                        RetroArchStatus(
                            state = RetroArchPlayState.CONTENTLESS,
                            version = version,
                        )
                    else ->
                        RetroArchStatus(
                            state = RetroArchPlayState.OFFLINE,
                            version = version,
                            lastError = "Unrecognized reply: $trimmed",
                        )
                }
            }
        }
    }

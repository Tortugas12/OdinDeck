package dev.odindeck.launcher.data.pc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends a standard Wake-on-LAN UDP magic packet (6x 0xFF + 16x 6-byte MAC = 102 bytes)
 * on port 9 and polls host reachability with exponential backoff.
 */
@Singleton
class WakeOnLanSender
    @Inject
    constructor() {
        fun buildMagicPacket(macAddress: String): ByteArray {
            val macBytes = parseMacBytes(macAddress)
            val packet = ByteArray(MAGIC_PACKET_LENGTH)
            for (i in 0 until 6) {
                packet[i] = 0xFF.toByte()
            }
            var offset = 6
            repeat(16) {
                System.arraycopy(macBytes, 0, packet, offset, 6)
                offset += 6
            }
            return packet
        }

        suspend fun sendMagicPacket(
            macAddress: String,
            broadcastIp: String = DEFAULT_BROADCAST_IP,
            port: Int = WOL_PORT,
        ): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val payload = buildMagicPacket(macAddress)
                    val address = InetAddress.getByName(broadcastIp)
                    DatagramSocket().use { socket ->
                        socket.broadcast = true
                        val datagram = DatagramPacket(payload, payload.size, address, port)
                        socket.send(datagram)
                    }
                }
            }

        suspend fun wakeAndPollUntilOnline(
            macAddress: String,
            broadcastIp: String = DEFAULT_BROADCAST_IP,
            maxAttempts: Int = 8,
            checkOnline: suspend () -> Boolean,
        ): Boolean {
            sendMagicPacket(macAddress, broadcastIp).onFailure { return false }
            var delayMs = INITIAL_POLL_DELAY_MS
            repeat(maxAttempts) {
                delay(delayMs)
                if (checkOnline()) return true
                delayMs = (delayMs * 2).coerceAtMost(MAX_POLL_DELAY_MS)
            }
            return false
        }

        private fun parseMacBytes(macAddress: String): ByteArray {
            val hex =
                macAddress
                    .trim()
                    .replace(":", "")
                    .replace("-", "")
                    .replace(".", "")
            require(hex.length == 12) { "Invalid MAC address format: $macAddress" }
            return ByteArray(6) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }

        companion object {
            const val MAGIC_PACKET_LENGTH = 102
            const val WOL_PORT = 9
            const val DEFAULT_BROADCAST_IP = "255.255.255.255"
            private const val INITIAL_POLL_DELAY_MS = 1500L
            private const val MAX_POLL_DELAY_MS = 8000L
        }
    }

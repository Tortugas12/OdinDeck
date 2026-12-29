package dev.odindeck.launcher.data.ra

import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure-Kotlin RetroAchievements local ROM hasher supporting system-specific header stripping
 * and byte-order normalization (NES iNES, SNES SMC copier headers, N64 v64/n64 byte-swapping,
 * plus streaming MD5 for GB/GBC/GBA/Genesis/PS1/PSP/etc.).
 */
object RaLocalHasher {
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val INES_HEADER_SIZE = 16
    private const val SNES_COPIER_HEADER_SIZE = 512

    fun computeHash(
        platformSlug: String,
        bytes: ByteArray,
    ): String {
        val canonical = PlatformCanonicalizer.canonicalSlug(platformSlug)
        val normalized =
            when (canonical) {
                "nes" -> stripInesHeader(bytes)
                "snes" -> stripSnesCopierHeader(bytes)
                "n64" -> normalizeN64Endianness(bytes)
                else -> bytes
            }
        return md5Hex(normalized)
    }

    fun computeHash(
        platformSlug: String,
        inputStream: InputStream,
        totalSizeBytes: Long = -1L,
    ): String {
        val canonical = PlatformCanonicalizer.canonicalSlug(platformSlug)
        return when (canonical) {
            "nes" -> computeHash(canonical, inputStream.readBytes())
            "snes" -> {
                if (totalSizeBytes > SNES_COPIER_HEADER_SIZE && totalSizeBytes % 1024L == SNES_COPIER_HEADER_SIZE.toLong()) {
                    skipFully(inputStream, SNES_COPIER_HEADER_SIZE)
                    md5HexStream(inputStream)
                } else {
                    computeHash(canonical, inputStream.readBytes())
                }
            }
            "n64" -> computeHash(canonical, inputStream.readBytes())
            else -> md5HexStream(inputStream)
        }
    }

    internal fun stripInesHeader(bytes: ByteArray): ByteArray =
        if (bytes.size > INES_HEADER_SIZE && startsWithBytes(bytes, 0x4E, 0x45, 0x53, 0x1A)) {
            bytes.copyOfRange(INES_HEADER_SIZE, bytes.size)
        } else {
            bytes
        }

    internal fun stripSnesCopierHeader(bytes: ByteArray): ByteArray =
        if (bytes.size > SNES_COPIER_HEADER_SIZE && bytes.size % 1024 == SNES_COPIER_HEADER_SIZE) {
            bytes.copyOfRange(SNES_COPIER_HEADER_SIZE, bytes.size)
        } else {
            bytes
        }

    internal fun normalizeN64Endianness(bytes: ByteArray): ByteArray {
        if (bytes.size < 4) return bytes
        if (startsWithBytes(bytes, 0x80, 0x37, 0x12, 0x40)) return bytes
        if (startsWithBytes(bytes, 0x37, 0x80, 0x40, 0x12)) return swapBytePairs(bytes)
        if (startsWithBytes(bytes, 0x40, 0x12, 0x37, 0x80)) return reverseFourByteWords(bytes)
        return bytes
    }

    private fun startsWithBytes(
        bytes: ByteArray,
        vararg expected: Int,
    ): Boolean {
        if (bytes.size < expected.size) return false
        for (i in expected.indices) {
            if ((bytes[i].toInt() and 0xFF) != expected[i]) return false
        }
        return true
    }

    private fun swapBytePairs(bytes: ByteArray): ByteArray {
        val out = bytes.copyOf()
        var i = 0
        while (i + 1 < out.size) {
            val tmp = out[i]
            out[i] = out[i + 1]
            out[i + 1] = tmp
            i += 2
        }
        return out
    }

    private fun reverseFourByteWords(bytes: ByteArray): ByteArray {
        val out = bytes.copyOf()
        var i = 0
        while (i + 3 < out.size) {
            val t0 = out[i]
            val t1 = out[i + 1]
            out[i] = out[i + 3]
            out[i + 1] = out[i + 2]
            out[i + 2] = t1
            out[i + 3] = t0
            i += 4
        }
        return out
    }

    private fun skipFully(
        input: InputStream,
        bytesToSkip: Int,
    ) {
        var remaining = bytesToSkip.toLong()
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped <= 0L) {
                if (input.read() < 0) break
                remaining -= 1L
            } else {
                remaining -= skipped
            }
        }
    }

    private fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    private fun md5HexStream(input: InputStream): String {
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(STREAM_BUFFER_BYTES)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }
}

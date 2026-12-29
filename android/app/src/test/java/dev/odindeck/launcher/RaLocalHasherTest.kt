package dev.odindeck.launcher

import dev.odindeck.launcher.data.ra.RaLocalHasher
import dev.odindeck.launcher.ui.detail.buildRaBadgeUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RaLocalHasherTest {
    @Test
    fun `NES hasher strips 16-byte iNES header before MD5`() {
        val romBody = ByteArray(1024) { (it % 251).toByte() }
        val header = ByteArray(16)
        header[0] = 0x4E.toByte()
        header[1] = 0x45.toByte()
        header[2] = 0x53.toByte()
        header[3] = 0x1A.toByte()
        val withHeader = header + romBody

        assertEquals(
            RaLocalHasher.computeHash("nes", romBody),
            RaLocalHasher.computeHash("nes", withHeader),
        )
    }

    @Test
    fun `SNES hasher strips 512-byte copier header when size mod 1024 is 512`() {
        val romBody = ByteArray(2048) { (it % 199).toByte() }
        val copierHeader = ByteArray(512) { 0x55 }
        val withHeader = copierHeader + romBody

        assertEquals(
            RaLocalHasher.computeHash("snes", romBody),
            RaLocalHasher.computeHash("snes", withHeader),
        )
    }

    @Test
    fun `N64 hasher normalizes v64 and n64 byte orders to match z64`() {
        val z64 = byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40, 0x11, 0x22, 0x33, 0x44)
        val v64 = byteArrayOf(0x37, 0x80.toByte(), 0x40, 0x12, 0x22, 0x11, 0x44, 0x33)
        val n64 = byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte(), 0x44, 0x33, 0x22, 0x11)

        val expected = RaLocalHasher.computeHash("n64", z64)
        assertEquals(expected, RaLocalHasher.computeHash("n64", v64))
        assertEquals(expected, RaLocalHasher.computeHash("n64", n64))
    }

    @Test
    fun `buildRaBadgeUrl formats unlocked and locked badge URLs`() {
        assertEquals(
            "https://media.retroachievements.org/Badge/12345.png",
            buildRaBadgeUrl("12345", isEarned = true),
        )
        assertEquals(
            "https://media.retroachievements.org/Badge/12345_lock.png",
            buildRaBadgeUrl("12345", isEarned = false),
        )
        assertNull(buildRaBadgeUrl("  ", isEarned = true))
    }
}

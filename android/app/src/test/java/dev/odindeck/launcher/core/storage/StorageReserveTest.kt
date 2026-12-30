package dev.odindeck.launcher.core.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class StorageReserveTest {
    @TempDir
    lateinit var dir: File

    private val reserve get() = File(dir, "storage_reserve")
    private val allocate: (File, Long) -> Unit = { file, bytes -> file.writeBytes(ByteArray(bytes.toInt())) }

    @Test
    fun `space is set aside while there is plenty and given back when there is none`() {
        StorageReserve.update(dir, hasRoom = true, freeBytes = 10_000_000_000L, allocate)
        assertEquals(StorageReserve.RESERVE_BYTES, reserve.length())

        StorageReserve.update(dir, hasRoom = true, freeBytes = 50_000_000L, allocate)
        assertTrue(reserve.exists(), "Low but usable space keeps the reserve")

        StorageReserve.update(dir, hasRoom = false, freeBytes = 60_000_000L, allocate)
        assertFalse(reserve.exists())
    }

    @Test
    fun `a reserve that can't be written leaves nothing behind`() {
        StorageReserve.update(dir, hasRoom = true, freeBytes = 10_000_000_000L) { file, _ ->
            file.writeText("partial")
            error("No space left on device")
        }
        assertFalse(reserve.exists())
    }
}

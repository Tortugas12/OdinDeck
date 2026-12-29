package dev.odindeck.launcher.data.download

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RomDownloadNotificationPolicyTest {
    @Test
    fun `canRunRomFallbackDownloadOnNetwork enforces wifi only policy`() {
        assertTrue(canRunRomFallbackDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = true, hasInternet = true))
        assertFalse(canRunRomFallbackDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = false, hasInternet = true))
        assertFalse(canRunRomFallbackDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = true, hasInternet = false))
        assertTrue(canRunRomFallbackDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = false, hasInternet = true))
        assertFalse(canRunRomFallbackDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = true, hasInternet = false))
    }

    @Test
    fun `romDownloadNotificationIdFor maps deterministically into reserved range`() {
        val idA = romDownloadNotificationIdFor("task-alpha")
        val idB = romDownloadNotificationIdFor("task-alpha")
        assertEquals(idA, idB)
        assertTrue(idA in ROM_NOTIFICATION_ID_BASE..(ROM_NOTIFICATION_ID_BASE + 0x0FFF))
    }

    @Test
    fun `SharedPrefsRomRetryCountStore persists and clears retry counts`() {
        val map = mutableMapOf<String, Int>()
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putInt(any(), any()) } answers {
            map[firstArg()] = secondArg()
            editor
        }
        every { editor.remove(any()) } answers {
            map.remove(firstArg())
            editor
        }
        val prefs = mockk<SharedPreferences>()
        every { prefs.getInt(any(), any()) } answers { map[firstArg()] ?: secondArg() }
        every { prefs.edit() } returns editor

        val store = SharedPrefsRomRetryCountStore(prefs)
        assertEquals(0, store.get("t1"))
        store.put("t1", 2)
        assertEquals(2, store.get("t1"))
        store.remove("t1")
        assertEquals(0, store.get("t1"))
        verify { editor.apply() }
    }
}

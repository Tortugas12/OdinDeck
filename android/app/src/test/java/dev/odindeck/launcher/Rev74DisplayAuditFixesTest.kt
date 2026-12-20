package dev.odindeck.launcher

import android.content.SharedPreferences
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.display.shouldExpectSbsSwitchOnExit
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.core.storage.EncryptedSecretStore
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.plugin.XrDeviceStateDto
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException

class Rev74DisplayAuditFixesTest {
    @Test
    fun `shouldStopCompanionRuntimeOnHostDestroy returns true only on non-config destroy without external main`() {
        assertTrue(
            shouldStopCompanionRuntimeOnHostDestroy(
                isChangingConfigurations = false,
                isExternalMainActivityShowing = false,
            ),
        )
        assertFalse(
            shouldStopCompanionRuntimeOnHostDestroy(
                isChangingConfigurations = true,
                isExternalMainActivityShowing = false,
            ),
        )
        assertFalse(
            shouldStopCompanionRuntimeOnHostDestroy(
                isChangingConfigurations = false,
                isExternalMainActivityShowing = true,
            ),
        )
        assertFalse(
            shouldStopCompanionRuntimeOnHostDestroy(
                isChangingConfigurations = true,
                isExternalMainActivityShowing = true,
            ),
        )
    }

    @Test
    fun `shouldExpectSbsSwitchOnExit gates SBS expectation to connected XR or active SBS states`() {
        assertFalse(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = null,
                    isExternalDisplaySbsWide = false,
                    isSession3dSbsActive = false,
                ),
            ),
        )
        assertFalse(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = XrDeviceStateDto(isConnected = false, is3dSbsActive = false),
                    isExternalDisplaySbsWide = false,
                    isSession3dSbsActive = false,
                ),
            ),
        )
        assertTrue(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = XrDeviceStateDto(isConnected = true, is3dSbsActive = false),
                    isExternalDisplaySbsWide = false,
                    isSession3dSbsActive = false,
                ),
            ),
        )
        assertFalse(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = XrDeviceStateDto(isConnected = true, is3dSbsActive = false),
                    isExternalDisplaySbsWide = false,
                    isSession3dSbsActive = true,
                ),
            ),
        )
        assertTrue(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = null,
                    isExternalDisplaySbsWide = true,
                    isSession3dSbsActive = false,
                ),
            ),
        )
        assertTrue(
            shouldExpectSbsSwitchOnExit(
                CompanionDisplayState(
                    xrState = XrDeviceStateDto(isConnected = false, is3dSbsActive = true),
                    isExternalDisplaySbsWide = false,
                    isSession3dSbsActive = true,
                ),
            ),
        )
    }

    @Test
    fun `XrSessionController isLaunchPreparationInProgress ref-counts overlapping launches and resets on stop`() {
        val controller =
            XrSessionController(
                bridge = mockk<ExternalPluginBridge>(relaxed = true),
                themePackRepository = mockk<ThemePackRepository>(relaxed = true),
                sessionBus = CompanionSessionBus(),
            )
        assertFalse(controller.isLaunchPreparationInProgress)

        controller.isLaunchPreparationInProgress = true
        controller.isLaunchPreparationInProgress = true
        assertTrue(controller.isLaunchPreparationInProgress)

        controller.isLaunchPreparationInProgress = false
        assertTrue(controller.isLaunchPreparationInProgress)

        controller.isLaunchPreparationInProgress = false
        assertFalse(controller.isLaunchPreparationInProgress)

        // Underflow guard: extra false assignments never drive the counter negative
        controller.isLaunchPreparationInProgress = false
        controller.isLaunchPreparationInProgress = false
        controller.isLaunchPreparationInProgress = true
        assertTrue(controller.isLaunchPreparationInProgress)
        controller.isLaunchPreparationInProgress = false
        assertFalse(controller.isLaunchPreparationInProgress)

        // stop() hard-resets even with multiple active references
        controller.isLaunchPreparationInProgress = true
        controller.isLaunchPreparationInProgress = true
        controller.stop()
        assertFalse(controller.isLaunchPreparationInProgress)
    }

    @Test
    fun `EncryptedSecretStore delegates to prefs on first-try success`() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(any(), any()) } returns editor
        every { editor.remove(any()) } returns editor
        every { editor.clear() } returns editor

        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.edit() } returns editor
        every { prefs.getString(SecretStore.KEY_ROMM_TOKEN, null) } returns "secret-token"

        val deleted = mutableListOf<String>()
        val store =
            EncryptedSecretStore(
                prefsFactory = { prefs },
                deletePrefs = { deleted += it },
            )

        store.put(SecretStore.KEY_ROMM_TOKEN, "secret-token")
        assertEquals("secret-token", store.get(SecretStore.KEY_ROMM_TOKEN))
        assertFalse(store.isUsingEphemeralFallback)
        verify(exactly = 1) { editor.putString(SecretStore.KEY_ROMM_TOKEN, "secret-token") }
        assertFalse(deleted.contains("odindeck_secure_prefs"))
    }

    @Test
    fun `EncryptedSecretStore deletes corrupted store and recovers on second attempt`() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(any(), any()) } returns editor
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.edit() } returns editor
        every { prefs.getString(SecretStore.KEY_APOLLO_PASSWORD, null) } returns "recovered"

        var attempts = 0
        val deleted = mutableListOf<String>()
        val store =
            EncryptedSecretStore(
                prefsFactory = {
                    attempts += 1
                    if (attempts == 1) {
                        throw GeneralSecurityException("Keystore key invalidated")
                    }
                    prefs
                },
                deletePrefs = { deleted += it },
            )

        store.put(SecretStore.KEY_APOLLO_PASSWORD, "recovered")
        assertEquals("recovered", store.get(SecretStore.KEY_APOLLO_PASSWORD))
        assertEquals(2, attempts)
        assertFalse(deleted.contains("odindeck_secure_prefs"))
        assertFalse(store.isUsingEphemeralFallback)
    }

    @Test
    fun `EncryptedSecretStore sets isUsingEphemeralFallback and uses RAM fallback when both attempts fail`() {
        var attempts = 0
        val deleted = mutableListOf<String>()
        val store =
            EncryptedSecretStore(
                prefsFactory = {
                    attempts += 1
                    throw GeneralSecurityException("Keystore unavailable #$attempts")
                },
                deletePrefs = { deleted += it },
            )

        store.put(SecretStore.KEY_PLAYNITE_TOKEN, "ram-token")
        assertTrue(store.isUsingEphemeralFallback)
        assertEquals(2, attempts)
        assertFalse(deleted.contains("odindeck_secure_prefs"))
        assertEquals("ram-token", store.get(SecretStore.KEY_PLAYNITE_TOKEN))

        store.remove(SecretStore.KEY_PLAYNITE_TOKEN)
        assertNull(store.get(SecretStore.KEY_PLAYNITE_TOKEN))

        store.put(SecretStore.KEY_RA_API_KEY, "ra-key")
        store.put(SecretStore.KEY_SGDB_API_KEY, "sgdb-key")
        store.clearAll()
        assertNull(store.get(SecretStore.KEY_RA_API_KEY))
        assertNull(store.get(SecretStore.KEY_SGDB_API_KEY))
    }
}

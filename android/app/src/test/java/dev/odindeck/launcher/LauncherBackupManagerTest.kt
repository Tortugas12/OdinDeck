package dev.odindeck.launcher

import dev.odindeck.launcher.data.backup.LauncherBackupManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.settings.ButtonRemapCodec
import dev.odindeck.launcher.ui.settings.KioskPinPolicy
import dev.odindeck.launcher.ui.settings.RemappableAction
import dev.odindeck.launcher.ui.settings.RemappableButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherBackupManagerTest {
    @Test
    fun `plain config export excludes secrets and round-trips cleanly`() {
        val original =
            LauncherPreferences(
                activeThemeId = LauncherPreferences.BUILTIN_NORD_AURORA_ID,
                swapNintendoButtons = true,
                gridColumns = 5,
                libraryLayoutMode = LauncherPreferences.LIBRARY_LAYOUT_COVERFLOW,
                tileAspectRatio = LauncherPreferences.TILE_ASPECT_BOXART,
                showPerformanceHud = true,
                bgmEnabled = true,
            )
        val raw = LauncherBackupManager.exportToJson(original)
        val imported = LauncherBackupManager.importFromJson(raw).getOrThrow()

        assertNull(imported.backup.encryptedSecrets)
        assertTrue(imported.decryptedSecrets.isEmpty())
        val applied = LauncherBackupManager.applyToPreferences(LauncherPreferences(), imported.backup)
        assertEquals(LauncherPreferences.BUILTIN_NORD_AURORA_ID, applied.activeThemeId)
        assertTrue(applied.swapNintendoButtons)
        assertEquals(5, applied.gridColumns)
        assertEquals(LauncherPreferences.LIBRARY_LAYOUT_COVERFLOW, applied.libraryLayoutMode)
        assertEquals(LauncherPreferences.TILE_ASPECT_BOXART, applied.tileAspectRatio)
        assertTrue(applied.showPerformanceHud)
        assertTrue(applied.bgmEnabled)
    }

    @Test
    fun `passphrase-encrypted secrets round-trip with AES-256-GCM and reject wrong passphrase`() {
        val secrets = mapOf("romm_token" to "tok_secret_123", "seerr_key" to "api_key_456")
        val raw =
            LauncherBackupManager.exportToJson(
                prefs = LauncherPreferences(),
                secrets = secrets,
                passphrase = "my-strong-console-passphrase",
            )
        assertFalse(raw.contains("tok_secret_123"))

        val decrypted =
            LauncherBackupManager
                .importFromJson(raw, passphrase = "my-strong-console-passphrase")
                .getOrThrow()
                .decryptedSecrets
        assertEquals(secrets, decrypted)

        val wrong = LauncherBackupManager.importFromJson(raw, passphrase = "wrong-passphrase")
        assertTrue(wrong.isFailure)
    }

    @Test
    fun `kiosk PIN policy hashes and verifies 4-digit PINs and button remap codec round-trips`() {
        assertTrue(KioskPinPolicy.isValidPinFormat("4289"))
        assertFalse(KioskPinPolicy.isValidPinFormat("12"))
        assertFalse(KioskPinPolicy.isValidPinFormat("abcd"))

        val hash = KioskPinPolicy.hashPin("4289")
        assertTrue(KioskPinPolicy.verifyPin("4289", hash))
        assertFalse(KioskPinPolicy.verifyPin("0000", hash))

        val encoded =
            ButtonRemapCodec.encode(
                mapOf(
                    RemappableButton.BUTTON_X to RemappableAction.GLOBAL_SEARCH,
                    RemappableButton.BUTTON_L3 to RemappableAction.DISABLED,
                ),
            )
        val decoded = ButtonRemapCodec.decode(encoded)
        assertEquals(RemappableAction.GLOBAL_SEARCH, decoded[RemappableButton.BUTTON_X])
        assertEquals(RemappableAction.DISABLED, decoded[RemappableButton.BUTTON_L3])
        assertEquals(RemappableAction.OPEN_QUICK_CONSOLE, decoded[RemappableButton.BUTTON_START])
    }
}

package dev.odindeck.launcher

import dev.odindeck.launcher.data.backup.LauncherBackupManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class LauncherBackupManagerTest {
    private val changed =
        LauncherPreferences(
            activeThemeId = LauncherPreferences.BUILTIN_NORD_AURORA_ID,
            swapNintendoButtons = true,
            gridColumns = 5,
            libraryLayoutMode = LauncherPreferences.LIBRARY_LAYOUT_COVERFLOW,
            showPerformanceHud = true,
            bgmEnabled = true,
            romDownloadWifiOnly = true,
            jellyfinOfflineStorageCapGb = 20,
            xrGlanceDownTriggerPitchDeg = -30,
            mediaSkipIntervalsByPackage = mapOf("com.example.player" to 30),
            pinnedCompanionMediaPackages = listOf("com.example.player"),
            favoritePlatformSlugs = setOf("gba"),
        )

    @Test
    fun `every setting survives an export and import`() {
        val raw = LauncherBackupManager.exportToJson(changed)
        assertEquals(changed, LauncherBackupManager.importFromJson(raw, LauncherPreferences()).getOrThrow())
    }

    @Test
    fun `folders and device access stay with the device`() {
        val device =
            LauncherPreferences(
                onboardingCompleted = true,
                baseRomTreeUri = "content://roms",
                baseRomDisplayName = "ROMs",
                jellyfinMoviesFolderUri = "content://movies",
            )
        val raw = LauncherBackupManager.exportToJson(changed.copy(allowRootSaves = true, baseRomTreeUri = "content://elsewhere"))
        assertFalse(raw.contains("content://"))
        val applied = LauncherBackupManager.importFromJson(raw, device).getOrThrow()
        val expected =
            changed.copy(
                onboardingCompleted = true,
                baseRomTreeUri = "content://roms",
                baseRomDisplayName = "ROMs",
                jellyfinMoviesFolderUri = "content://movies",
            )
        assertEquals(expected, applied)
    }

    @Test
    fun `the device-only list names real settings`() {
        val fields =
            LauncherPreferences::class.java.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) }
                .map { it.name }
        assertEquals(fields.toSet(), LauncherBackupManager.portableSettings + LauncherBackupManager.DEVICE_ONLY_SETTINGS)
    }

    @Test
    fun `a backup from version 2_1 still works`() {
        val old = """{"schemaVersion":1,"exportedAtMs":1,"gridColumns":7,"bgmEnabled":true,"buttonRemapJson":null}"""
        val applied = LauncherBackupManager.importFromJson(old, LauncherPreferences(romDownloadWifiOnly = true)).getOrThrow()
        assertEquals(LauncherPreferences(romDownloadWifiOnly = true, gridColumns = 7, bgmEnabled = true), applied)
    }

    @Test
    fun `other files are refused`() {
        val files =
            listOf(
                "",
                "hello",
                "[]",
                "{}",
                """{"schemaVersion":99,"settings":{"gridColumns":5}}""",
                """{"schemaVersion":2,"settings":{"gridColumns":"x"}}""",
                """{"schemaVersion":2}""",
            )
        for (raw in files) {
            assertTrue(raw, LauncherBackupManager.importFromJson(raw, LauncherPreferences()).isFailure)
        }
    }
}

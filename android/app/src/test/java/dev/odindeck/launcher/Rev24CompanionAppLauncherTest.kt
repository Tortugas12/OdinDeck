package dev.odindeck.launcher

import android.view.Display
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.recordRecentCompanionApp
import dev.odindeck.launcher.core.display.resolveCompanionTargetDisplayId
import dev.odindeck.launcher.core.display.resolveRecentCompanionApps
import dev.odindeck.launcher.core.display.shouldPreserveExternalGameOnHomeIntent
import dev.odindeck.launcher.core.display.sortCompanionApps
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.companion.cardLabelsFor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev24CompanionAppLauncherTest {
    private fun sampleGame(): GameItem =
        GameItem(
            id = "g1",
            remoteId = "1",
            platformId = "snes",
            platformSlug = "snes",
            sourceType = SourceType.LOCAL_ROM,
            title = "Chrono Trigger",
            sortTitle = "chrono trigger",
            isInstalled = true,
        )

    private fun sampleApps(): List<InstalledAppItem> =
        listOf(
            InstalledAppItem(
                packageName = "com.spotify.music",
                label = "Spotify",
                icon = null,
                category = AppCategory.APP,
                isPinned = false,
                isHidden = false,
            ),
            InstalledAppItem(
                packageName = "com.android.chrome",
                label = "Chrome",
                icon = null,
                category = AppCategory.APP,
                isPinned = true,
                isHidden = false,
            ),
            InstalledAppItem(
                packageName = "org.citra.emu",
                label = "Azahar",
                icon = null,
                category = AppCategory.EMULATOR,
                isPinned = true,
                isHidden = false,
            ),
            InstalledAppItem(
                packageName = "com.hidden.app",
                label = "Hidden App",
                icon = null,
                category = AppCategory.APP,
                isPinned = true,
                isHidden = true,
            ),
            InstalledAppItem(
                packageName = "com.miHoYo.GenshinImpact",
                label = "Genshin Impact",
                icon = null,
                category = AppCategory.GAME,
                isPinned = false,
                isHidden = false,
            ),
        )

    @Test
    fun `resolveCompanionTargetDisplayId routes Beast and Thor Pro displays accurately`() {
        val beastInGame =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                activeGame = sampleGame(),
            )
        assertEquals(Display.DEFAULT_DISPLAY, resolveCompanionTargetDisplayId(beastInGame))

        val beastBrowsing =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                isExternalMainPresentationShowing = true,
            )
        assertEquals(Display.DEFAULT_DISPLAY, resolveCompanionTargetDisplayId(beastBrowsing))

        val thorCompanion = CompanionDisplayState(activeCompanionDisplayId = 1)
        assertEquals(1, resolveCompanionTargetDisplayId(thorCompanion))

        assertNull(resolveCompanionTargetDisplayId(CompanionDisplayState()))
    }

    @Test
    fun `sortCompanionApps puts pinned first, excludes hidden, filters category, and sorts alphabetically`() {
        val allSorted = sortCompanionApps(sampleApps(), category = null)
        assertEquals(
            listOf("Azahar", "Chrome", "Genshin Impact", "Spotify"),
            allSorted.map { it.label },
        )

        val appsOnly = sortCompanionApps(sampleApps(), category = AppCategory.APP)
        assertEquals(
            listOf("Chrome", "Spotify"),
            appsOnly.map { it.label },
        )
    }

    @Test
    fun `recordRecentCompanionApp and resolveRecentCompanionApps prepend, dedupe, cap at 4, and omit hidden`() {
        var recent = emptyList<String>()
        recent = recordRecentCompanionApp(recent, "com.spotify.music")
        recent = recordRecentCompanionApp(recent, "com.android.chrome")
        recent = recordRecentCompanionApp(recent, "org.citra.emu")
        recent = recordRecentCompanionApp(recent, "com.miHoYo.GenshinImpact")
        recent = recordRecentCompanionApp(recent, "com.spotify.music")
        recent = recordRecentCompanionApp(recent, "com.extra.fifth")

        assertEquals(
            listOf(
                "com.extra.fifth",
                "com.spotify.music",
                "com.miHoYo.GenshinImpact",
                "org.citra.emu",
            ),
            recent,
        )

        val resolved =
            resolveRecentCompanionApps(
                apps = sampleApps(),
                recentPackages = listOf("com.hidden.app", "com.missing.app", "com.spotify.music", "com.android.chrome"),
            )
        assertEquals(listOf("com.spotify.music", "com.android.chrome"), resolved.map { it.packageName })
    }

    @Test
    fun `shouldPreserveExternalGameOnHomeIntent is true only when in game on external display with active companion app`() {
        val activeState =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                activeGame = sampleGame(),
                activeCompanionAppPackage = "com.spotify.music",
            )
        assertTrue(shouldPreserveExternalGameOnHomeIntent(activeState))

        assertFalse(shouldPreserveExternalGameOnHomeIntent(activeState.copy(activeCompanionAppPackage = null)))
        assertFalse(shouldPreserveExternalGameOnHomeIntent(activeState.copy(activeGame = null)))
        assertFalse(shouldPreserveExternalGameOnHomeIntent(activeState.copy(activeExternalDisplayId = null)))
    }

    @Test
    fun `cardLabelsFor keeps VITURE Beast page 0 default and Artwork at logicalPage 0`() {
        val xrLabels = cardLabelsFor(hasXrBeast = true)
        assertEquals("VITURE Beast", xrLabels[0])
        assertEquals("Artwork", xrLabels[1])
        assertEquals("Media", xrLabels[2])

        val standardLabels = cardLabelsFor(hasXrBeast = false)
        assertEquals("Artwork", standardLabels[0])
        assertEquals("Media", standardLabels[1])
    }

    @Test
    fun `LauncherPreferences defaults enable companion return pill and empty recent list`() {
        val defaults = LauncherPreferences()
        assertTrue(defaults.companionReturnPillEnabled)
        assertTrue(defaults.recentCompanionAppPackages.isEmpty())
    }
}

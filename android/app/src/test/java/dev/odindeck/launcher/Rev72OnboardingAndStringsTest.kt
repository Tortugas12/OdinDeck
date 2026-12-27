package dev.odindeck.launcher

import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.settings.SettingsCategory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class Rev72OnboardingAndStringsTest {
    private fun resolveAppFile(relativePath: String): File =
        File(relativePath).takeIf { it.exists() }
            ?: File("android/app/$relativePath")

    @Test
    fun `all 16 SettingsCategory entries expose unique non-zero titleRes IDs`() {
        val entries = SettingsCategory.entries
        assertEquals(16, entries.size)
        val titleResIds = entries.map { it.titleRes }
        assertTrue(titleResIds.all { it != 0 })
        assertEquals(entries.size, titleResIds.toSet().size)
        entries.forEach { category ->
            assertNotEquals("", category.title.trim())
        }
    }

    @Test
    fun `onboarding Step 3 deep-link opens Settings directly on SECTION_ROMM`() {
        val initial = ConsoleNavState(showOnboarding = true)
        val finished =
            ConsoleNavReducer.finishOnboarding(
                state = initial,
                defaultStartupTab = ConsoleTab.HOME.name,
                visibleTabs = ConsoleTab.entries,
            )
        val opened = ConsoleNavReducer.openSettings(finished, ConsoleNavState.SECTION_ROMM)
        assertFalse(opened.showOnboarding)
        assertTrue(opened.isSettingsOpen)
        assertEquals(ConsoleNavState.SECTION_ROMM, opened.settingsSection)
    }

    @Test
    fun `strings xml parses cleanly with all expected onboarding and settings category keys`() {
        val stringsFile = resolveAppFile("src/main/res/values/strings.xml")
        assertTrue(stringsFile.exists(), "Expected strings.xml at ${stringsFile.path}")

        val doc =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(stringsFile)
        doc.documentElement.normalize()

        val stringNodes = doc.getElementsByTagName("string")
        val parsedStrings =
            (0 until stringNodes.length)
                .mapNotNull { idx ->
                    val element = stringNodes.item(idx) as? Element ?: return@mapNotNull null
                    val name = element.getAttribute("name")
                    val value = element.textContent.trim()
                    if (name.isNotBlank()) name to value else null
                }.toMap()

        val expectedKeys =
            setOf(
                "download_channel_name",
                "download_channel_desc",
                "sync_channel_name",
                "sync_channel_desc",
                "onboarding_welcome_title",
                "onboarding_welcome_subtitle",
                "onboarding_emulators_detected",
                "onboarding_step1_title",
                "onboarding_step1_done_subtitle",
                "onboarding_step1_todo_subtitle",
                "onboarding_step2_title",
                "onboarding_step2_done_fallback",
                "onboarding_step2_todo_subtitle",
                "onboarding_step3_title",
                "onboarding_step3_done_fallback",
                "onboarding_step3_todo_subtitle",
                "onboarding_action_done",
                "onboarding_action_set",
                "onboarding_action_change",
                "onboarding_action_pick",
                "onboarding_action_connect",
                "onboarding_scan_idle",
                "onboarding_scan_running",
                "onboarding_scan_with_count",
                "onboarding_steps_ready",
                "onboarding_controller_hint",
                "onboarding_enter_app",
                "onboarding_status_completed",
                "onboarding_status_pending",
                "settings_category_storage",
                "settings_category_emulators",
                "settings_category_scrapers",
                "settings_category_romm",
                "settings_category_pc_streaming",
                "settings_category_streaming_services",
                "settings_category_jellyfin",
                "settings_category_media_discovery",
                "settings_category_tailscale",
                "settings_category_retroachievements",
                "settings_category_dual_screen",
                "settings_category_xr_display",
                "settings_category_appearance",
                "settings_category_root_shizuku",
                "settings_category_system",
                "settings_category_external_plugins",
            )

        assertTrue(parsedStrings.keys.containsAll(expectedKeys))
        expectedKeys.forEach { key ->
            assertTrue(parsedStrings[key].orEmpty().isNotBlank(), "String resource '$key' must not be blank")
        }
    }

    @Test
    fun `OnboardingWizard uses semantic theme token and plain-English copy without jargon`() {
        val wizardFile = resolveAppFile("src/main/java/dev/odindeck/launcher/ui/onboarding/OnboardingWizard.kt")
        assertTrue(wizardFile.exists(), "Expected OnboardingWizard.kt at ${wizardFile.path}")
        val source = wizardFile.readText()

        assertFalse(source.contains("ChecklistDoneColor"), "OnboardingWizard must not hardcode ChecklistDoneColor")
        assertFalse(source.contains("\"SAF\""), "OnboardingWizard must not contain raw SAF jargon")
        assertFalse(source.contains("SAF folder"), "OnboardingWizard must not contain SAF folder jargon")
        assertFalse(
            source.contains("least-privilege", ignoreCase = true),
            "OnboardingWizard must not contain least-privilege jargon",
        )
        assertTrue(
            source.contains("LocalOdinSemanticColors.current.statusCompleted"),
            "OnboardingWizard must consume LocalOdinSemanticColors.current.statusCompleted",
        )
    }
}

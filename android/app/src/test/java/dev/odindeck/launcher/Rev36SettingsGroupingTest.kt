package dev.odindeck.launcher

import dev.odindeck.launcher.ui.settings.SettingsCategory
import dev.odindeck.launcher.ui.settings.SettingsRailEntry
import dev.odindeck.launcher.ui.settings.SettingsSectionGroup
import dev.odindeck.launcher.ui.settings.buildGroupedRailItems
import dev.odindeck.launcher.ui.settings.scrollIndexForCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev36SettingsGroupingTest {
    @Test
    fun `all 16 settings categories map to groups with zero duplicates and zero omissions`() {
        val groupedCategories = SettingsSectionGroup.entries.flatMap { it.categories }
        assertEquals(16, SettingsCategory.entries.size)
        assertEquals(SettingsCategory.entries.size, groupedCategories.size)
        assertEquals(SettingsCategory.entries.toSet(), groupedCategories.toSet())
    }

    @Test
    fun `buildGroupedRailItems includes all 5 headers and exact first and last edges`() {
        val entries = buildGroupedRailItems(SettingsCategory.entries)
        val headers = entries.filterIsInstance<SettingsRailEntry.Header>()
        val categories = entries.filterIsInstance<SettingsRailEntry.Category>()

        assertEquals(5, headers.size)
        assertEquals(SettingsSectionGroup.entries, headers.map { it.group })
        assertEquals(16, categories.size)
        assertEquals(21, entries.size)

        assertTrue(categories.first().isFirst)
        assertFalse(categories.first().isLast)
        assertEquals(SettingsCategory.STORAGE, categories.first().category)

        assertFalse(categories.last().isFirst)
        assertTrue(categories.last().isLast)
        assertEquals(SettingsCategory.EXTERNAL_PLUGINS, categories.last().category)

        categories.drop(1).dropLast(1).forEach { entry ->
            assertFalse(entry.isFirst)
            assertFalse(entry.isLast)
        }
    }

    @Test
    fun `empty groups are omitted when subset of categories is visible`() {
        val subset =
            listOf(
                SettingsCategory.STORAGE,
                SettingsCategory.XR_DISPLAY,
                SettingsCategory.SYSTEM,
            )
        val entries = buildGroupedRailItems(subset)
        val headers = entries.filterIsInstance<SettingsRailEntry.Header>().map { it.group }
        val categories = entries.filterIsInstance<SettingsRailEntry.Category>()

        assertEquals(
            listOf(
                SettingsSectionGroup.LIBRARY,
                SettingsSectionGroup.DISPLAYS_XR,
                SettingsSectionGroup.APPEARANCE_SYSTEM,
            ),
            headers,
        )
        assertEquals(subset, categories.map { it.category })
        assertTrue(categories.first().isFirst)
        assertFalse(categories.first().isLast)
        assertFalse(categories.last().isFirst)
        assertTrue(categories.last().isLast)
    }

    @Test
    fun `single visible category has both isFirst and isLast true`() {
        val entries = buildGroupedRailItems(listOf(SettingsCategory.APPEARANCE))
        assertEquals(2, entries.size)
        val categoryEntry = entries[1] as SettingsRailEntry.Category
        assertEquals(SettingsCategory.APPEARANCE, categoryEntry.category)
        assertTrue(categoryEntry.isFirst)
        assertTrue(categoryEntry.isLast)
    }

    @Test
    fun `scrollIndexForCategory returns true LazyColumn index including headers`() {
        val entries = buildGroupedRailItems(SettingsCategory.entries)
        // Index 0: Header(LIBRARY), 1: STORAGE, 2: EMULATORS, 3: SCRAPERS, 4: RETROACHIEVEMENTS
        // Index 5: Header(STREAMING_CLOUD), 6: ROMM, 7: PC_STREAMING, 8: STREAMING_SERVICES, 9: JELLYFIN, 10: MEDIA_DISCOVERY, 11: TAILSCALE
        // Index 12: Header(DISPLAYS_XR), 13: DUAL_SCREEN, 14: XR_DISPLAY
        // Index 15: Header(APPEARANCE_SYSTEM), 16: APPEARANCE, 17: SYSTEM
        // Index 18: Header(ADVANCED), 19: ROOT_SHIZUKU, 20: EXTERNAL_PLUGINS
        assertEquals(1, scrollIndexForCategory(entries, SettingsCategory.STORAGE))
        assertEquals(4, scrollIndexForCategory(entries, SettingsCategory.RETROACHIEVEMENTS))
        assertEquals(6, scrollIndexForCategory(entries, SettingsCategory.ROMM))
        assertEquals(10, scrollIndexForCategory(entries, SettingsCategory.MEDIA_DISCOVERY))
        assertEquals(14, scrollIndexForCategory(entries, SettingsCategory.XR_DISPLAY))
        assertEquals(17, scrollIndexForCategory(entries, SettingsCategory.SYSTEM))
        assertEquals(20, scrollIndexForCategory(entries, SettingsCategory.EXTERNAL_PLUGINS))
    }

    @Test
    fun `scrollIndexForCategory returns 0 when category absent or list empty`() {
        assertEquals(emptyList<SettingsRailEntry>(), buildGroupedRailItems(emptyList()))
        assertEquals(0, scrollIndexForCategory(emptyList(), SettingsCategory.STORAGE))

        val subset = buildGroupedRailItems(listOf(SettingsCategory.STORAGE))
        assertEquals(0, scrollIndexForCategory(subset, SettingsCategory.EXTERNAL_PLUGINS))
    }
}

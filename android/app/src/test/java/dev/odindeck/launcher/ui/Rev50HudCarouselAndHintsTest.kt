package dev.odindeck.launcher.ui

import dev.odindeck.launcher.ui.components.resolveCarouselTabSlots
import dev.odindeck.launcher.ui.input.shouldShowGamepadHintBar
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev50HudCarouselAndHintsTest {
    @Test
    fun `resolveCarouselTabSlots handles empty, single, and two tabs cleanly`() {
        assertEquals(emptyList<ConsoleTab>(), resolveCarouselTabSlots(emptyList(), ConsoleTab.HOME, maxVisible = 5))

        val single = listOf(ConsoleTab.HOME)
        assertEquals(listOf(ConsoleTab.HOME), resolveCarouselTabSlots(single, ConsoleTab.HOME, maxVisible = 5))

        val pair = listOf(ConsoleTab.HOME, ConsoleTab.ALL_GAMES)
        assertEquals(
            listOf(ConsoleTab.HOME, ConsoleTab.ALL_GAMES),
            resolveCarouselTabSlots(pair, ConsoleTab.HOME, maxVisible = 5),
        )
        assertEquals(
            listOf(ConsoleTab.ALL_GAMES, ConsoleTab.HOME),
            resolveCarouselTabSlots(pair, ConsoleTab.ALL_GAMES, maxVisible = 5),
        )
    }

    @Test
    fun `resolveCarouselTabSlots wraps symmetrically across 3 and 5 visible slots`() {
        val allTabs = ConsoleTab.entries
        assertEquals(8, allTabs.size)

        // 3 slots (compact portrait): active at center, wrapping at start and end
        assertEquals(
            listOf(ConsoleTab.DOWNLOADS, ConsoleTab.HOME, ConsoleTab.ALL_GAMES),
            resolveCarouselTabSlots(allTabs, ConsoleTab.HOME, maxVisible = 3),
        )
        assertEquals(
            listOf(ConsoleTab.BIOS, ConsoleTab.DOWNLOADS, ConsoleTab.HOME),
            resolveCarouselTabSlots(allTabs, ConsoleTab.DOWNLOADS, maxVisible = 3),
        )

        // 5 slots (landscape): active at center index 2, wrapping at start and end
        assertEquals(
            listOf(
                ConsoleTab.BIOS,
                ConsoleTab.DOWNLOADS,
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
            ),
            resolveCarouselTabSlots(allTabs, ConsoleTab.HOME, maxVisible = 5),
        )
        assertEquals(
            listOf(
                ConsoleTab.DISCOVER,
                ConsoleTab.BIOS,
                ConsoleTab.DOWNLOADS,
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
            ),
            resolveCarouselTabSlots(allTabs, ConsoleTab.DOWNLOADS, maxVisible = 5),
        )
    }

    @Test
    fun `resolveCarouselTabSlots forces odd slot count for 4-tab or 6-tab lists`() {
        val sixTabs =
            listOf(
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                ConsoleTab.STREAMING,
                ConsoleTab.MEDIA,
                ConsoleTab.DOWNLOADS,
            )
        val slots = resolveCarouselTabSlots(sixTabs, ConsoleTab.SYSTEMS, maxVisible = 5)
        assertEquals(5, slots.size)
        assertEquals(ConsoleTab.SYSTEMS, slots[2])

        val fourTabs = sixTabs.take(4)
        val fourSlots = resolveCarouselTabSlots(fourTabs, ConsoleTab.HOME, maxVisible = 5)
        assertEquals(3, fourSlots.size)
        assertEquals(listOf(ConsoleTab.STREAMING, ConsoleTab.HOME, ConsoleTab.ALL_GAMES), fourSlots)
    }

    @Test
    fun `resolveCarouselTabSlots falls back to index 0 when activeTab is not in visibleTabs`() {
        val subset = listOf(ConsoleTab.HOME, ConsoleTab.ALL_GAMES, ConsoleTab.SYSTEMS)
        val slots = resolveCarouselTabSlots(subset, ConsoleTab.DOWNLOADS, maxVisible = 3)
        assertEquals(listOf(ConsoleTab.SYSTEMS, ConsoleTab.HOME, ConsoleTab.ALL_GAMES), slots)
    }

    @Test
    fun `shouldShowGamepadHintBar obeys truth table`() {
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = false))
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = true))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = false))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = true))
    }
}

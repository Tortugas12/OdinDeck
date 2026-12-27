package dev.odindeck.launcher.ui.settings

internal enum class SettingsSectionGroup(
    val title: String,
    val categories: List<SettingsCategory>,
) {
    LIBRARY(
        title = "Library",
        categories =
            listOf(
                SettingsCategory.STORAGE,
                SettingsCategory.EMULATORS,
                SettingsCategory.SCRAPERS,
                SettingsCategory.RETROACHIEVEMENTS,
            ),
    ),
    STREAMING_CLOUD(
        title = "Streaming & Cloud",
        categories =
            listOf(
                SettingsCategory.ROMM,
                SettingsCategory.PC_STREAMING,
                SettingsCategory.STREAMING_SERVICES,
                SettingsCategory.JELLYFIN,
                SettingsCategory.MEDIA_DISCOVERY,
                SettingsCategory.TAILSCALE,
            ),
    ),
    DISPLAYS_XR(
        title = "Displays & XR",
        categories =
            listOf(
                SettingsCategory.DUAL_SCREEN,
                SettingsCategory.XR_DISPLAY,
            ),
    ),
    APPEARANCE_SYSTEM(
        title = "Appearance & System",
        categories =
            listOf(
                SettingsCategory.APPEARANCE,
                SettingsCategory.SYSTEM,
            ),
    ),
    ADVANCED(
        title = "Advanced",
        categories =
            listOf(
                SettingsCategory.ROOT_SHIZUKU,
                SettingsCategory.EXTERNAL_PLUGINS,
            ),
    ),
}

internal sealed interface SettingsRailEntry {
    val key: String

    data class Header(
        val group: SettingsSectionGroup,
    ) : SettingsRailEntry {
        override val key: String = "header_${group.name}"
    }

    data class Category(
        val category: SettingsCategory,
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : SettingsRailEntry {
        override val key: String = category.name
    }
}

internal fun buildGroupedRailItems(visibleCategories: List<SettingsCategory>): List<SettingsRailEntry> {
    if (visibleCategories.isEmpty()) return emptyList()
    val visibleSet = visibleCategories.toSet()
    val grouped =
        SettingsSectionGroup.entries.mapNotNull { group ->
            val matching = group.categories.filter { it in visibleSet }
            if (matching.isEmpty()) null else group to matching
        }
    val orderedCategories = grouped.flatMap { it.second }
    if (orderedCategories.isEmpty()) return emptyList()
    val firstCategory = orderedCategories.first()
    val lastCategory = orderedCategories.last()

    return buildList {
        grouped.forEach { (group, matching) ->
            add(SettingsRailEntry.Header(group))
            matching.forEach { category ->
                add(
                    SettingsRailEntry.Category(
                        category = category,
                        isFirst = category == firstCategory,
                        isLast = category == lastCategory,
                    ),
                )
            }
        }
    }
}

internal fun scrollIndexForCategory(
    entries: List<SettingsRailEntry>,
    selected: SettingsCategory,
): Int = entries.indexOfFirst { it is SettingsRailEntry.Category && it.category == selected }.coerceAtLeast(0)

internal fun shouldScrollRailToSelected(
    selectedIndex: Int,
    fullyVisibleIndices: Set<Int>,
): Boolean = selectedIndex >= 0 && selectedIndex !in fullyVisibleIndices

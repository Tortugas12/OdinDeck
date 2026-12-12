package dev.odindeck.launcher.ui.search

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.ui.ConsoleNavState
import java.util.Locale

data class SettingsSearchTarget(
    val sectionKey: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String> = emptyList(),
)

sealed interface GlobalSearchResult {
    val stableKey: String
    val displayTitle: String
    val displaySubtitle: String

    data class GameResult(
        val game: GameItem,
        val subtitle: String,
    ) : GlobalSearchResult {
        override val stableKey: String get() = "game:${game.id}"
        override val displayTitle: String get() = game.title
        override val displaySubtitle: String get() = subtitle
    }

    data class AppResult(
        val app: InstalledAppItem,
        val subtitle: String,
    ) : GlobalSearchResult {
        override val stableKey: String get() = "app:${app.packageName}"
        override val displayTitle: String get() = app.label
        override val displaySubtitle: String get() = subtitle
    }

    data class StreamingResult(
        val service: ResolvedStreamingService,
        val subtitle: String,
    ) : GlobalSearchResult {
        override val stableKey: String get() = "stream:${service.spec.id}"
        override val displayTitle: String get() = service.spec.displayName
        override val displaySubtitle: String get() = subtitle
    }

    data class MediaResult(
        val item: JellyfinMediaItem,
        val subtitle: String,
    ) : GlobalSearchResult {
        override val stableKey: String get() = "media:${item.id}"
        override val displayTitle: String get() = item.title
        override val displaySubtitle: String get() = subtitle
    }

    data class SettingsResult(
        val target: SettingsSearchTarget,
    ) : GlobalSearchResult {
        override val stableKey: String get() = "settings:${target.sectionKey}"
        override val displayTitle: String get() = target.title
        override val displaySubtitle: String get() = target.subtitle
    }
}

object GlobalSearchEngine {
    private const val SCORE_PREFIX = 300
    private const val SCORE_WORD_BOUNDARY = 200
    private const val SCORE_SUBSTRING = 100
    private const val SCORE_SECONDARY = 50
    private const val BLANK_GAMES_LIMIT = 6
    private const val BLANK_SETTINGS_LIMIT = 4

    private data class ScoredResult(
        val result: GlobalSearchResult,
        val score: Int,
        val tieBreaker: Long,
    )

    private val allSettingsTargets: List<SettingsSearchTarget> =
        listOf(
            SettingsSearchTarget(
                ConsoleNavState.SECTION_STORAGE,
                "Storage & Folders",
                "Settings · ROMs, BIOS, SD Card",
                listOf("roms", "bios", "folder", "sd", "storage", "saves"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_EMULATORS,
                "Emulators",
                "Settings · Cores & Launchers",
                listOf("emulator", "retroarch", "dolphin", "ppsspp", "nethersx2", "eden", "azahar"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_SCRAPERS,
                "Artwork Scrapers",
                "Settings · IGDB, ScreenScraper, SteamGridDB",
                listOf("scrape", "artwork", "boxart", "covers", "igdb", "steamgriddb"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_ROMM,
                "RomM Server & Saves",
                "Settings · Library Sync & Cloud Saves",
                listOf("romm", "server", "saves", "cloud", "sync"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_PC_STREAMING,
                "PC Streaming & Playnite",
                "Settings · Apollo, Moonlight, Artemis, Playnite",
                listOf("pc", "playnite", "apollo", "artemis", "moonlight", "sunshine", "steam", "wol", "wake"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_STREAMING_SERVICES,
                "Cloud & Remote Play",
                "Settings · Xbox Cloud, PXPlay, Steam Link",
                listOf("streaming", "xbox", "playstation", "pxplay", "xbxplay", "geforce", "cloud"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_JELLYFIN,
                "Jellyfin Media",
                "Settings · Server, Quick Connect & Playback",
                listOf("jellyfin", "media", "movies", "tv", "shows", "quick connect", "stream"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_TAILSCALE,
                "Tailscale VPN",
                "Settings · Remote Mesh VPN",
                listOf("vpn", "tailscale", "wifi", "network", "remote"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_RETROACHIEVEMENTS,
                "RetroAchievements",
                "Settings · Trophies & Hardcore Guard",
                listOf("ra", "achievements", "trophies", "hardcore"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_DUAL_SCREEN,
                "Dual Screen & Companion",
                "Settings · Secondary Display & Companion Deck",
                listOf("dual", "screen", "companion", "hdmi", "display", "oled"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_XR_DISPLAY,
                "XR Glasses & VITURE",
                "Settings · 3DoF, 3D SBS, Electrochromic",
                listOf("xr", "viture", "beast", "glasses", "sbs", "3d", "3dof", "ultrawide", "transparent"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_APPEARANCE,
                "Appearance & Themes",
                "Settings · Themes, Grid, Layout",
                listOf("theme", "themes", "appearance", "colors", "grid", "font", "icons"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_ROOT_SHIZUKU,
                "Root & Shizuku",
                "Settings · Elevated Saves & Shell",
                listOf("root", "shizuku", "magisk", "su", "saves"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_SYSTEM,
                "System & Controls",
                "Settings · Gamepad, Home Launcher, Audio",
                listOf("system", "gamepad", "nintendo", "haptics", "sfx", "home", "wifi", "controls"),
            ),
            SettingsSearchTarget(
                ConsoleNavState.SECTION_EXTERNAL_PLUGINS,
                "Plugins & Extensions",
                "Settings · Feature Modules & External APKs",
                listOf("plugins", "extensions", "modules", "viture"),
            ),
        )

    fun defaultSettingsTargets(visibleSections: List<String> = ConsoleNavState.SETTINGS_SECTIONS): List<SettingsSearchTarget> {
        val allowed = visibleSections.map { it.uppercase(Locale.US) }.toSet()
        return allSettingsTargets.filter { it.sectionKey in allowed }
    }

    fun search(
        query: String,
        games: List<GameItem>,
        apps: List<InstalledAppItem>,
        streamingServices: List<ResolvedStreamingService>,
        visibleSettingsSections: List<SettingsSearchTarget>,
        maxResults: Int = 24,
        mediaItems: List<JellyfinMediaItem> = emptyList(),
    ): List<GlobalSearchResult> {
        if (maxResults <= 0) return emptyList()
        val normalized = query.trim().lowercase(Locale.US)
        if (normalized.isEmpty()) {
            return buildBlankResults(games, visibleSettingsSections, maxResults)
        }
        val scored = mutableListOf<ScoredResult>()
        games.asSequence().filter { !it.isHidden }.forEach { game ->
            val subtitle = buildGameSubtitle(game)
            val score =
                scoreCandidate(
                    primary = game.title,
                    secondary = listOfNotNull(game.platformSlug, game.pcSourceStore, subtitle),
                    query = normalized,
                )
            if (score > 0) {
                val boost = (if (game.isInstalled) 2L else 0L) + (if (game.isFavorite) 1L else 0L)
                scored += ScoredResult(GlobalSearchResult.GameResult(game, subtitle), score, boost)
            }
        }
        apps.asSequence().filter { !it.isHidden }.forEach { app ->
            val subtitle = app.category.displayName
            val score = scoreCandidate(app.label, listOf(subtitle, app.packageName), normalized)
            if (score > 0) {
                scored += ScoredResult(GlobalSearchResult.AppResult(app, subtitle), score, if (app.isPinned) 2L else 0L)
            }
        }
        streamingServices.forEach { service ->
            val subtitle = "${service.spec.subtitle} · ${service.statusLabel}"
            val score = scoreCandidate(service.spec.displayName, listOf(service.spec.subtitle, service.statusLabel), normalized)
            if (score > 0) {
                scored += ScoredResult(GlobalSearchResult.StreamingResult(service, subtitle), score, if (service.isInstalled) 1L else 0L)
            }
        }
        appendMediaMatches(mediaItems, normalized, scored)
        visibleSettingsSections.forEach { target ->
            val score = scoreCandidate(target.title, target.keywords + target.subtitle, normalized)
            if (score > 0) {
                scored += ScoredResult(GlobalSearchResult.SettingsResult(target), score, 0L)
            }
        }
        return scored
            .sortedWith(
                compareByDescending<ScoredResult> { it.score }
                    .thenByDescending { it.tieBreaker }
                    .thenBy { it.result.displayTitle.lowercase(Locale.US) },
            ).take(maxResults)
            .map { it.result }
    }

    private fun appendMediaMatches(
        mediaItems: List<JellyfinMediaItem>,
        query: String,
        scored: MutableList<ScoredResult>,
    ) {
        mediaItems.forEach { item ->
            val subtitle = buildMediaSubtitle(item)
            val secondary = listOfNotNull(item.seriesName, item.year?.toString(), subtitle) + item.genres
            val score = scoreCandidate(item.title, secondary, query)
            if (score > 0) {
                scored += ScoredResult(GlobalSearchResult.MediaResult(item, subtitle), score, if (item.resumePositionMs > 0L) 1L else 0L)
            }
        }
    }

    private fun buildMediaSubtitle(item: JellyfinMediaItem): String {
        val kind =
            when (item.type) {
                JellyfinMediaType.MOVIE -> "Movie"
                JellyfinMediaType.SERIES -> "Series"
                JellyfinMediaType.EPISODE -> "Episode"
                JellyfinMediaType.SEASON -> "Season"
                JellyfinMediaType.OTHER -> "Media"
            }
        val extra =
            when {
                item.seriesName != null && item.seasonNumber != null && item.episodeNumber != null ->
                    "${item.seriesName} S${item.seasonNumber}E${item.episodeNumber}"
                item.year != null -> item.year.toString()
                else -> null
            }
        return if (extra != null) "$kind · $extra" else kind
    }

    private fun buildBlankResults(
        games: List<GameItem>,
        visibleSettingsSections: List<SettingsSearchTarget>,
        maxResults: Int,
    ): List<GlobalSearchResult> {
        val recentOrFavGames =
            games
                .asSequence()
                .filter { !it.isHidden && (it.lastPlayedAt != null || it.isFavorite || it.isInstalled) }
                .sortedWith(
                    compareByDescending<GameItem> { it.lastPlayedAt ?: 0L }
                        .thenByDescending { it.isFavorite }
                        .thenBy { it.title.lowercase(Locale.US) },
                ).take(BLANK_GAMES_LIMIT)
                .map { GlobalSearchResult.GameResult(it, buildGameSubtitle(it)) }
                .toList()
        val quickSettings =
            visibleSettingsSections
                .take(BLANK_SETTINGS_LIMIT)
                .map { GlobalSearchResult.SettingsResult(it) }
        return (recentOrFavGames + quickSettings).take(maxResults)
    }

    private fun buildGameSubtitle(game: GameItem): String {
        val platformLabel =
            if (game.sourceType == SourceType.PLAYNITE_PC) {
                game.pcSourceStore?.takeIf { it.isNotBlank() } ?: "PC Stream"
            } else {
                game.platformSlug.uppercase(Locale.US)
            }
        val status =
            when {
                game.sourceType == SourceType.PLAYNITE_PC -> "Stream"
                game.isInstalled -> "Installed"
                else -> "Cloud"
            }
        return "$platformLabel · $status"
    }

    private fun scoreCandidate(
        primary: String,
        secondary: List<String>,
        query: String,
    ): Int {
        val primaryScore = scoreText(primary, query)
        if (primaryScore > 0) return primaryScore
        val bestSecondary = secondary.maxOfOrNull { scoreText(it, query) } ?: 0
        return if (bestSecondary > 0) SCORE_SECONDARY else 0
    }

    private fun scoreText(
        rawText: String,
        query: String,
    ): Int {
        val text = rawText.lowercase(Locale.US)
        if (text.startsWith(query)) return SCORE_PREFIX
        val idx = text.indexOf(query)
        if (idx < 0) return 0
        val prev = text[idx - 1]
        return if (!prev.isLetterOrDigit()) SCORE_WORD_BOUNDARY else SCORE_SUBSTRING
    }
}

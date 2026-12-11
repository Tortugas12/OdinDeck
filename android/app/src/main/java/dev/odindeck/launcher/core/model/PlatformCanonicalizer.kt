package dev.odindeck.launcher.core.model

/**
 * Single source of truth for canonical console platform slugs, display names,
 * cross-source/multi-folder platform merging, and game deduplication.
 */
object PlatformCanonicalizer {
    private const val CANONICAL_ID_PREFIX = "canonical_"
    private const val LOCAL_PREFIX = "local_"
    private val SLUG_SEPARATOR_REGEX = Regex("""[\s_-]+""")

    private val SLUG_ALIASES: Map<String, String> =
        mapOf(
            // Nintendo
            "nes" to "nes",
            "fc" to "nes",
            "famicom" to "nes",
            "snes" to "snes",
            "sfc" to "snes",
            "superfamicom" to "snes",
            "supernintendo" to "snes",
            "n64" to "n64",
            "nintendo64" to "n64",
            "ngc" to "ngc",
            "gc" to "ngc",
            "gamecube" to "ngc",
            "nintendogamecube" to "ngc",
            "wii" to "wii",
            "nintendowii" to "wii",
            "wiiu" to "wiiu",
            "nintendowiiu" to "wiiu",
            "switch" to "switch",
            "nsw" to "switch",
            "nintendoswitch" to "switch",
            "gb" to "gb",
            "gameboy" to "gb",
            "gbc" to "gbc",
            "gameboycolor" to "gbc",
            "gba" to "gba",
            "gameboyadvance" to "gba",
            "nds" to "nds",
            "ds" to "nds",
            "nintendods" to "nds",
            "3ds" to "3ds",
            "n3ds" to "3ds",
            "nintendo3ds" to "3ds",
            // Sony
            "psx" to "psx",
            "ps1" to "psx",
            "ps" to "psx",
            "playstation" to "psx",
            "ps2" to "ps2",
            "playstation2" to "ps2",
            "ps3" to "ps3",
            "playstation3" to "ps3",
            "psp" to "psp",
            "playstationportable" to "psp",
            "psvita" to "psvita",
            "vita" to "psvita",
            "playstationvita" to "psvita",
            // Microsoft
            "xbox" to "xbox",
            "ogxbox" to "xbox",
            "xbox360" to "xbox360",
            "x360" to "xbox360",
            // Sega
            "genesis" to "genesis",
            "segagenesis" to "genesis",
            "md" to "genesis",
            "megadrive" to "genesis",
            "segacd" to "genesis",
            "32x" to "genesis",
            "sms" to "sms",
            "mastersystem" to "sms",
            "segamastersystem" to "sms",
            "gg" to "gg",
            "gamegear" to "gg",
            "segagamegear" to "gg",
            "saturn" to "saturn",
            "segasaturn" to "saturn",
            "dreamcast" to "dreamcast",
            "dc" to "dreamcast",
            "segadreamcast" to "dreamcast",
            // PC, Arcade & Retro
            "pc" to "pc",
            "localpc" to "pc",
            "steam" to "pc",
            "windows" to "pc",
            "gamenative" to "pc",
            "droiddeck" to "pc",
            "pcartemis" to "pc_streaming",
            "pcstreaming" to "pc_streaming",
            "streaming" to "pc_streaming",
            "arcade" to "arcade",
            "mame" to "arcade",
            "fbneo" to "arcade",
            "neogeo" to "arcade",
            "naomi" to "arcade",
            "atomiswave" to "arcade",
            "pce" to "pce",
            "tg16" to "pce",
            "pcengine" to "pce",
            "turbografx16" to "pce",
            "atari2600" to "atari2600",
            "atari7800" to "atari2600",
            "lynx" to "atari2600",
            "2600" to "atari2600",
        )

    val DISPLAY_NAMES: Map<String, Pair<String, String>> =
        mapOf(
            "nes" to ("Nintendo Entertainment System" to "NES"),
            "snes" to ("Super Nintendo" to "SNES"),
            "n64" to ("Nintendo 64" to "N64"),
            "ngc" to ("Nintendo GameCube" to "GC"),
            "wii" to ("Nintendo Wii" to "WII"),
            "wiiu" to ("Nintendo Wii U" to "WIIU"),
            "switch" to ("Nintendo Switch" to "NSW"),
            "gb" to ("Game Boy" to "GB"),
            "gbc" to ("Game Boy Color" to "GBC"),
            "gba" to ("Game Boy Advance" to "GBA"),
            "nds" to ("Nintendo DS" to "NDS"),
            "3ds" to ("Nintendo 3DS" to "3DS"),
            "psx" to ("PlayStation" to "PS1"),
            "ps2" to ("PlayStation 2" to "PS2"),
            "ps3" to ("PlayStation 3" to "PS3"),
            "psp" to ("PlayStation Portable" to "PSP"),
            "psvita" to ("PlayStation Vita" to "VITA"),
            "xbox" to ("Xbox" to "XBOX"),
            "xbox360" to ("Xbox 360" to "360"),
            "genesis" to ("Sega Genesis / Mega Drive" to "MD"),
            "sms" to ("Sega Master System" to "SMS"),
            "gg" to ("Sega Game Gear" to "GG"),
            "saturn" to ("Sega Saturn" to "SAT"),
            "dreamcast" to ("Sega Dreamcast" to "DC"),
            "pc" to ("Local PC" to "PC"),
            "pc_streaming" to ("PC Streaming" to "STR"),
            "arcade" to ("Arcade" to "ARC"),
            "pce" to ("PC Engine / TurboGrafx-16" to "PCE"),
            "atari2600" to ("Atari 2600" to "2600"),
        )

    val CANONICAL_SLUGS: Set<String> = DISPLAY_NAMES.keys

    fun canonicalSlug(rawSlug: String): String {
        val trimmed =
            rawSlug
                .trim()
                .lowercase()
                .removePrefix(CANONICAL_ID_PREFIX)
                .removePrefix(LOCAL_PREFIX)
        val cleaned = trimmed.replace(SLUG_SEPARATOR_REGEX, "")
        return SLUG_ALIASES[cleaned] ?: trimmed
    }

    fun canonicalPlatformId(rawSlug: String): String = "$CANONICAL_ID_PREFIX${canonicalSlug(rawSlug)}"

    fun displayNameAndAbbreviation(rawSlug: String): Pair<String, String> {
        val slug = canonicalSlug(rawSlug)
        return DISPLAY_NAMES[slug] ?: (slug.uppercase() to slug.uppercase().take(4))
    }

    fun resolveCanonicalSlugForPlatformId(
        platformId: String,
        platforms: List<PlatformItem>,
    ): String {
        if (platformId.startsWith(CANONICAL_ID_PREFIX)) {
            return canonicalSlug(platformId.removePrefix(CANONICAL_ID_PREFIX))
        }
        val matched = platforms.firstOrNull { it.id == platformId }
        if (matched != null) {
            return canonicalSlug(matched.fsSlug.ifBlank { matched.slug })
        }
        return canonicalSlug(platformId.removePrefix("romm_"))
    }

    /**
     * Merges all non-PLAYNITE_PC platforms sharing a canonical slug (e.g., `ngc` + `gc`,
     * or RomM + Local GameCube) into one unified PlatformItem with combined deduplicated counts.
     */
    fun mergePlatforms(
        platforms: List<PlatformItem>,
        games: List<GameItem>,
        favoriteSlugs: Set<String> = emptySet(),
    ): List<PlatformItem> {
        val normalizedFavorites = favoriteSlugs.map(::canonicalSlug).toSet()
        val visiblePcGames = games.filter { it.sourceType == SourceType.PLAYNITE_PC && !it.isHidden }
        val pcPlatforms =
            platforms
                .filter { it.sourceType == SourceType.PLAYNITE_PC }
                .map { platform ->
                    val romCount = if (visiblePcGames.isNotEmpty()) visiblePcGames.size else platform.romCount
                    val installedCount =
                        if (visiblePcGames.isNotEmpty()) {
                            visiblePcGames.count { it.isInstalled }
                        } else {
                            platform.installedCount
                        }
                    val pcSlug = canonicalSlug(platform.fsSlug.ifBlank { platform.slug })
                    platform.copy(
                        name = "PC Streaming",
                        abbreviation = "STR",
                        romCount = romCount,
                        installedCount = installedCount,
                        isFavorite = pcSlug in normalizedFavorites,
                    )
                }
        val consolePlatforms = platforms.filter { it.sourceType != SourceType.PLAYNITE_PC }
        val grouped = consolePlatforms.groupBy { canonicalSlug(it.fsSlug.ifBlank { it.slug }) }

        val mergedConsole =
            grouped.entries
                .map { (slug, group) ->
                    val primary =
                        group.firstOrNull { it.sourceType == SourceType.ROMM }
                            ?: group.first()
                    val (formalName, formalAbbr) =
                        DISPLAY_NAMES[slug] ?: (primary.name to primary.abbreviation)
                    val mergedGames = mergeGamesForCanonicalPlatform(slug, games)
                    val romCount =
                        if (games.isNotEmpty() || mergedGames.isNotEmpty()) {
                            mergedGames.size
                        } else {
                            group.sumOf { it.romCount }
                        }
                    val installedCount =
                        if (games.isNotEmpty() || mergedGames.isNotEmpty()) {
                            mergedGames.count { it.isInstalled }
                        } else {
                            group.sumOf { it.installedCount }
                        }
                    PlatformItem(
                        id = "$CANONICAL_ID_PREFIX$slug",
                        slug = slug,
                        fsSlug = slug,
                        name = formalName,
                        abbreviation = formalAbbr,
                        sourceType = primary.sourceType,
                        romCount = romCount,
                        installedCount = installedCount,
                        totalSizeBytes = group.sumOf { it.totalSizeBytes },
                        raPlatformId = group.firstNotNullOfOrNull { it.raPlatformId },
                        customIconPath = group.firstNotNullOfOrNull { it.customIconPath?.takeIf(String::isNotBlank) },
                        isPcHostOnline = group.any { it.isPcHostOnline },
                        isFavorite = slug in normalizedFavorites,
                    )
                }

        return (pcPlatforms + mergedConsole).sortedWith(
            compareByDescending<PlatformItem> { it.isFavorite }
                .thenBy { if (it.sourceType == SourceType.PLAYNITE_PC) 0 else 1 }
                .thenBy { it.name.lowercase() },
        )
    }

    /**
     * Collects all visible console games matching `canonicalSlug` across all sources/folders
     * and deduplicates entries sharing a normalized title, preferring installed items with a
     * localPath while preserving rich RomM metadata.
     */
    fun mergeGamesForCanonicalPlatform(
        canonicalSlug: String,
        allGames: List<GameItem>,
    ): List<GameItem> {
        val target = canonicalSlug(canonicalSlug)
        val matching =
            allGames.filter { game ->
                !game.isHidden &&
                    game.sourceType != SourceType.PLAYNITE_PC &&
                    canonicalSlug(game.platformSlug) == target
            }
        if (matching.isEmpty()) return emptyList()

        return matching
            .groupBy { game -> ParsingUtils.normalizeMatchKey(game.title).ifBlank { game.id } }
            .values
            .map { candidates -> selectAndEnrichBestGame(candidates) }
            .sortedBy { it.sortTitle.lowercase() }
    }

    private fun selectAndEnrichBestGame(candidates: List<GameItem>): GameItem {
        if (candidates.size == 1) return candidates.first()
        val best =
            candidates.maxWith(
                compareBy<GameItem>(
                    { it.isInstalled && !it.localPath.isNullOrBlank() },
                    { it.isInstalled },
                    { it.sourceType == SourceType.ROMM },
                    { !it.coverUrl.isNullOrBlank() || !it.customCoverPath.isNullOrBlank() },
                    { it.raGameId != null },
                    { it.playtimeSeconds },
                ),
            )
        val installedLocal = candidates.firstOrNull { it.isInstalled && !it.localPath.isNullOrBlank() }
        val richCover = candidates.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) }
        val richHero = candidates.firstNotNullOfOrNull { it.heroUrl?.takeIf(String::isNotBlank) }
        val customCover = candidates.firstNotNullOfOrNull { it.customCoverPath?.takeIf(String::isNotBlank) }
        val customHero = candidates.firstNotNullOfOrNull { it.customHeroPath?.takeIf(String::isNotBlank) }
        val raGameId = candidates.firstNotNullOfOrNull { it.raGameId }
        val summary = candidates.firstNotNullOfOrNull { it.summary?.takeIf(String::isNotBlank) }

        return best.copy(
            isInstalled = best.isInstalled || installedLocal != null,
            localPath = best.localPath?.takeIf(String::isNotBlank) ?: installedLocal?.localPath,
            coverUrl = best.coverUrl?.takeIf(String::isNotBlank) ?: richCover,
            heroUrl = best.heroUrl?.takeIf(String::isNotBlank) ?: richHero,
            customCoverPath = best.customCoverPath?.takeIf(String::isNotBlank) ?: customCover,
            customHeroPath = best.customHeroPath?.takeIf(String::isNotBlank) ?: customHero,
            raGameId = best.raGameId ?: raGameId,
            raEarnedCount = candidates.maxOf { it.raEarnedCount },
            raTotalCount = candidates.maxOf { it.raTotalCount },
            playtimeSeconds = candidates.maxOf { it.playtimeSeconds },
            playCount = candidates.maxOf { it.playCount },
            lastPlayedAt = candidates.mapNotNull { it.lastPlayedAt }.maxOrNull(),
            isFavorite = candidates.any { it.isFavorite },
            summary = best.summary?.takeIf(String::isNotBlank) ?: summary,
        )
    }
}

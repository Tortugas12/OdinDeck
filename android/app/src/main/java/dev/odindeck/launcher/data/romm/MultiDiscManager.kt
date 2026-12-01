package dev.odindeck.launcher.data.romm

import dev.odindeck.launcher.core.model.ParsingUtils
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Groups multi-disc sibling ROMs under one card and generates clean .m3u playlists
 * for downloaded discs so emulators (DuckStation, RetroArch, Dolphin) share one save file.
 */
@Singleton
class MultiDiscManager
    @Inject
    constructor() {
        data class GroupedRomEntry(
            val primary: RommRomDto,
            val discCount: Int,
            val groupKey: String?,
        )

        fun consolidateCatalogRoms(roms: List<RommRomDto>): List<GroupedRomEntry> {
            val grouped = LinkedHashMap<String, MutableList<RommRomDto>>()
            val singles = mutableListOf<GroupedRomEntry>()

            for (rom in roms) {
                val fileName = rom.fsName.ifBlank { rom.name }
                val info = ParsingUtils.parseMultiDiscName(fileName)
                if (info.isMultiDisc) {
                    val key = "${rom.platformId}:${ParsingUtils.normalizeMatchKey(info.baseTitle)}"
                    grouped.getOrPut(key) { mutableListOf() }.add(rom)
                } else {
                    singles.add(GroupedRomEntry(primary = rom, discCount = 1, groupKey = null))
                }
            }

            val mergedMulti =
                grouped.map { (key, entries) ->
                    val sorted =
                        entries.sortedBy {
                            ParsingUtils.parseMultiDiscName(it.fsName.ifBlank { it.name }).discNumber ?: Int.MAX_VALUE
                        }
                    GroupedRomEntry(
                        primary = sorted.first(),
                        discCount = sorted.size,
                        groupKey = key,
                    )
                }
            return singles + mergedMulti
        }

        /**
         * Writes or updates `<baseTitle>.m3u` inside [gameDir] listing all downloaded disc files
         * in ascending disc order. Returns the generated `.m3u` file if 2+ discs exist, else null.
         */
        fun generateM3uIfMultiDisc(
            gameDir: File,
            baseTitle: String,
        ): File? {
            if (!gameDir.exists() || !gameDir.isDirectory) return null
            val discFiles =
                gameDir
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile && it.extension.lowercase() in DISC_EXTENSIONS }
                    .sortedBy { ParsingUtils.parseMultiDiscName(it.name).discNumber ?: Int.MAX_VALUE }

            if (discFiles.size < 2) return null

            val safeName = baseTitle.replace(Regex("""[/\\:*?"<>|]"""), "_").trim()
            val m3uFile = File(gameDir, "$safeName.m3u")
            val content = discFiles.joinToString(separator = "\n") { it.name } + "\n"
            m3uFile.writeText(content)
            return m3uFile
        }

        companion object {
            private val DISC_EXTENSIONS = setOf("chd", "cue", "iso", "rvz", "pbp", "gdi", "cdi", "cso")
        }
    }

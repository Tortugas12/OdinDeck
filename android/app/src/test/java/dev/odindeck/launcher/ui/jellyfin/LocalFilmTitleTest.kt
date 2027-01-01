package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.jellyfin.offline.LocalMediaFolderKind
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScannerFilter
import dev.odindeck.launcher.data.jellyfin.offline.ScannedLocalEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalFilmTitleTest {
    private fun title(
        file: String,
        folder: String,
        kind: LocalMediaFolderKind = LocalMediaFolderKind.MOVIE,
    ): String {
        val entry = SafEntry(file, "content://films/$file", file, "video/mp4", sizeBytes = 1, lastModifiedMs = 0)
        return LocalVideoScannerFilter
            .mergeScannedLocalVideos(emptyList(), listOf(ScannedLocalEntry(entry, kind, folder)), emptyMap())
            .single()
            .title
    }

    @Test
    fun `a film with a generic file name is called after its folder`() {
        assertEquals("Copper Valley (2018)", title("movie.mp4", "Copper Valley (2018)"))
    }

    @Test
    fun `a telling file name is kept, and so is a loose or a TV file`() {
        assertEquals("Copper Valley 4K", title("Copper_Valley 4K.mkv", "Copper Valley (2018)"))
        assertEquals("movie", title("movie.mp4", ""))
        assertEquals("movie", title("movie.mp4", "Season 01", LocalMediaFolderKind.TV))
    }
}

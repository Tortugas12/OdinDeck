package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import android.provider.DocumentsContract
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LocalVideoScannerDepthTest {
    @Test
    fun `movies in their own folder are found, their trailers and extras are not`(
        @TempDir dir: File,
    ) {
        fun video(name: String) = SafEntry(name, "content://movies/$name", name, "video/x-matroska", 1L, 1L)

        fun folder(name: String) = SafEntry(name, "content://movies/$name", name, DocumentsContract.Document.MIME_TYPE_DIR, 0L, 1L)
        val saf =
            mockk<SafDirectoryHelper> {
                every { hasPersistedPermission(any()) } returns true
                every { resolveTreeDisplayName(any()) } returns "Movies"
                every { readChildren(any()) } returns listOf(video("Alien.mkv"), folder("Dune (2021)"))
                every { listChildren(any(), "Dune (2021)") } returns
                    listOf(video("Dune.2021.mkv"), video("Dune.2021-trailer.mkv"), video("sample.mkv"), folder("Extras"))
                every { listChildren(any(), "Extras") } returns listOf(video("Making Of.mkv"))
            }
        mockkStatic(Uri::class)
        try {
            every { Uri.parse(any()) } returns mockk()
            val found = LocalVideoScanner(saf, JellyfinOfflineStore(dir)).scanFolders("content://movies", null).videos
            assertEquals(setOf("Alien.mkv", "Dune.2021.mkv"), found.map { it.fileName }.toSet())
        } finally {
            unmockkStatic(Uri::class)
        }
    }
}

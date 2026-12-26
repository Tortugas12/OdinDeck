package dev.odindeck.launcher

import android.net.Uri
import android.provider.DocumentsContract
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.download.ROMM_DOWNLOAD_JOB_ID_MAX
import dev.odindeck.launcher.data.download.ROMM_DOWNLOAD_JOB_ID_MIN
import dev.odindeck.launcher.data.download.WAKE_LOCK_RENEWAL_INTERVAL_MS
import dev.odindeck.launcher.data.download.WAKE_LOCK_TIMEOUT_MS
import dev.odindeck.launcher.data.download.launchWakeLockRenewalJob
import dev.odindeck.launcher.data.download.rommDownloadJobIdFor
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.jellyfin.offline.JELLYFIN_DOWNLOAD_JOB_ID_MAX
import dev.odindeck.launcher.data.jellyfin.offline.JELLYFIN_DOWNLOAD_JOB_ID_MIN
import dev.odindeck.launcher.data.jellyfin.offline.JELLYFIN_WAKE_LOCK_RENEWAL_INTERVAL_MS
import dev.odindeck.launcher.data.jellyfin.offline.JELLYFIN_WAKE_LOCK_TIMEOUT_MS
import dev.odindeck.launcher.data.jellyfin.offline.jellyfinDownloadJobIdFor
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class Wave3HygieneAndIdleTest {
    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers {
            val raw = firstArg<String>()
            mockk<Uri>(relaxed = true).also { every { it.toString() } returns raw }
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
    }

    @Test
    fun `JobScheduler ID ranges for WorkManager RomM and Jellyfin are strictly disjoint`() {
        val workRange = OdinDeckApp.WORK_MANAGER_JOB_ID_MIN..OdinDeckApp.WORK_MANAGER_JOB_ID_MAX
        val rommRange = ROMM_DOWNLOAD_JOB_ID_MIN..ROMM_DOWNLOAD_JOB_ID_MAX
        val jellyfinRange = JELLYFIN_DOWNLOAD_JOB_ID_MIN..JELLYFIN_DOWNLOAD_JOB_ID_MAX

        assertTrue(workRange.last < rommRange.first, "WorkManager and RomM ranges must not overlap")
        assertTrue(rommRange.last < jellyfinRange.first, "RomM and Jellyfin ranges must not overlap")

        // Include "polygenelubricants" whose String.hashCode() == Int.MIN_VALUE.
        val sampleIds =
            listOf("polygenelubricants", "", "a", "jf_1", "romm_1") +
                List(500) { UUID.randomUUID().toString() }

        for (id in sampleIds) {
            val rommId = rommDownloadJobIdFor(id)
            val jfId = jellyfinDownloadJobIdFor(id)
            assertTrue(rommId in rommRange, "RomM jobId $rommId out of range $rommRange for $id")
            assertTrue(jfId in jellyfinRange, "Jellyfin jobId $jfId out of range $jellyfinRange for $id")
            assertTrue(rommId !in workRange, "RomM jobId $rommId overlaps WorkManager range")
            assertTrue(jfId !in workRange, "Jellyfin jobId $jfId overlaps WorkManager range")
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `WakeLock renewal loop renews periodically before timeout and stops on cancel`() =
        runTest {
            assertTrue(WAKE_LOCK_RENEWAL_INTERVAL_MS < WAKE_LOCK_TIMEOUT_MS)
            assertTrue(JELLYFIN_WAKE_LOCK_RENEWAL_INTERVAL_MS < JELLYFIN_WAKE_LOCK_TIMEOUT_MS)

            var renewals = 0
            val job =
                launchWakeLockRenewalJob(
                    scope = this,
                    intervalMs = WAKE_LOCK_RENEWAL_INTERVAL_MS,
                ) {
                    renewals += 1
                }

            advanceTimeBy(WAKE_LOCK_RENEWAL_INTERVAL_MS - 1L)
            runCurrent()
            assertEquals(0, renewals)

            advanceTimeBy(1L)
            runCurrent()
            assertEquals(1, renewals)

            advanceTimeBy(WAKE_LOCK_RENEWAL_INTERVAL_MS)
            runCurrent()
            assertEquals(2, renewals)

            job.cancel()
            advanceTimeBy(WAKE_LOCK_RENEWAL_INTERVAL_MS * 3)
            runCurrent()
            assertEquals(2, renewals)
        }

    @Test
    fun `LocalRomScanner batches matched RomM install-state updates into one transaction call`() =
        runTest {
            val safHelper = mockk<SafDirectoryHelper>()
            val emulatorRegistry = mockk<EmulatorRegistryRepository>()
            val themeRepository = mockk<ThemePackRepository>()
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)

            every { themeRepository.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://tree/roms"))
            every { emulatorRegistry.getAllSpecs() } returns emptyList()
            every { safHelper.listChildren(any()) } returns
                listOf(
                    SafEntry(
                        documentId = "doc_ps2",
                        uri = "content://tree/roms/ps2",
                        name = "ps2",
                        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                        sizeBytes = 0L,
                        lastModifiedMs = 0L,
                    ),
                )
            every { safHelper.listChildren(any(), "doc_ps2") } returns
                listOf(
                    SafEntry("doc_1", "content://tree/roms/ps2/GameOne.iso", "GameOne.iso", "application/octet-stream", 100L, 0L),
                    SafEntry("doc_2", "content://tree/roms/ps2/GameTwo.iso", "GameTwo.iso", "application/octet-stream", 200L, 0L),
                    SafEntry("doc_3", "content://tree/roms/ps2/GameThree.iso", "GameThree.iso", "application/octet-stream", 300L, 0L),
                )

            val existingRomm =
                listOf("GameOne.iso", "GameTwo.iso", "GameThree.iso").mapIndexed { idx, fileName ->
                    GameEntity(
                        id = "romm_${idx + 1}",
                        remoteId = "${idx + 1}",
                        platformId = "plat_ps2",
                        platformSlug = "ps2",
                        sourceType = SourceType.ROMM.name,
                        title = fileName.substringBeforeLast('.'),
                        sortTitle = fileName.substringBeforeLast('.'),
                        fileName = fileName,
                        isInstalled = false,
                        localPath = null,
                        updatedAt = 0L,
                    )
                }
            coEvery { gameDao.getBySourceType(SourceType.ROMM.name) } returns existingRomm
            coEvery { gameDao.getBySourceType(SourceType.LOCAL.name) } returns emptyList()
            coEvery { platformDao.getAll() } returns emptyList()

            val scanner =
                LocalRomScanner(
                    safHelper = safHelper,
                    emulatorRegistry = emulatorRegistry,
                    themeRepository = themeRepository,
                    platformDao = platformDao,
                    gameDao = gameDao,
                )

            val result = scanner.scanBaseRomFolder()
            assertTrue(result.isSuccess)
            assertEquals(3, result.getOrThrow().matchedRommGames)

            coVerify(exactly = 1) {
                gameDao.updateInstallStatesBatch(
                    match { updates ->
                        updates.size == 3 &&
                            updates["romm_1"] == "content://tree/roms/ps2/GameOne.iso" &&
                            updates["romm_2"] == "content://tree/roms/ps2/GameTwo.iso" &&
                            updates["romm_3"] == "content://tree/roms/ps2/GameThree.iso"
                    },
                    any(),
                )
            }
            coVerify(exactly = 0) {
                gameDao.updateInstallState(any(), any(), any(), any())
            }
        }
}

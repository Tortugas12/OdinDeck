package dev.odindeck.launcher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import dev.odindeck.launcher.core.display.COMPANION_APP_LAUNCH_FLAGS
import dev.odindeck.launcher.core.display.COMPANION_LAUNCH_RESUME_GRACE_MS
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayInventorySnapshot
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.applyDisconnectedCompanionState
import dev.odindeck.launcher.core.display.resolveDimmedAfterBlackoutToggle
import dev.odindeck.launcher.core.display.shouldClearActiveCompanionAppOnResume
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.MAX_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.MIN_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.clampMaxConcurrentRommDownloads
import dev.odindeck.launcher.data.download.isRommTaskRunnableStatus
import dev.odindeck.launcher.data.download.selectRommTasksToStart
import dev.odindeck.launcher.data.emulator.EmulatorSpec
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.emulator.RomArgType
import dev.odindeck.launcher.data.emulator.selectBestInstalledEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.companion.resolveCleanCompanionWindowAppearance
import dev.odindeck.launcher.ui.companion.resolveCompanionContentAlpha
import dev.odindeck.launcher.ui.downloads.DeviceDownloadItem
import dev.odindeck.launcher.ui.downloads.mergeDeviceDownloads
import dev.odindeck.launcher.ui.downloads.resolveFocusTransferKeyOnCompletion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev98CompanionAndDownloadsFixTest {
    private fun rommTask(
        id: String,
        status: DownloadStatus,
        createdAt: Long,
    ): DownloadTaskEntity =
        DownloadTaskEntity(
            taskId = id,
            gameId = "game-$id",
            romId = createdAt,
            gameTitle = "Game $id",
            platformSlug = "ps2",
            fileName = "$id.chd",
            downloadUrl = "https://example.invalid/$id.chd",
            targetPath = "/tmp/$id.chd",
            partFilePath = "/tmp/$id.chd.part",
            bytesDownloaded = 0L,
            totalBytes = 1000L,
            status = status.name,
            extractArchive = false,
            createdAt = createdAt,
            updatedAt = createdAt,
        )

    @Test
    fun `companion window appearance clears dim behind, resets brightness and color mode`() {
        val appearance = resolveCleanCompanionWindowAppearance()
        assertTrue(appearance.clearDimBehindFlag)
        assertEquals(0f, appearance.dimAmount)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, appearance.screenBrightness)
        assertEquals(ActivityInfo.COLOR_MODE_DEFAULT, appearance.colorMode)
        assertEquals(1f, appearance.decorAlpha)
    }

    @Test
    fun `companion dim resets on blackout wake and disconnect and scopes alpha away from blackout`() {
        assertFalse(resolveDimmedAfterBlackoutToggle(currentDimmed = true, nextBlackout = false))
        assertTrue(resolveDimmedAfterBlackoutToggle(currentDimmed = true, nextBlackout = true))
        assertFalse(resolveDimmedAfterBlackoutToggle(currentDimmed = false, nextBlackout = true))

        assertEquals(0.45f, resolveCompanionContentAlpha(CompanionMode.BROWSING, isDimmed = true))
        assertEquals(0.45f, resolveCompanionContentAlpha(CompanionMode.IN_GAME, isDimmed = true))
        assertEquals(1f, resolveCompanionContentAlpha(CompanionMode.BLACKOUT, isDimmed = true))
        assertEquals(1f, resolveCompanionContentAlpha(CompanionMode.DISCONNECTED, isDimmed = true))
        assertEquals(1f, resolveCompanionContentAlpha(CompanionMode.BROWSING, isDimmed = false))

        val bus = CompanionSessionBus()
        bus.updateState { it.copy(mode = CompanionMode.BROWSING, isDimmed = true, activeCompanionDisplayId = 1) }
        applyDisconnectedCompanionState(
            sessionBus = bus,
            inventory =
                DisplayInventorySnapshot(
                    displays = emptyList(),
                    selectedCompanion = null,
                    selectedExternal = null,
                    externalKind = ExternalDisplayKind.NONE,
                ),
            prefs = LauncherPreferences(),
            cachedElevatedReady = false,
        )
        assertEquals(CompanionMode.DISCONNECTED, bus.state.value.mode)
        assertFalse(bus.state.value.isDimmed)
    }

    @Test
    fun `companion app launch flags set task reset and guard resume grace window`() {
        assertTrue((COMPANION_APP_LAUNCH_FLAGS and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((COMPANION_APP_LAUNCH_FLAGS and Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) != 0)

        assertFalse(shouldClearActiveCompanionAppOnResume(elapsedSinceLaunchMs = 0L))
        assertFalse(
            shouldClearActiveCompanionAppOnResume(elapsedSinceLaunchMs = COMPANION_LAUNCH_RESUME_GRACE_MS - 1L),
        )
        assertTrue(shouldClearActiveCompanionAppOnResume(elapsedSinceLaunchMs = COMPANION_LAUNCH_RESUME_GRACE_MS))
        assertTrue(shouldClearActiveCompanionAppOnResume(elapsedSinceLaunchMs = COMPANION_LAUNCH_RESUME_GRACE_MS + 500L))
        assertTrue(shouldClearActiveCompanionAppOnResume(elapsedSinceLaunchMs = -1L))
    }

    @Test
    fun `romm queue enforces max concurrent cap and auto-starts next queued in FIFO order`() {
        assertEquals(1, DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS)
        assertEquals(2, MAX_MAX_CONCURRENT_ROMM_DOWNLOADS)
        assertEquals(MIN_MAX_CONCURRENT_ROMM_DOWNLOADS, clampMaxConcurrentRommDownloads(0))
        assertEquals(MIN_MAX_CONCURRENT_ROMM_DOWNLOADS, clampMaxConcurrentRommDownloads(-3))
        assertEquals(2, clampMaxConcurrentRommDownloads(2))
        assertEquals(MAX_MAX_CONCURRENT_ROMM_DOWNLOADS, clampMaxConcurrentRommDownloads(3))
        assertEquals(MAX_MAX_CONCURRENT_ROMM_DOWNLOADS, clampMaxConcurrentRommDownloads(99))

        assertTrue(isRommTaskRunnableStatus(DownloadStatus.QUEUED.name))
        assertTrue(isRommTaskRunnableStatus(DownloadStatus.DOWNLOADING.name))
        assertFalse(isRommTaskRunnableStatus(DownloadStatus.PAUSED.name))
        assertFalse(isRommTaskRunnableStatus(DownloadStatus.COMPLETED.name))
        assertFalse(isRommTaskRunnableStatus(DownloadStatus.FAILED.name))

        val initialQueue =
            listOf(
                rommTask("a", DownloadStatus.QUEUED, 10L),
                rommTask("b", DownloadStatus.QUEUED, 20L),
                rommTask("c", DownloadStatus.QUEUED, 30L),
                rommTask("d", DownloadStatus.QUEUED, 40L),
            )
        val firstBatch = selectRommTasksToStart(initialQueue, maxConcurrent = 1)
        assertEquals(listOf("a"), firstBatch.map { it.taskId })

        val whileOneActive =
            listOf(
                rommTask("a", DownloadStatus.DOWNLOADING, 10L),
                rommTask("b", DownloadStatus.QUEUED, 20L),
                rommTask("c", DownloadStatus.QUEUED, 30L),
            )
        assertTrue(selectRommTasksToStart(whileOneActive, maxConcurrent = 1, activeTaskIds = setOf("a")).isEmpty())

        // Raising cap live to 2 immediately starts task b
        assertEquals(
            listOf("b"),
            selectRommTasksToStart(whileOneActive, maxConcurrent = 2, activeTaskIds = setOf("a")).map { it.taskId },
        )

        // Pausing / completing / failing / cancelling task a frees a slot for task c
        for (terminalStatus in listOf(
            DownloadStatus.COMPLETED,
            DownloadStatus.FAILED,
            DownloadStatus.CANCELLED,
            DownloadStatus.PAUSED,
        )) {
            val updated =
                listOf(
                    rommTask("a", terminalStatus, 10L),
                    rommTask("b", DownloadStatus.DOWNLOADING, 20L),
                    rommTask("c", DownloadStatus.QUEUED, 30L),
                    rommTask("d", DownloadStatus.QUEUED, 40L),
                )
            assertEquals(
                listOf("c"),
                selectRommTasksToStart(updated, maxConcurrent = 2, activeTaskIds = setOf("b")).map { it.taskId },
            )
        }
    }

    @Test
    fun `downloads screen transfers focus to neighbor unfinished row on completion`() {
        val before =
            mergeDeviceDownloads(
                rommTasks =
                    listOf(
                        rommTask("a", DownloadStatus.DOWNLOADING, 10L),
                        rommTask("b", DownloadStatus.QUEUED, 20L),
                        rommTask("c", DownloadStatus.COMPLETED, 5L),
                    ),
                liveProgress = emptyMap(),
                jellyfinDownloads = emptyList(),
            )
        val after =
            mergeDeviceDownloads(
                rommTasks =
                    listOf(
                        rommTask("a", DownloadStatus.COMPLETED, 10L),
                        rommTask("b", DownloadStatus.QUEUED, 20L),
                        rommTask("c", DownloadStatus.COMPLETED, 5L),
                    ),
                liveProgress = emptyMap(),
                jellyfinDownloads = emptyList(),
            )
        // Focused row "a" finished and sank to bottom; focus should transfer to unfinished "b"
        assertEquals("romm:b", resolveFocusTransferKeyOnCompletion(before, after, focusedKey = "romm:a"))
        // If focus was already on "b", no transfer needed
        assertNull(resolveFocusTransferKeyOnCompletion(before, after, focusedKey = "romm:b"))
        // If last unfinished row finishes, fall back to top completed row instead of jumping down to it
        val onlyCompletedAfter =
            mergeDeviceDownloads(
                rommTasks =
                    listOf(
                        rommTask("a", DownloadStatus.COMPLETED, 10L),
                        rommTask("c", DownloadStatus.COMPLETED, 5L),
                    ),
                liveProgress = emptyMap(),
                jellyfinDownloads = emptyList(),
            )
        val singleUnfinishedBefore =
            mergeDeviceDownloads(
                rommTasks =
                    listOf(
                        rommTask("a", DownloadStatus.DOWNLOADING, 10L),
                        rommTask("c", DownloadStatus.COMPLETED, 5L),
                    ),
                liveProgress = emptyMap(),
                jellyfinDownloads = emptyList(),
            )
        assertEquals(
            "romm:c",
            resolveFocusTransferKeyOnCompletion(singleUnfinishedBefore, onlyCompletedAfter, focusedKey = "romm:a"),
        )
        // Confirm merged list keeps unfinished first and completed at bottom
        assertTrue(after.first() is DeviceDownloadItem.Romm && after.first().key == "romm:b")
        assertTrue(after.last().key == "romm:a")
    }

    @Test
    fun `ds auto-select prefers installed WatermelonDS over RetroArch without DS core`() {
        val melonDs =
            ResolvedEmulator(
                spec =
                    EmulatorSpec(
                        id = "melonds",
                        displayName = "melonDS",
                        platformSlugs = listOf("nds", "ds"),
                        packageNames = listOf("me.magnum.melonds"),
                        romArgType = RomArgType.EXTRA_URI,
                    ),
                installedPackage = null,
            )
        val retroArch =
            ResolvedEmulator(
                spec =
                    EmulatorSpec(
                        id = "retroarch",
                        displayName = "RetroArch",
                        platformSlugs = listOf("nds", "ds"),
                        packageNames = listOf("com.retroarch.aarch64"),
                        romArgType = RomArgType.RETROARCH,
                        defaultCores = mapOf("nds" to "melondsds"),
                    ),
                installedPackage = "com.retroarch.aarch64",
            )
        val watermelonDs =
            ResolvedEmulator(
                spec =
                    EmulatorSpec(
                        id = "watermelonds",
                        displayName = "WatermelonDS / melonDualDS (DS)",
                        platformSlugs = listOf("nds", "ds"),
                        packageNames = listOf("me.magnum.melondualds"),
                        romArgType = RomArgType.DATA_URI,
                    ),
                installedPackage = "me.magnum.melondualds",
            )

        // Even with RetroArch listed BEFORE WatermelonDS in emulators.json, WatermelonDS wins
        val picked =
            selectBestInstalledEmulator(
                candidates = listOf(melonDs, retroArch, watermelonDs),
                platformSlug = "nds",
                retroArchCoreInstalled = { _, _ -> false },
            )
        assertEquals("watermelonds", picked?.spec?.id)

        // Even if RetroArch DOES have the core installed, standalone WatermelonDS still wins
        val pickedWithCore =
            selectBestInstalledEmulator(
                candidates = listOf(melonDs, retroArch, watermelonDs),
                platformSlug = "nds",
                retroArchCoreInstalled = { _, _ -> true },
            )
        assertEquals("watermelonds", pickedWithCore?.spec?.id)

        // If NO standalone DS emulator is installed, RetroArch is still used as fallback
        val fallback =
            selectBestInstalledEmulator(
                candidates = listOf(melonDs, retroArch),
                platformSlug = "nds",
                retroArchCoreInstalled = { _, core -> core == "melondsds" },
            )
        assertEquals("retroarch", fallback?.spec?.id)
    }

    @Test
    fun `rescheduled backoff task is skipped without stalling other queued downloads`() {
        val queue =
            listOf(
                rommTask("a", DownloadStatus.QUEUED, 10L),
                rommTask("b", DownloadStatus.DOWNLOADING, 20L),
                rommTask("c", DownloadStatus.QUEUED, 30L),
                rommTask("d", DownloadStatus.QUEUED, 40L),
            )
        // Task "a" was stopped/rescheduled for JobScheduler backoff:
        // it must NOT be immediately re-scheduled by pumpQueue(), and must NOT stall "c".
        val next =
            selectRommTasksToStart(
                tasks = queue,
                maxConcurrent = 2,
                activeTaskIds = setOf("b"),
                backoffTaskIds = setOf("a"),
            )
        assertEquals(listOf("c"), next.map { it.taskId })
    }
}

package dev.odindeck.launcher

import android.content.Context
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.FeedFetchResult
import dev.odindeck.launcher.data.drivers.GpuDriverFeedRepository
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence
import dev.odindeck.launcher.data.drivers.GpuHardwareDetector
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.GpuDriverViewModel
import dev.odindeck.launcher.ui.components.shouldShowQuickConsoleMediaStrip
import dev.odindeck.launcher.ui.settings.EmulatorConsoleCategory
import dev.odindeck.launcher.ui.settings.groupEmulatorsByConsole
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Rev42QuickConsoleAndSettingsUiTest {
    private val testDispatcher = StandardTestDispatcher()
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `groupEmulatorsByConsole groups all 33 bundled emulators in deterministic order and counts installed`() {
        val assetFile =
            File("src/main/assets/emulators.json").takeIf { it.exists() }
                ?: File("android/app/src/main/assets/emulators.json")
        val specs = EmulatorRegistryRepository.parseSpecs(assetFile.readText(), json)
        val installedIds = setOf("eden", "watermelonds", "dolphin")
        val resolved =
            specs.map { spec ->
                ResolvedEmulator(
                    spec = spec,
                    installedPackage = if (spec.id in installedIds) spec.packageNames.first() else null,
                )
            }

        val groups = groupEmulatorsByConsole(resolved)
        assertEquals(
            listOf(
                EmulatorConsoleCategory.SWITCH,
                EmulatorConsoleCategory.DUAL_SCREEN_NINTENDO,
                EmulatorConsoleCategory.NINTENDO_HOME,
                EmulatorConsoleCategory.PLAYSTATION,
                EmulatorConsoleCategory.SEGA,
                EmulatorConsoleCategory.XBOX,
                EmulatorConsoleCategory.PC,
                EmulatorConsoleCategory.MULTI_SYSTEM,
            ),
            groups.map { it.category },
        )
        assertEquals(33, groups.sumOf { it.emulators.size })

        val switchGroup = groups.first { it.category == EmulatorConsoleCategory.SWITCH }
        assertEquals(1, switchGroup.installedCount)
        assertTrue(switchGroup.emulators.any { it.spec.id == "kenjinx" })

        val dualScreenGroup = groups.first { it.category == EmulatorConsoleCategory.DUAL_SCREEN_NINTENDO }
        assertEquals(1, dualScreenGroup.installedCount)
        assertTrue(dualScreenGroup.emulators.any { it.spec.id == "watermelonds" })
        assertTrue(dualScreenGroup.emulators.any { it.spec.id == "seedlessds" })

        val multiGroup = groups.first { it.category == EmulatorConsoleCategory.MULTI_SYSTEM }
        assertEquals(listOf("retroarch"), multiGroup.emulators.map { it.spec.id })

        assertTrue(groupEmulatorsByConsole(emptyList()).isEmpty())
    }

    @Test
    fun `shouldShowQuickConsoleMediaStrip shows ungranted and idle when enabled and hides when disabled`() {
        val ungranted = MediaSessionSnapshot(hasNotificationAccess = false)
        val idle = MediaSessionSnapshot(hasNotificationAccess = true, activeSession = null)
        val active =
            MediaSessionSnapshot(
                hasNotificationAccess = true,
                activeSession = MediaTrackSession("com.spotify.music", "Spotify", "Track", "Artist", "Album", isPlaying = true),
            )

        assertTrue(shouldShowQuickConsoleMediaStrip(ungranted, enabled = true))
        assertTrue(shouldShowQuickConsoleMediaStrip(idle, enabled = true))
        assertTrue(shouldShowQuickConsoleMediaStrip(active, enabled = true))

        assertFalse(shouldShowQuickConsoleMediaStrip(ungranted, enabled = false))
        assertFalse(shouldShowQuickConsoleMediaStrip(idle, enabled = false))
        assertFalse(shouldShowQuickConsoleMediaStrip(active, enabled = false))
    }

    @Test
    fun `GpuDriverViewModel updates cadence and executes downloadOnly transition`(
        @TempDir tempDir: File,
    ) = runTest(testDispatcher) {
        val context = mockk<Context>(relaxed = true)
        every { context.cacheDir } returns tempDir

        val hardwareDetector = mockk<GpuHardwareDetector>()
        every { hardwareDetector.detect() } returns GpuHardwareInfo(renderer = "Adreno (TM) 830")

        val release =
            GpuDriverRelease(
                id = "k11mch1:v26:turnip_a8xx.zip",
                feedId = "k11mch1",
                feedRepo = "K11MCH1/AdrenoToolsDrivers",
                tagName = "v26",
                title = "Turnip v26",
                assetName = "turnip_a8xx.zip",
                downloadUrl = "https://example.test/turnip_a8xx.zip",
                sizeBytes = 1024L,
                publishedAt = "2026-12-10T00:00:00Z",
            )
        val downloadedZip = File(tempDir, "turnip_a8xx.zip").apply { writeText("zip") }

        val feedRepo = mockk<GpuDriverFeedRepository>()
        coEvery { feedRepo.getFeeds() } returns emptyList()
        coEvery { feedRepo.fetchAllReleases(any(), any()) } returns FeedFetchResult(listOf(release))
        coEvery { feedRepo.downloadDriverZip(release, any()) } returns Result.success(downloadedZip)

        val savedRecord =
            GpuDriverInstallRecord(
                releaseId = release.id,
                feedId = release.feedId,
                assetName = release.assetName,
                tagName = release.tagName,
                targetEmulatorPackage = GpuDriverInstaller.SAF_TARGET_PACKAGE,
                installedPath = downloadedZip.absolutePath,
            )
        val installer = mockk<GpuDriverInstaller>()
        coEvery { installer.getInstallHistory() } returnsMany listOf(emptyList(), listOf(savedRecord))
        every { installer.detectInstalledTargets() } returns emptyList()
        every { installer.hasPrivilegedAccess() } returns true
        coEvery { installer.downloadToDriversFolder(release, downloadedZip) } returns
            DriverInstallResult.DownloadedToFolder("turnip_a8xx.zip", null, emptyList())

        val prefsState = MutableStateFlow(LauncherPreferences(gpuDriverUpdateCadence = "DAILY"))
        val prefsRepo = mockk<ThemePackRepository>()
        every { prefsRepo.observePreferences() } returns prefsState
        coEvery { prefsRepo.updatePreferences(any()) } coAnswers {
            val transform = firstArg<(LauncherPreferences) -> LauncherPreferences>()
            prefsState.value = transform(prefsState.value)
        }

        val vm = GpuDriverViewModel(context, hardwareDetector, feedRepo, installer, prefsRepo, testDispatcher)
        advanceUntilIdle()
        assertEquals(GpuDriverUpdateCadence.DAILY, vm.uiState.value.updateCadence)

        vm.setUpdateCadence(GpuDriverUpdateCadence.WEEKLY)
        advanceUntilIdle()
        assertEquals(GpuDriverUpdateCadence.WEEKLY, vm.uiState.value.updateCadence)
        assertEquals("WEEKLY", prefsState.value.gpuDriverUpdateCadence)

        vm.downloadOnly(release)
        advanceUntilIdle()
        assertEquals("Saved turnip_a8xx.zip to Drivers folder", vm.uiState.value.statusMessage)
        val history = vm.uiState.value.installHistory
        assertEquals(1, history.size)
        assertEquals(GpuDriverInstaller.SAF_TARGET_PACKAGE, history.first().targetEmulatorPackage)
    }
}

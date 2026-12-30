package dev.odindeck.launcher

import androidx.lifecycle.ViewModelStore
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionRuntime
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SaveAccessTier
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.CollectionDao
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.download.RomDownloadEngine
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.pc.PcInputDispatcher
import dev.odindeck.launcher.data.pc.PcStreamingFacade
import dev.odindeck.launcher.data.pc.UsbAnywhereClient
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.session.PlaySessionTracker
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.LauncherViewModel
import dev.odindeck.launcher.ui.SettingsViewModel
import dev.odindeck.launcher.ui.triggerUsbAnywhereUndoIfNeeded
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev71ViewModelDispatcherInjectionTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `LauncherViewModel routes IO coroutines and extension helpers through injected dispatchers`() =
        runTest(testDispatcher) {
            val platformDao = mockk<PlatformDao>(relaxed = true) { every { observeAll() } returns emptyFlow() }
            val gameDao =
                mockk<GameDao>(relaxed = true) {
                    every { observeAllVisible() } returns emptyFlow()
                    every { observeRecent(any()) } returns emptyFlow()
                    every { observeFavorites() } returns emptyFlow()
                }
            val downloadTaskDao = mockk<DownloadTaskDao>(relaxed = true) { every { observeAll() } returns emptyFlow() }
            val collectionDao =
                mockk<CollectionDao>(relaxed = true) {
                    every { observeCollections() } returns emptyFlow()
                    every { observeAllMemberships() } returns emptyFlow()
                }
            val db =
                mockk<OdinDeckDatabase> {
                    every { platformDao() } returns platformDao
                    every { gameDao() } returns gameDao
                    every { downloadTaskDao() } returns downloadTaskDao
                    every { collectionDao() } returns collectionDao
                    every { serverConfigDao() } returns mockk<ServerConfigDao>(relaxed = true)
                }
            val downloadEngine =
                mockk<RomDownloadEngine>(relaxed = true) {
                    every { liveProgress } returns MutableStateFlow(emptyMap())
                    every { telemetry } returns MutableStateFlow(DownloadTelemetrySnapshot())
                }
            val saveSyncEngine =
                mockk<SaveSyncEngine>(relaxed = true) {
                    every { activeConflict } returns MutableStateFlow(null)
                }
            val themeRepository =
                mockk<ThemePackRepository>(relaxed = true) {
                    every { observePreferences() } returns flowOf(LauncherPreferences())
                }
            val usbAnywhereClient = mockk<UsbAnywhereClient>(relaxed = true)
            val sessionBus =
                mockk<CompanionSessionBus>(relaxed = true) {
                    every { commands } returns MutableSharedFlow<CompanionCommand>()
                }
            val pcInputDispatcher = mockk<PcInputDispatcher>(relaxed = true)
            val companionRuntime =
                mockk<CompanionRuntime>(relaxed = true) {
                    every { this@mockk.sessionBus } returns sessionBus
                    every { this@mockk.pcInputDispatcher } returns pcInputDispatcher
                }

            val vm =
                LauncherViewModel(
                    db = db,
                    rommSyncRepository = mockk<RommSyncRepository>(relaxed = true),
                    localRomScanner = mockk<LocalRomScanner>(relaxed = true),
                    launchCoordinator = mockk<GameLaunchCoordinator>(relaxed = true),
                    playSessionTracker = mockk<PlaySessionTracker>(relaxed = true),
                    downloadEngine = downloadEngine,
                    saveSyncEngine = saveSyncEngine,
                    diskSpaceGuard = mockk<DiskSpaceGuard>(relaxed = true),
                    raRepository = mockk<RetroAchievementsRepository>(relaxed = true),
                    scraperRepository = mockk<ArtworkScraperRepository>(relaxed = true),
                    themeRepository = themeRepository,
                    usbAnywhereClient = usbAnywhereClient,
                    companionRuntime = companionRuntime,
                    ioDispatcher = testDispatcher,
                    defaultDispatcher = testDispatcher,
                )

            assertSame(testDispatcher, vm.ioDispatcher)
            assertSame(testDispatcher, vm.defaultDispatcher)

            vm.setCompletionStatus("game-42", CompletionStatus.BEATEN)
            vm.triggerUsbAnywhereUndoIfNeeded()

            // Before advancing the StandardTestDispatcher, no IO work has executed on Dispatchers.IO.
            coVerify(exactly = 0) { gameDao.setCompletionStatus(any(), any()) }
            coVerify(exactly = 0) { usbAnywhereClient.triggerHandoffUndoIfEnabled() }

            advanceUntilIdle()

            coVerify(exactly = 1) { pcInputDispatcher.syncConfiguredState(sessionBus) }
            coVerify(exactly = 1) { gameDao.setCompletionStatus("game-42", CompletionStatus.BEATEN.name) }
            coVerify(exactly = 1) { usbAnywhereClient.triggerHandoffUndoIfEnabled() }
            assertEquals("Status updated: ${CompletionStatus.BEATEN.label}", vm.statusBanner.value?.message)
        }

    @Test
    fun `SettingsViewModel routes init collectors and actions through injected ioDispatcher`() =
        runTest(testDispatcher) {
            val serverConfigDao =
                mockk<ServerConfigDao>(relaxed = true) {
                    every { observeByKey(any()) } returns emptyFlow()
                }
            val rommAuthManager = mockk<RommAuthManager>(relaxed = true)
            val storageRouter =
                mockk<SaveStorageRouter>(relaxed = true) {
                    every { diagnostics(any(), any()) } returns
                        SaveStorageDiagnostics(
                            directStorageAvailable = true,
                            rootGranted = false,
                            shizukuAvailable = false,
                            activeLockedTier = SaveAccessTier.LOCKED_UNAVAILABLE,
                        )
                }
            val emulatorRegistry =
                mockk<EmulatorRegistryRepository>(relaxed = true) {
                    coEvery { detectInstalledEmulators() } returns emptyList()
                }
            val appsRepository =
                mockk<InstalledAppsRepository>(relaxed = true) {
                    every { observePinnedPackages() } returns flowOf(emptySet())
                    every { observeHiddenPackages() } returns flowOf(emptySet())
                    every { observeCategoryOverrides() } returns flowOf(emptyMap())
                    coEvery { loadLaunchableApps(any(), any(), any()) } returns listOf(InstalledAppItem("app", "App", icon = null))
                }
            val themeRepository =
                mockk<ThemePackRepository>(relaxed = true) {
                    every { observePreferences() } returns flowOf(LauncherPreferences())
                    every { builtinDark } returns mockk<ThemePack>(relaxed = true)
                    coEvery { scanExternalThemePacks(any()) } returns emptyList()
                }
            val tailscaleManager =
                mockk<TailscaleManager>(relaxed = true) {
                    every { observeStatus() } returns emptyFlow()
                    every { currentStatus() } returns mockk<TailscaleStatus>(relaxed = true)
                }

            val vm =
                SettingsViewModel(
                    serverConfigDao = serverConfigDao,
                    secretStore = mockk<SecretStore>(relaxed = true),
                    rommAuthManager = rommAuthManager,
                    rommSyncRepository = mockk<RommSyncRepository>(relaxed = true),
                    storageRouter = storageRouter,
                    raRepository = mockk<RetroAchievementsRepository>(relaxed = true),
                    pcStreaming = mockk<PcStreamingFacade>(relaxed = true),
                    emulatorRegistry = emulatorRegistry,
                    scraperRepository = mockk<ArtworkScraperRepository>(relaxed = true),
                    appsRepository = appsRepository,
                    themeRepository = themeRepository,
                    tailscaleManager = tailscaleManager,
                    usbAnywhereClient = mockk<UsbAnywhereClient>(relaxed = true),
                    ioDispatcher = testDispatcher,
                )

            vm.disconnectRomm()

            // Before advancing the StandardTestDispatcher, neither init collectors nor actions run on Dispatchers.IO.
            coVerify(exactly = 0) { emulatorRegistry.detectInstalledEmulators() }
            coVerify(exactly = 0) { rommAuthManager.disconnect() }

            advanceUntilIdle()

            coVerify(exactly = 1) { emulatorRegistry.detectInstalledEmulators() }
            coVerify(exactly = 1) { rommAuthManager.disconnect() }
            assertEquals("Disconnected from RomM server.", vm.statusBanner.value?.message)

            // A closed screen lets go of the app icons, because Android may keep the screen itself in memory.
            assertEquals(1, vm.installedApps.value.size)
            ViewModelStore().apply { put("settings", vm) }.clear()
            assertEquals(emptyList<InstalledAppItem>(), vm.installedApps.value)
        }
}

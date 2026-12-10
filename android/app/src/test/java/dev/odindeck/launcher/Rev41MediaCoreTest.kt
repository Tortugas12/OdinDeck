package dev.odindeck.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaSessionManager
import dev.odindeck.launcher.core.display.CompanionAppLauncher
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaControllerCandidate
import dev.odindeck.launcher.core.media.VolumeRoute
import dev.odindeck.launcher.core.media.computeVolumeStep
import dev.odindeck.launcher.core.media.resolvePinnedMediaApps
import dev.odindeck.launcher.core.media.resolvePinnedMediaPackages
import dev.odindeck.launcher.core.media.resolveVolumeRoute
import dev.odindeck.launcher.core.media.selectActiveMediaSessions
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev41MediaCoreTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selectActiveMediaSessions excludes active emulator and self package`() {
        val candidates =
            listOf(
                MediaControllerCandidate("dev.odindeck.launcher.debug", isPlaying = true),
                MediaControllerCandidate("dev.eden.eden_emulator", isPlaying = true),
                MediaControllerCandidate("com.spotify.music", isPlaying = false),
            )
        val (active, ordered) =
            selectActiveMediaSessions(
                candidates = candidates,
                excludedEmulatorPackage = "dev.eden.eden_emulator",
                selfPackageName = "dev.odindeck.launcher.debug",
            )
        assertEquals("com.spotify.music", active?.packageName)
        assertEquals(listOf("com.spotify.music"), ordered.map { it.packageName })
    }

    @Test
    fun `selectActiveMediaSessions prefers playing session and preserves user selection`() {
        val candidates =
            listOf(
                MediaControllerCandidate("com.google.android.apps.youtube.music", isPlaying = false),
                MediaControllerCandidate("com.spotify.music", isPlaying = true),
            )
        val (defaultActive, ordered) =
            selectActiveMediaSessions(
                candidates = candidates,
                excludedEmulatorPackage = null,
                preferredPackageName = null,
            )
        assertEquals("com.spotify.music", defaultActive?.packageName)
        assertEquals(
            listOf("com.spotify.music", "com.google.android.apps.youtube.music"),
            ordered.map { it.packageName },
        )

        val (switchedActive, _) =
            selectActiveMediaSessions(
                candidates = candidates,
                excludedEmulatorPackage = null,
                preferredPackageName = "com.google.android.apps.youtube.music",
            )
        assertEquals("com.google.android.apps.youtube.music", switchedActive?.packageName)
    }

    @Test
    fun `resolvePinnedMediaPackages distinguishes null auto-detect from explicit empty removal`() {
        val installed = setOf("com.spotify.music", "tv.plex.labs.plexamp", "com.example.other")
        val autoDetected = resolvePinnedMediaPackages(storedPackages = null, installedPackages = installed)
        assertEquals(listOf("com.spotify.music", "tv.plex.labs.plexamp"), autoDetected)

        val explicitlyCleared = resolvePinnedMediaPackages(storedPackages = emptyList(), installedPackages = installed)
        assertEquals(emptyList<String>(), explicitlyCleared)

        val customApps =
            resolvePinnedMediaApps(
                storedPackages = listOf("tv.plex.labs.plexamp", "com.not.installed"),
                installedLabels = mapOf("com.spotify.music" to "Spotify", "tv.plex.labs.plexamp" to "Plexamp"),
            )
        assertEquals(listOf("tv.plex.labs.plexamp"), customApps.map { it.packageName })
        assertEquals(listOf("Plexamp"), customApps.map { it.label })
    }

    @Test
    fun `resolveVolumeRoute and computeVolumeStep route remote vs local streams`() {
        assertEquals(VolumeRoute.LOCAL_STREAM_MUSIC, resolveVolumeRoute(isRemotePlayback = false))
        assertEquals(VolumeRoute.REMOTE_MEDIA_CONTROLLER, resolveVolumeRoute(isRemotePlayback = true))
        assertEquals(0, computeVolumeStep(fraction = -0.2f, maxVolume = 15))
        assertEquals(8, computeVolumeStep(fraction = 0.5f, maxVolume = 15))
        assertEquals(15, computeVolumeStep(fraction = 1.4f, maxVolume = 15))
    }

    @Test
    fun `playOrResumeHeadless dispatches media key and surfaces fallback app after 1500ms when idle`() =
        runTest {
            val testDispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(testDispatcher)

            val audioManager = mockk<AudioManager>(relaxed = true)
            val sessionManager = mockk<MediaSessionManager>(relaxed = true)
            val pm = mockk<PackageManager>(relaxed = true)
            val spotifyInfo = mockk<ApplicationInfo>(relaxed = true)
            every { pm.getApplicationInfo("com.spotify.music", 0) } returns spotifyInfo
            every { pm.getApplicationLabel(spotifyInfo) } returns "Spotify"
            every { pm.getApplicationInfo(neq("com.spotify.music"), 0) } throws PackageManager.NameNotFoundException()

            val context = mockk<Context>(relaxed = true)
            every { context.packageName } returns "dev.odindeck.launcher.debug"
            every { context.packageManager } returns pm
            every { context.getSystemService(AudioManager::class.java) } returns audioManager
            every { context.getSystemService(MediaSessionManager::class.java) } returns sessionManager

            val prefsFlow = MutableStateFlow(LauncherPreferences())
            val themePackRepository = mockk<ThemePackRepository>(relaxed = true)
            every { themePackRepository.observePreferences() } returns prefsFlow

            val busState = MutableStateFlow(CompanionDisplayState())
            val sessionBus = mockk<CompanionSessionBus>(relaxed = true)
            every { sessionBus.state } returns busState

            val appLauncher = mockk<CompanionAppLauncher>(relaxed = true)
            val controller = CompanionMediaController(context, themePackRepository, sessionBus, appLauncher)
            runCurrent()

            assertNull(controller.state.value.headlessFallbackApp)
            controller.playOrResumeHeadless()
            runCurrent()

            verify(exactly = 2) { audioManager.dispatchMediaKeyEvent(any()) }
            assertNull(controller.state.value.headlessFallbackApp)

            advanceTimeBy(1_600L)
            runCurrent()
            val fallback = controller.state.value.headlessFallbackApp
            assertEquals("com.spotify.music", fallback?.packageName)

            advanceTimeBy(6_100L)
            runCurrent()
            assertNull(controller.state.value.headlessFallbackApp)
        }
}

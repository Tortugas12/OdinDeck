package dev.odindeck.launcher.data.emulator

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.AssetManager
import dev.odindeck.launcher.data.db.EmulatorOverrideDao
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.romm.LocalRomScanner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.File

class Rev02Phase2EmulatorsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @Test
    fun `emulators json includes xendroid fork, hakux, xenia, gamenative, and droiddeck`() {
        val raw = File("src/main/assets/emulators.json").readText()
        val specs = EmulatorRegistryRepository.parseSpecs(raw, json)
        val byId = specs.associateBy { it.id }

        val xendroidPlus = byId["xendroid_plus"]
        assertNotNull(xendroidPlus)
        assertTrue("xendroid.compose.fork" in xendroidPlus!!.packageNames)
        assertTrue("xendroid.compose.fork.opt" in xendroidPlus.packageNames)
        assertTrue("xendroid.compose" in xendroidPlus.packageNames)

        val hakux = byId["hakux"]
        assertNotNull(hakux)
        assertEquals(listOf("xbox", "ogxbox"), hakux!!.platformSlugs)
        assertTrue("com.rfandango.haku_x" in hakux.packageNames)
        assertEquals(RomArgType.DATA_URI, hakux.romArgType)

        val xenia = byId["xenia"]
        assertNotNull(xenia)
        assertEquals(listOf("xbox360", "x360"), xenia!!.platformSlugs)
        assertTrue("jp.xenia.emulator" in xenia.packageNames)
        assertEquals(RomArgType.APP_ONLY, xenia.romArgType)

        val gamenative = byId["gamenative"]
        assertNotNull(gamenative)
        assertEquals(listOf("pc", "steam", "windows"), gamenative!!.platformSlugs)
        assertEquals(listOf("app.gamenative"), gamenative.packageNames)
        assertEquals(".MainActivity", gamenative.activity)
        assertEquals(EmulatorIntentBuilder.GAMENATIVE_ACTION, gamenative.action)
        assertEquals(RomArgType.GAMENATIVE_SHORTCUT, gamenative.romArgType)

        val droiddeck = byId["droiddeck"]
        assertNotNull(droiddeck)
        assertEquals(listOf("pc", "steam", "windows"), droiddeck!!.platformSlugs)
        assertEquals(listOf("com.droiddeck.launcher"), droiddeck.packageNames)
        assertEquals(RomArgType.DROIDDECK_SHORTCUT, droiddeck.romArgType)
    }

    @Test
    fun `parses steam and key-value shortcut files for GameNative and DroidDeck`() {
        // Plain numeric Steam App ID
        val numeric = EmulatorIntentBuilder.parsePcShortcutContent("1145350\n")
        assertNotNull(numeric)
        assertEquals("STEAM", numeric!!.source)
        assertEquals(1145350, numeric.appId)
        assertEquals("steam://rungameid/1145350", EmulatorIntentBuilder.resolveDroidDeckUriString(numeric))

        // Key-value shortcut (Epic / GOG / Amazon)
        val kv =
            EmulatorIntentBuilder.parsePcShortcutContent(
                """
                # GameNative shortcut
                source=EPIC
                app_id=987654
                """.trimIndent(),
            )
        assertNotNull(kv)
        assertEquals("EPIC", kv!!.source)
        assertEquals(987654, kv.appId)

        // Direct steam:// or droiddeck:// URI
        val direct = EmulatorIntentBuilder.parsePcShortcutContent("droiddeck://launch/4200")
        assertNotNull(direct)
        assertEquals("droiddeck://launch/4200", EmulatorIntentBuilder.resolveDroidDeckUriString(direct!!))
        assertEquals(4200, direct.appId)

        // Invalid / empty
        assertNull(EmulatorIntentBuilder.parsePcShortcutContent("   \n# comment only\n"))
    }

    @Test
    fun `local rom scanner maps pc and xbox folder aliases cleanly`() {
        assertEquals("pc", LocalRomScanner.resolvePlatformSlug("PC"))
        assertEquals("pc", LocalRomScanner.resolvePlatformSlug("steam"))
        assertEquals("pc", LocalRomScanner.resolvePlatformSlug("Windows"))
        assertEquals("pc", LocalRomScanner.resolvePlatformSlug("GameNative"))
        assertEquals("pc", LocalRomScanner.resolvePlatformSlug("DroidDeck"))
        assertEquals("xbox", LocalRomScanner.resolvePlatformSlug("xbox"))
        assertEquals("xbox", LocalRomScanner.resolvePlatformSlug("ogxbox"))
    }

    @Test
    fun `detects xendroid compose fork and respects per-game emulator override save and clear precedence`() =
        runTest {
            val raw = File("src/main/assets/emulators.json").readText()
            val assets = mockk<AssetManager>()
            every { assets.open("emulators.json") } answers { ByteArrayInputStream(raw.toByteArray()) }

            val pm = mockk<PackageManager>()
            val installedPkgs = setOf("xendroid.compose.fork", "jp.xenia.emulator")
            every { pm.getPackageInfo(any<String>(), any<Int>()) } answers {
                val pkg = firstArg<String>()
                if (pkg in installedPkgs) PackageInfo() else throw PackageManager.NameNotFoundException(pkg)
            }

            val context = mockk<Context>()
            every { context.assets } returns assets
            every { context.packageManager } returns pm

            val overrides = mutableMapOf<String, EmulatorOverrideEntity>()
            val dao = mockk<EmulatorOverrideDao>()
            coEvery { dao.getByKey(any()) } answers { overrides[firstArg()] }
            coEvery { dao.upsert(any()) } answers {
                val entity = firstArg<EmulatorOverrideEntity>()
                overrides[entity.key] = entity
            }
            coEvery { dao.deleteByKey(any()) } answers {
                overrides.remove(firstArg())
            }

            val repo = EmulatorRegistryRepository(context, json, dao)

            // Auto-detection picks installed xendroid.compose.fork
            val defaultResolved = repo.resolveForGame("xbox360", "game_halo3")
            assertNotNull(defaultResolved)
            assertEquals("xendroid_plus", defaultResolved!!.spec.id)
            assertEquals("xendroid.compose.fork", defaultResolved.installedPackage)

            // Save per-game override to Xenia -> overrides system default
            repo.saveOverride(
                EmulatorOverrideEntity(
                    key = "game:game_halo3",
                    emulatorId = "xenia",
                    customPackageName = "jp.xenia.emulator",
                ),
            )
            val overridden = repo.resolveForGame("xbox360", "game_halo3")
            assertNotNull(overridden)
            assertEquals("xenia", overridden!!.spec.id)
            assertEquals("jp.xenia.emulator", overridden.effectivePackage)

            // Clear per-game override -> reverts cleanly to XenDroid+ fork
            repo.clearOverride("game:game_halo3")
            coVerify { dao.deleteByKey("game:game_halo3") }
            val reverted = repo.resolveForGame("xbox360", "game_halo3")
            assertEquals("xendroid_plus", reverted!!.spec.id)
            assertEquals("xendroid.compose.fork", reverted.effectivePackage)
        }
}

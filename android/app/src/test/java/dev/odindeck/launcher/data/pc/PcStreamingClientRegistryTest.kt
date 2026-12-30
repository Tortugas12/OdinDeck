package dev.odindeck.launcher.data.pc

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PcStreamingClientRegistryTest {
    @Test
    fun `registry defines all 7 built-in clients in deterministic autoPriority order`() {
        val clients = PcStreamingClientRegistry.BUILTIN_CLIENTS
        assertEquals(7, clients.size)
        assertEquals(
            listOf(
                PcStreamingClientRegistry.CLIENT_ARTEMIS,
                PcStreamingClientRegistry.CLIENT_ARTEMIS_DUAL_SCREEN,
                PcStreamingClientRegistry.CLIENT_ARTEMIDE,
                PcStreamingClientRegistry.CLIENT_NIGHTJAR,
                PcStreamingClientRegistry.CLIENT_DELOS,
                PcStreamingClientRegistry.CLIENT_STARWIRE,
                PcStreamingClientRegistry.CLIENT_MOONLIGHT,
            ),
            clients.sortedBy { it.autoPriority }.map { it.id },
        )

        val byId = clients.associateBy { it.id }
        assertTrue(byId.getValue(PcStreamingClientRegistry.CLIENT_ARTEMIS).supportsAppUuid)
        assertTrue(byId.getValue(PcStreamingClientRegistry.CLIENT_ARTEMIS_DUAL_SCREEN).supportsAppUuid)
        assertTrue(byId.getValue(PcStreamingClientRegistry.CLIENT_ARTEMIDE).supportsAppUuid)
        assertTrue(byId.getValue(PcStreamingClientRegistry.CLIENT_NIGHTJAR).supportsAppUuid)
        assertTrue(byId.getValue(PcStreamingClientRegistry.CLIENT_DELOS).supportsAppUuid)
        assertFalse(byId.getValue(PcStreamingClientRegistry.CLIENT_STARWIRE).supportsAppUuid)
        assertFalse(byId.getValue(PcStreamingClientRegistry.CLIENT_MOONLIGHT).supportsAppUuid)
    }

    @Test
    fun `resolveInstalledClients prefers root release over non-root release over root debug over non-root debug`() {
        val allArtemis =
            setOf(
                "com.limelight.noirdebug",
                "com.limelight.root.noirdebug",
                "com.limelight.noir",
                "com.limelight.root.noir",
            )
        val first = PcStreamingClientRegistry.resolveInstalledClients(allArtemis)
        assertEquals(1, first.size)
        assertEquals("com.limelight.root.noir", first.single().packageName)
        assertFalse(first.single().isDebugBuild)

        val nonRootRelease =
            PcStreamingClientRegistry.resolveInstalledClients(
                setOf("com.limelight.noir", "com.limelight.root.noirdebug"),
            )
        assertEquals("com.limelight.noir", nonRootRelease.single().packageName)

        val rootDebug =
            PcStreamingClientRegistry.resolveInstalledClients(
                setOf("com.limelight.root.noirdebug", "com.limelight.noirdebug"),
            )
        assertEquals("com.limelight.root.noirdebug", rootDebug.single().packageName)
        assertTrue(rootDebug.single().isDebugBuild)
    }

    @Test
    fun `shared noirdebug package deduplicates to single Artemis entry unless distinct release build is installed`() {
        val debugOnly = PcStreamingClientRegistry.resolveInstalledClients(setOf("com.limelight.noirdebug"))
        assertEquals(listOf(PcStreamingClientRegistry.CLIENT_ARTEMIS), debugOnly.map { it.spec.id })
        assertEquals("com.limelight.noirdebug", debugOnly.single().packageName)

        val debugPlusDualScreen =
            PcStreamingClientRegistry.resolveInstalledClients(
                setOf("com.limelight.noirdebug", "com.limelight.dualscreen"),
            )
        assertEquals(
            listOf(
                PcStreamingClientRegistry.CLIENT_ARTEMIS,
                PcStreamingClientRegistry.CLIENT_ARTEMIS_DUAL_SCREEN,
            ),
            debugPlusDualScreen.map { it.spec.id },
        )
        assertEquals("com.limelight.dualscreen", debugPlusDualScreen[1].packageName)

        val debugPlusArtemide =
            PcStreamingClientRegistry.resolveInstalledClients(
                setOf("com.limelight.root.noirdebug", "com.limelight.perf"),
            )
        assertEquals(
            listOf(
                PcStreamingClientRegistry.CLIENT_ARTEMIS,
                PcStreamingClientRegistry.CLIENT_ARTEMIDE,
            ),
            debugPlusArtemide.map { it.spec.id },
        )
        assertEquals("com.limelight.perf", debugPlusArtemide[1].packageName)
    }

    @Test
    fun `explicit client selection enforces strict no-silent-fallback when selected client is uninstalled`() {
        val installed = setOf("com.limelight.noir", "com.limelight")
        val missing =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_DELOS,
                installedPackages = installed,
            )
        assertTrue(missing is PcClientResolution.SelectedMissing)
        val missingSelected = missing as PcClientResolution.SelectedMissing
        assertEquals(PcStreamingClientRegistry.CLIENT_DELOS, missingSelected.clientId)
        assertEquals("DELOS", missingSelected.displayName)
    }

    @Test
    fun `auto selection follows priority order across all 7 clients`() {
        val delosAndMoonlight =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                installedPackages = setOf("com.limelight", "io.github.meitoncz.delos"),
            )
        assertEquals(
            PcStreamingClientRegistry.CLIENT_DELOS,
            (delosAndMoonlight as PcClientResolution.Resolved).client.spec.id,
        )

        val starwireAndMoonlight =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                installedPackages = setOf("com.limelight.unofficial", "com.starwire"),
            )
        assertEquals(
            PcStreamingClientRegistry.CLIENT_STARWIRE,
            (starwireAndMoonlight as PcClientResolution.Resolved).client.spec.id,
        )

        val none =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                installedPackages = emptySet(),
            )
        assertEquals(PcClientResolution.NoneInstalled, none)
    }

    @Test
    fun `legacy artemisPackageOverride is honored when selector is auto`() {
        val knownOverride =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                installedPackages = setOf("com.limelight.noir", "com.butterpollo.client"),
                legacyPackageOverride = "com.butterpollo.client",
            )
        assertEquals(
            PcStreamingClientRegistry.CLIENT_NIGHTJAR,
            (knownOverride as PcClientResolution.Resolved).client.spec.id,
        )
        assertEquals("com.butterpollo.client", knownOverride.client.packageName)

        val customOverride =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                installedPackages = setOf("com.example.custommoonlight"),
                legacyPackageOverride = "com.example.custommoonlight",
            )
        assertEquals(
            "com.example.custommoonlight",
            (customOverride as PcClientResolution.Resolved).client.packageName,
        )
    }

    @Test
    fun `resolveAppIdForLaunch uses explicit AppId or looks up ApolloAppsResponse by UUID`() {
        val apps =
            listOf(
                ApolloAppDto(uuid = "uuid-hades", name = "Hades II", id = "1042"),
                ApolloAppDto(uuid = "uuid-blank", name = "Blank Id App", id = " "),
            )

        assertEquals(
            "777",
            PcStreamingClientRegistry.resolveAppIdForLaunch(" 777 ", "uuid-hades", apps),
        )
        assertEquals(
            "1042",
            PcStreamingClientRegistry.resolveAppIdForLaunch(null, "UUID-HADES", apps),
        )
        assertNull(
            PcStreamingClientRegistry.resolveAppIdForLaunch(null, "uuid-blank", apps),
        )
        assertNull(
            PcStreamingClientRegistry.resolveAppIdForLaunch(null, "uuid-missing", apps),
        )
    }
}

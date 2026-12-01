package dev.odindeck.launcher.data.pc

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StreamingServicesRegistryTest {
    @Test
    fun `resolveSpecs exposes all four built-in services with Xbox Cloud web fallback when none installed`() {
        val resolved = StreamingServicesRegistry.resolveSpecs(installedPackages = emptySet())
        assertEquals(4, resolved.size)
        assertEquals(
            listOf(
                StreamingServicesRegistry.SERVICE_PXPLAY,
                StreamingServicesRegistry.SERVICE_XBXPLAY,
                StreamingServicesRegistry.SERVICE_XBOX_CLOUD,
                StreamingServicesRegistry.SERVICE_STEAM_LINK,
            ),
            resolved.map { it.spec.id },
        )

        val pxplay = resolved.first { it.spec.id == StreamingServicesRegistry.SERVICE_PXPLAY }
        assertFalse(pxplay.isInstalled)
        assertEquals(StreamingLaunchMode.NOT_INSTALLED, pxplay.launchMode)
        assertEquals("Install", pxplay.statusLabel)
        assertNull(StreamingServicesRegistry.resolveLaunchTarget(pxplay))

        val xboxCloud = resolved.first { it.spec.id == StreamingServicesRegistry.SERVICE_XBOX_CLOUD }
        assertFalse(xboxCloud.isInstalled)
        assertEquals(StreamingLaunchMode.WEB_FALLBACK, xboxCloud.launchMode)
        assertEquals("Web", xboxCloud.statusLabel)
        assertEquals(
            StreamingServicesRegistry.XBOX_CLOUD_WEB_URL,
            StreamingServicesRegistry.resolveLaunchTarget(xboxCloud),
        )
    }

    @Test
    fun `resolveSpecs honors installed package preference order for PXPlay and Xbox Cloud`() {
        val installed =
            setOf(
                "com.grill.pxplay",
                "psplay.grill.com",
                "com.gamepass",
                "com.redphx.betterxcloud",
                "com.grill.xbxplay",
                "com.valvesoftware.steamlink",
            )
        val resolved = StreamingServicesRegistry.resolveSpecs(installedPackages = installed)
        val byId = resolved.associateBy { it.spec.id }

        assertEquals("psplay.grill.com", byId.getValue(StreamingServicesRegistry.SERVICE_PXPLAY).installedPackage)
        assertEquals("com.grill.xbxplay", byId.getValue(StreamingServicesRegistry.SERVICE_XBXPLAY).installedPackage)
        assertEquals("com.redphx.betterxcloud", byId.getValue(StreamingServicesRegistry.SERVICE_XBOX_CLOUD).installedPackage)
        assertEquals("com.valvesoftware.steamlink", byId.getValue(StreamingServicesRegistry.SERVICE_STEAM_LINK).installedPackage)

        resolved.forEach { svc ->
            assertTrue(svc.isInstalled)
            assertEquals(StreamingLaunchMode.INSTALLED_APP, svc.launchMode)
            assertEquals("Installed", svc.statusLabel)
            assertEquals(svc.installedPackage, StreamingServicesRegistry.resolveLaunchTarget(svc))
        }
    }

    @Test
    fun `resolveSpecs falls back to secondary package IDs when primary is absent`() {
        val installed = setOf("com.grill.pxplay", "com.gamepass.beta")
        val resolved = StreamingServicesRegistry.resolveSpecs(installedPackages = installed).associateBy { it.spec.id }

        assertEquals("com.grill.pxplay", resolved.getValue(StreamingServicesRegistry.SERVICE_PXPLAY).installedPackage)
        assertEquals("com.gamepass.beta", resolved.getValue(StreamingServicesRegistry.SERVICE_XBOX_CLOUD).installedPackage)
    }

    @Test
    fun `filterVisibleForStreamingTab shows only enabled installed apps plus Xbox Cloud web fallback when enabled`() {
        val noneInstalled = StreamingServicesRegistry.resolveSpecs(installedPackages = emptySet())
        val allEnabled =
            setOf(
                StreamingServicesRegistry.SERVICE_PXPLAY,
                StreamingServicesRegistry.SERVICE_XBXPLAY,
                StreamingServicesRegistry.SERVICE_XBOX_CLOUD,
                StreamingServicesRegistry.SERVICE_STEAM_LINK,
            )

        // None installed + all enabled -> only Xbox Cloud web fallback is shown; uninstalled apps hidden
        val onlyXboxWeb = StreamingServicesRegistry.filterVisibleForStreamingTab(noneInstalled, allEnabled)
        assertEquals(listOf(StreamingServicesRegistry.SERVICE_XBOX_CLOUD), onlyXboxWeb.map { it.spec.id })

        // None installed + Xbox Cloud disabled -> nothing shown
        val disabledXbox = allEnabled - StreamingServicesRegistry.SERVICE_XBOX_CLOUD
        val emptyVisible = StreamingServicesRegistry.filterVisibleForStreamingTab(noneInstalled, disabledXbox)
        assertTrue(emptyVisible.isEmpty())

        // PXPlay + Steam Link installed, Steam Link disabled -> only PXPlay + Xbox Cloud shown
        val someInstalled =
            StreamingServicesRegistry.resolveSpecs(
                installedPackages = setOf("com.grill.pxplay", "com.valvesoftware.steamlink"),
            )
        val filtered =
            StreamingServicesRegistry.filterVisibleForStreamingTab(
                services = someInstalled,
                enabledIds = setOf(StreamingServicesRegistry.SERVICE_PXPLAY, StreamingServicesRegistry.SERVICE_XBOX_CLOUD),
            )
        assertEquals(
            listOf(StreamingServicesRegistry.SERVICE_PXPLAY, StreamingServicesRegistry.SERVICE_XBOX_CLOUD),
            filtered.map { it.spec.id },
        )
    }
}

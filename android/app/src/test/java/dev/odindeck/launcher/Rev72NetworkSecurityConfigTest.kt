package dev.odindeck.launcher

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class Rev72NetworkSecurityConfigTest {
    private fun loadConfigDocument(): org.w3c.dom.Document {
        val file =
            File("src/main/res/xml/network_security_config.xml").takeIf { it.exists() }
                ?: File("android/app/src/main/res/xml/network_security_config.xml")
        val doc =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
        doc.documentElement.normalize()
        return doc
    }

    private fun Element.certificateSources(): List<String> {
        val nodes = getElementsByTagName("certificates")
        return (0 until nodes.length).mapNotNull { idx ->
            (nodes.item(idx) as? Element)?.getAttribute("src")
        }
    }

    @Test
    fun `base-config permits cleartext for LAN and Tailscale while trusting system CAs only`() {
        val doc = loadConfigDocument()
        val baseConfigs = doc.getElementsByTagName("base-config")
        assertEquals(1, baseConfigs.length)

        val baseConfig = baseConfigs.item(0) as Element
        assertEquals("true", baseConfig.getAttribute("cleartextTrafficPermitted"))

        val sources = baseConfig.certificateSources()
        assertEquals(listOf("system"), sources)
        assertFalse(sources.contains("user"))
    }

    @Test
    fun `domain-config pins all 16 public internet API and CDN domains to HTTPS-only`() {
        val expectedDomains =
            setOf(
                "api.github.com",
                "github.com",
                "objects.githubusercontent.com",
                "release-assets.githubusercontent.com",
                "raw.githubusercontent.com",
                "retroachievements.org",
                "media.retroachievements.org",
                "www.steamgriddb.com",
                "cdn2.steamgriddb.com",
                "api.screenscraper.fr",
                "neoclone.screenscraper.fr",
                "api.igdb.com",
                "images.igdb.com",
                "id.twitch.tv",
                "thumbnails.libretro.com",
                "image.tmdb.org",
                "www.xbox.com",
            )

        val doc = loadConfigDocument()
        val domainConfigs = doc.getElementsByTagName("domain-config")
        assertEquals(1, domainConfigs.length)

        val domainConfig = domainConfigs.item(0) as Element
        assertEquals("false", domainConfig.getAttribute("cleartextTrafficPermitted"))

        val domainNodes = domainConfig.getElementsByTagName("domain")
        val actualDomains =
            (0 until domainNodes.length)
                .map { idx -> domainNodes.item(idx).textContent.trim() }
                .toSet()

        assertEquals(17, actualDomains.size)
        assertTrue(actualDomains.containsAll(expectedDomains))
        assertEquals(expectedDomains, actualDomains)

        val sources = domainConfig.certificateSources()
        assertEquals(listOf("system"), sources)
        assertFalse(sources.contains("user"))
    }
}

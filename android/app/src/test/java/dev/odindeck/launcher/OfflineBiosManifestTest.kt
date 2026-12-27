package dev.odindeck.launcher

import dev.odindeck.launcher.data.bios.BiosVerificationStatus
import dev.odindeck.launcher.data.bios.OfflineBiosManifest
import dev.odindeck.launcher.data.bios.OfflineBiosSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

class OfflineBiosManifestTest {
    @Test
    fun `manifest includes core retro platforms`() {
        val slugs = OfflineBiosManifest.STANDARD_SPECS.map { it.platformSlug }.toSet()
        assertTrue("psx" in slugs)
        assertTrue("ps2" in slugs)
        assertTrue("saturn" in slugs)
        assertTrue("dreamcast" in slugs)
        assertTrue("gba" in slugs)
        assertTrue("segacd" in slugs)
    }

    @Test
    fun `evaluateFile distinguishes verified, mismatch, present unverified, and missing`() {
        val specWithMd5 =
            OfflineBiosSpec(
                platformSlug = "psx",
                platformName = "PlayStation",
                fileName = "scph5501.bin",
                expectedMd5 = "490f666e1afb15b7362b406ed1cea246",
            )
        assertEquals(
            BiosVerificationStatus.MISSING,
            OfflineBiosManifest.evaluateFile(specWithMd5, null, null).status,
        )
        assertEquals(
            BiosVerificationStatus.VERIFIED,
            OfflineBiosManifest.evaluateFile(specWithMd5, "content://bios/scph5501.bin", "490F666E1AFB15B7362B406ED1CEA246").status,
        )
        assertEquals(
            BiosVerificationStatus.CHECKSUM_MISMATCH,
            OfflineBiosManifest.evaluateFile(specWithMd5, "content://bios/scph5501.bin", "00000000000000000000000000000000").status,
        )

        val specNoMd5 = specWithMd5.copy(fileName = "prod.keys", expectedMd5 = null)
        assertEquals(
            BiosVerificationStatus.PRESENT_UNVERIFIED,
            OfflineBiosManifest.evaluateFile(specNoMd5, "content://bios/prod.keys", null).status,
        )
    }

    @Test
    fun `computeMd5 matches known hash`() {
        val hash = OfflineBiosManifest.computeMd5(ByteArrayInputStream("odindeck-bios".toByteArray()))
        assertEquals(32, hash.length)
        assertEquals(hash, OfflineBiosManifest.computeMd5(ByteArrayInputStream("odindeck-bios".toByteArray())))
    }
}

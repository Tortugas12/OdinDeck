package dev.odindeck.launcher.data.bios

import androidx.compose.runtime.Immutable
import java.io.InputStream
import java.security.MessageDigest

enum class BiosVerificationStatus(
    val label: String,
) {
    VERIFIED("Verified"),
    CHECKSUM_MISMATCH("Hash Mismatch"),
    PRESENT_UNVERIFIED("Present"),
    MISSING("Missing"),
}

@Immutable
data class OfflineBiosSpec(
    val platformSlug: String,
    val platformName: String,
    val fileName: String,
    val expectedMd5: String?,
    val required: Boolean = true,
    val notes: String = "",
)

@Immutable
data class OfflineBiosCheckResult(
    val spec: OfflineBiosSpec,
    val status: BiosVerificationStatus,
    val actualMd5: String? = null,
    val localDocumentUri: String? = null,
)

/**
 * Bundled offline BIOS reference manifest covering standard retro consoles so non-RomM users
 * can verify their local SAF BIOS folder with green/yellow/red status badges.
 */
object OfflineBiosManifest {
    val STANDARD_SPECS: List<OfflineBiosSpec> =
        listOf(
            // PlayStation 1
            OfflineBiosSpec(
                platformSlug = "psx",
                platformName = "PlayStation",
                fileName = "scph5501.bin",
                expectedMd5 = "490f666e1afb15b7362b406ed1cea246",
                notes = "PS1 USA BIOS (DuckStation / SwanStation / Beetle PSX)",
            ),
            OfflineBiosSpec(
                platformSlug = "psx",
                platformName = "PlayStation",
                fileName = "scph5500.bin",
                expectedMd5 = "8dd7d5296a650fac7319bce665a6a53c",
                required = false,
                notes = "PS1 Japan BIOS",
            ),
            OfflineBiosSpec(
                platformSlug = "psx",
                platformName = "PlayStation",
                fileName = "scph5502.bin",
                expectedMd5 = "32736f17079d0b2b7024407c39bd3050",
                required = false,
                notes = "PS1 Europe BIOS",
            ),
            // PlayStation 2
            OfflineBiosSpec(
                platformSlug = "ps2",
                platformName = "PlayStation 2",
                fileName = "scph39001.bin",
                expectedMd5 = "d5ce2c7d119f563ce04bc04dbc3a323e",
                notes = "PS2 USA BIOS (NetherSX2 / AetherSX2)",
            ),
            // Sega Saturn
            OfflineBiosSpec(
                platformSlug = "saturn",
                platformName = "Sega Saturn",
                fileName = "saturn_bios.bin",
                expectedMd5 = "af5828fdff51384f99b3c4926be27762",
                notes = "Sega Saturn USA/EU BIOS (YabaSanshiro / Beetle Saturn)",
            ),
            OfflineBiosSpec(
                platformSlug = "saturn",
                platformName = "Sega Saturn",
                fileName = "sega_101.bin",
                expectedMd5 = "85ec9ca47d8f6807718151cbcca8b964",
                required = false,
                notes = "Sega Saturn Japan BIOS",
            ),
            // Sega Dreamcast
            OfflineBiosSpec(
                platformSlug = "dreamcast",
                platformName = "Dreamcast",
                fileName = "dc_boot.bin",
                expectedMd5 = "e10c53c2f8b90bab96ead2d368858623",
                notes = "Dreamcast Boot BIOS (Flycast / Redream)",
            ),
            // Game Boy Advance
            OfflineBiosSpec(
                platformSlug = "gba",
                platformName = "Game Boy Advance",
                fileName = "gba_bios.bin",
                expectedMd5 = "a860e8c0b6d573d191e4ec7db1b1e4f6",
                required = false,
                notes = "Optional authentic GBA boot BIOS (mGBA)",
            ),
            // Sega CD
            OfflineBiosSpec(
                platformSlug = "segacd",
                platformName = "Sega CD",
                fileName = "bios_CD_U.bin",
                expectedMd5 = "2efd74e3232ff260e371b99f84024f7f",
                notes = "Sega CD USA BIOS (Genesis Plus GX)",
            ),
            // PC Engine CD
            OfflineBiosSpec(
                platformSlug = "pce",
                platformName = "PC Engine",
                fileName = "syscard3.pce",
                expectedMd5 = "38179df8f4ac870017db21ebcbf53114",
                notes = "PC Engine Super CD-ROM2 System Card 3.0",
            ),
            // Nintendo DS
            OfflineBiosSpec(
                platformSlug = "nds",
                platformName = "Nintendo DS",
                fileName = "bios7.bin",
                expectedMd5 = "df692a80a5b1bc90728bc3dfc76cd948",
                required = false,
                notes = "Nintendo DS ARM7 BIOS (melonDS)",
            ),
            OfflineBiosSpec(
                platformSlug = "nds",
                platformName = "Nintendo DS",
                fileName = "bios9.bin",
                expectedMd5 = "a392174eb3e572fed6447e956bde4b25",
                required = false,
                notes = "Nintendo DS ARM9 BIOS (melonDS)",
            ),
            // Nintendo 3DS / Switch guidance notes
            OfflineBiosSpec(
                platformSlug = "3ds",
                platformName = "Nintendo 3DS",
                fileName = "aes_keys.txt",
                expectedMd5 = null,
                required = false,
                notes = "User-dumped 3DS AES keys for encrypted titles (Azahar / Citra)",
            ),
            OfflineBiosSpec(
                platformSlug = "switch",
                platformName = "Nintendo Switch",
                fileName = "prod.keys",
                expectedMd5 = null,
                required = false,
                notes = "User-dumped Switch keys (Eden / Sudachi)",
            ),
        )

    fun evaluateFile(
        spec: OfflineBiosSpec,
        localDocumentUri: String?,
        actualMd5: String?,
    ): OfflineBiosCheckResult {
        if (localDocumentUri.isNullOrBlank()) {
            return OfflineBiosCheckResult(spec = spec, status = BiosVerificationStatus.MISSING)
        }
        val expected = spec.expectedMd5?.trim()?.lowercase()
        val actual = actualMd5?.trim()?.lowercase()
        val status =
            when {
                expected.isNullOrBlank() || actual.isNullOrBlank() -> BiosVerificationStatus.PRESENT_UNVERIFIED
                expected == actual -> BiosVerificationStatus.VERIFIED
                else -> BiosVerificationStatus.CHECKSUM_MISMATCH
            }
        return OfflineBiosCheckResult(
            spec = spec,
            status = status,
            actualMd5 = actual,
            localDocumentUri = localDocumentUri,
        )
    }

    fun computeMd5(inputStream: InputStream): String {
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(32 * 1024)
        while (true) {
            val read = inputStream.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }
}

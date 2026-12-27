package dev.odindeck.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Rev69SecondaryActivityAnrTest {
    private fun readSource(relativePath: String): String {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/launcher/$relativePath"),
                File("android/app/src/main/java/dev/odindeck/launcher/$relativePath"),
            )
        val sourceFile = candidates.firstOrNull { it.exists() }
        assertTrue("$relativePath should be resolvable from test working directory", sourceFile != null)
        return sourceFile!!.readText()
    }

    @Test
    fun secondaryDisplayActivityClearsFlagNotFocusableAndNeverAddsIt() {
        val fullSource = readSource("ui/companion/SecondaryDisplayActivity.kt")
        val presentationIdx = fullSource.indexOf("class SecondaryDisplayPresentation")
        assertTrue("SecondaryDisplayPresentation should exist in SecondaryDisplayActivity.kt", presentationIdx > 0)

        val activitySource = fullSource.substring(0, presentationIdx)
        val addFlagsNotFocusableRegex =
            Regex("""window\.addFlags\s*\([^)]*FLAG_NOT_FOCUSABLE""", RegexOption.DOT_MATCHES_ALL)
        val clearFlagsNotFocusableRegex =
            Regex("""window\.clearFlags\s*\([^)]*FLAG_NOT_FOCUSABLE""", RegexOption.DOT_MATCHES_ALL)

        assertFalse(
            "SecondaryDisplayActivity must never add FLAG_NOT_FOCUSABLE (prevents 5s InputDispatcher ANR)",
            addFlagsNotFocusableRegex.containsMatchIn(activitySource),
        )
        assertTrue(
            "SecondaryDisplayActivity must clear FLAG_NOT_FOCUSABLE on create",
            clearFlagsNotFocusableRegex.containsMatchIn(activitySource),
        )
    }

    @Test
    fun secondaryDisplayPresentationKeepsFlagNotFocusable() {
        val fullSource = readSource("ui/companion/SecondaryDisplayActivity.kt")
        val presentationIdx = fullSource.indexOf("class SecondaryDisplayPresentation")
        assertTrue("SecondaryDisplayPresentation should exist in SecondaryDisplayActivity.kt", presentationIdx > 0)

        val presentationSource = fullSource.substring(presentationIdx)
        val addFlagsNotFocusableRegex =
            Regex("""window\?\.addFlags\s*\([^)]*FLAG_NOT_FOCUSABLE""", RegexOption.DOT_MATCHES_ALL)

        assertTrue(
            "SecondaryDisplayPresentation must keep FLAG_NOT_FOCUSABLE because it is a dialog attached to MainActivity",
            addFlagsNotFocusableRegex.containsMatchIn(presentationSource),
        )
    }

    @Test
    fun companionAppLauncherSkipsMainActivityFallbackDuringStandaloneInGame() {
        val source = readSource("core/display/CompanionAppLauncher.kt")
        val methodStart = source.indexOf("private fun refocusMainDisplayViaActivityFallback")
        assertTrue("refocusMainDisplayViaActivityFallback should exist", methodStart >= 0)

        val methodBody = source.substring(methodStart)
        val inGameGuard = "displayId == Display.DEFAULT_DISPLAY && snapshot.mode == CompanionMode.IN_GAME ->"
        val defaultDisplayFallback = "displayId == Display.DEFAULT_DISPLAY ->"

        val guardIdx = methodBody.indexOf(inGameGuard)
        val fallbackIdx = methodBody.indexOf(defaultDisplayFallback)

        assertTrue(
            "refocusMainDisplayViaActivityFallback must handle standalone IN_GAME mode before MainActivity fallback",
            guardIdx >= 0,
        )
        assertTrue(
            "Default display MainActivity fallback should still exist for browsing mode",
            fallbackIdx > guardIdx,
        )
    }
}

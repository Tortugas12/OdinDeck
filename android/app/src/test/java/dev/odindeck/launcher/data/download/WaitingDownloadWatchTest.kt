package dev.odindeck.launcher.data.download

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WaitingDownloadWatchTest {
    private val askedAt = mutableListOf<Long>()
    private var waits = true
    private var onScreen = true

    private fun TestScope.watch() = WaitingDownloadWatch(backgroundScope, { onScreen }, { waits }) { askedAt += currentTime / 1000 }

    @Test
    fun `a download that Android leaves waiting is asked for again, less often each time`() =
        runTest {
            watch().watch("game")
            advanceTimeBy(1_000_000)
            assertEquals(listOf(30L, 90L, 210L, 450L, 750L), askedAt)
        }

    @Test
    fun `a download that runs is left alone`() =
        runTest {
            waits = false
            watch().watch("game")
            advanceTimeBy(1_000_000)
            assertEquals(emptyList<Long>(), askedAt)
        }

    @Test
    fun `nothing is started off screen, and the wait goes on until the app is back`() =
        runTest {
            onScreen = false
            watch().watch("game")
            advanceTimeBy(100_000)
            onScreen = true
            advanceTimeBy(30_000)
            assertEquals(listOf(120L), askedAt)
        }

    @Test
    fun `a second failure waits longer than the first, and a forgotten download starts afresh`() =
        runTest {
            val watch = watch()
            watch.watch("game")
            advanceTimeBy(30_001)
            waits = false
            advanceTimeBy(60_000)
            waits = true
            watch.watch("game")
            advanceTimeBy(60_001)
            assertEquals(listOf(30L, 150L), askedAt)

            watch.forget("game")
            watch.watch("game")
            advanceTimeBy(30_001)
            assertEquals(listOf(30L, 150L, 180L), askedAt)
        }
}

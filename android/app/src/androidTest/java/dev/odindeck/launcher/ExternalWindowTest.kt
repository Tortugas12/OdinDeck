package dev.odindeck.launcher

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import androidx.compose.material3.Text
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.odindeck.launcher.ui.companion.ExternalMainPresentation
import dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The plain window that hosts OdinDeck on displays where Android won't start an activity. */
@RunWith(AndroidJUnit4::class)
class ExternalWindowTest {
    @Test
    fun screensInThePlainWindowCanCreateTheirViewModels() {
        val shown = CountDownLatch(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 2).use { reader ->
                scenario.onActivity { activity ->
                    val manager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                    val virtual = manager.createVirtualDisplay("external-window-test", WIDTH, HEIGHT, DPI, reader.surface, 0)
                    ExternalMainPresentation(activity, virtual.display, {
                        val viewModel: JellyfinViewModel = hiltViewModel()
                        Text(viewModel.toString())
                        shown.countDown()
                    }).show()
                }
                assertTrue("the window never showed its content", shown.await(TIMEOUT_S, TimeUnit.SECONDS))
            }
        }
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val DPI = 160
        const val TIMEOUT_S = 20L
    }
}

package dev.odindeck.launcher.ui.companion

import android.app.Presentation
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.ui.input.LocalExternalPresentationHost

/**
 * Hosts the main OdinDeck launcher UI on an external display (VITURE Beast XR or USB-C/HDMI monitor)
 * so the handheld's built-in screen (#0) can immediately show Pure OLED Black or Companion Deck.
 */
class ExternalMainPresentation(
    private val hostActivity: ComponentActivity,
    display: Display,
    private val content: @Composable () -> Unit,
    private val sessionBus: CompanionSessionBus? = null,
) : Presentation(hostActivity, display),
    LifecycleOwner,
    SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var composeView: ComposeView? = null

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedStateRegistryController.performRestore(savedInstanceState)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        applyImmersiveFullscreen()
        window?.let {
            dev.odindeck.launcher.ui.input
                .installImmersiveInsetsGuard(it)
            it.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        }
        val hostedContext = HostedWindowContext(hostActivity, context)
        val view =
            ComposeView(context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                setViewTreeLifecycleOwner(this@ExternalMainPresentation)
                setViewTreeSavedStateRegistryOwner(this@ExternalMainPresentation)
                setViewTreeViewModelStoreOwner(hostActivity)
                setViewTreeOnBackPressedDispatcherOwner(hostActivity)
                setContent {
                    CompositionLocalProvider(
                        LocalContext provides hostedContext,
                        LocalExternalPresentationHost provides true,
                        LocalOnBackPressedDispatcherOwner provides hostActivity,
                        LocalActivityResultRegistryOwner provides hostActivity,
                    ) {
                        val screen: @Composable () -> Unit = { window?.let { TransientImeWindow(it, content) } }
                        if (sessionBus != null) {
                            val companionState by sessionBus.state.collectAsStateWithLifecycle()
                            LaunchedEffect(companionState.isInGameOnExternalDisplay) {
                                if (companionState.isInGameOnExternalDisplay) {
                                    window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                                } else {
                                    window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                                }
                            }
                            SbsStereoViewport(
                                active =
                                    resolveSbsViewportActive(
                                        is3dSbsActive = companionState.isSession3dSbsActive,
                                        isExternalDisplaySbsWide = companionState.isExternalDisplaySbsWide,
                                    ),
                                depthStep = companionState.xrSbsUiDepthStep,
                            ) {
                                screen()
                            }
                        } else {
                            screen()
                        }
                    }
                }
            }
        composeView = view
        setContentView(view)
    }

    private var isDestroyed = false

    override fun onStart() {
        super.onStart()
        if (!isDestroyed) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            composeView?.requestFocus()
        }
    }

    override fun onStop() {
        if (!isDestroyed) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        super.onStop()
    }

    override fun dismiss() {
        markDestroyedOnce()
        super.dismiss()
    }

    override fun onDetachedFromWindow() {
        markDestroyedOnce()
        super.onDetachedFromWindow()
    }

    private fun markDestroyedOnce() {
        if (isDestroyed) return
        isDestroyed = true
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        composeView = null
    }

    fun dispatchForwardedKeyEvent(event: KeyEvent): Boolean = composeView?.dispatchKeyEvent(event) == true

    fun dispatchForwardedMotionEvent(event: MotionEvent): Boolean = composeView?.dispatchGenericMotionEvent(event) == true

    private fun applyImmersiveFullscreen() {
        val win = window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            win.attributes =
                win.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
        }
        val controller = WindowInsetsControllerCompat(win, win.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * Looks like the window on the external display, but leads back to the activity that opened it.
 * View models can only be created from an activity, which the context of a plain window is not.
 */
internal class HostedWindowContext(
    hostActivity: Context,
    private val windowContext: Context,
) : ContextWrapper(hostActivity) {
    override fun getResources(): Resources = windowContext.resources

    override fun getAssets(): AssetManager = windowContext.assets

    override fun getTheme(): Resources.Theme = windowContext.theme

    override fun getSystemService(name: String): Any? = windowContext.getSystemService(name)

    @RequiresApi(Build.VERSION_CODES.R)
    override fun getDisplay(): Display? = windowContext.display
}

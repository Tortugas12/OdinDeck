package dev.odindeck.launcher

import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.OdinDeckAppHost
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single-activity Android 15 Home Launcher host.
 * Guardrails:
 * - Edge-to-edge WindowInsets respected via Compose statusBarsPadding / navigationBarsPadding.
 * - Never mutates Android lock-screen wallpaper before launching emulators (avoids AYN Quickstep crashes).
 * - Handles ROLE_HOME default launcher prompt and MANAGE_EXTERNAL_STORAGE permission cleanly.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var themePackRepository: ThemePackRepository

    private val gamepadActions = MutableSharedFlow<GamepadAction>(extraBufferCapacity = 16)
    private var swapNintendoButtons: Boolean = false

    private val roleLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { /* Result handled automatically by OS role state */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            themePackRepository.observePreferences().collect { prefs ->
                swapNintendoButtons = prefs.swapNintendoButtons
            }
        }

        setContent {
            OdinDeckAppHost(
                gamepadActions = gamepadActions,
                onLaunchIntent = ::launchExternalIntentSafely,
                onRequestHomeRole = ::requestDefaultHomeRole,
                onRequestStoragePermission = ::requestAllFilesAccess,
            )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val mapped = GamepadKeyMapper.mapKeyDown(event.keyCode, swapNintendoButtons)
            if (mapped != null && mapped != GamepadAction.CONFIRM) {
                gamepadActions.tryEmit(mapped)
                if (mapped != GamepadAction.BACK) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun launchExternalIntentSafely(intent: Intent) {
        // Never mutate lockscreen/system wallpaper before launching an emulator or Artemis.
        runCatching { startActivity(intent) }
    }

    private fun requestDefaultHomeRole() {
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager != null &&
            roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
            !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
        ) {
            roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } else {
            runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent =
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                )
            runCatching { startActivity(intent) }
                .onFailure { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }
}

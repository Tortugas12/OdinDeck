package dev.odindeck.launcher.ui.storage

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.storage.StorageReserve
import dev.odindeck.launcher.data.theme.BUILTIN_OLED
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.theme.OdinDeckTheme

/** Shown instead of the launcher when storage is too full to open the library. Uses no saved data. */
class StorageFullActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OdinDeckTheme(themePack = BUILTIN_OLED) {
                StorageFullScreen(
                    onOpenSettings = {
                        runCatching { startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
                            .recoverCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    },
                    onRetry = ::openLauncherIfPossible,
                )
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        openLauncherIfPossible()
    }

    private fun openLauncherIfPossible() {
        if (!StorageReserve.hasRoomForDatabase(this)) return
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

@Composable
internal fun StorageFullScreen(
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
) {
    val primaryFocus = rememberDialogInitialFocusRequester(Unit)
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.ui_storage_is_full), style = MaterialTheme.typography.headlineSmall)
            Text(
                "OdinDeck needs a little free space to open your library. Your games and settings are safe. " +
                    "Delete something, then try again.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            ConsoleButton(
                onClick = onOpenSettings,
                focusRequester = primaryFocus,
            ) { Text(stringResource(R.string.ui_open_storage_settings)) }
            ConsoleTonalButton(onClick = onRetry) { Text(stringResource(R.string.ui_try_again)) }
        }
    }
}

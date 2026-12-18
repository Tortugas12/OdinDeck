package dev.odindeck.launcher.core.display

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.Display
import com.topjohnwu.superuser.Shell
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "ExternalDisplayExit"
internal const val EXTERNAL_APP_STOP_GRACE_MS = 400L
internal const val EXTRA_EXIT_STOP_SURFACE = "dev.odindeck.launcher.extra.EXIT_STOP_SURFACE"
internal val DEFAULT_DISPLAY_RESURFACE_DELAYS_MS = longArrayOf(650L, 1_800L)

private val VALID_ANDROID_PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
private val PROTECTED_PACKAGE_PREFIXES = listOf("dev.odindeck.", "com.odin.")
private val PROTECTED_EXACT_PACKAGES = setOf("android", "com.android.systemui", "com.android.settings")

internal fun isSafeForceStopPackage(
    packageName: String?,
    launcherPackageName: String,
): Boolean {
    val pkg = packageName?.trim().orEmpty()
    if (pkg.isEmpty() || !VALID_ANDROID_PACKAGE_REGEX.matches(pkg)) return false
    if (pkg == launcherPackageName || pkg in PROTECTED_EXACT_PACKAGES) return false
    return PROTECTED_PACKAGE_PREFIXES.none { pkg.startsWith(it) }
}

internal suspend fun forceStopExternalPackage(
    packageName: String?,
    launcherPackageName: String,
    rootAdapter: RootLibsuAdapter,
    shizukuAdapter: ShizukuAdapter,
): Boolean =
    withContext(Dispatchers.IO) {
        if (!isSafeForceStopPackage(packageName, launcherPackageName)) return@withContext false
        val pkg = packageName!!.trim()
        when {
            rootAdapter.isAvailable() -> Shell.cmd("am force-stop $pkg").exec().isSuccess
            shizukuAdapter.isAvailable() -> shizukuAdapter.forceStopPackage(pkg)
            else -> false
        }
    }

internal fun bringExternalMainToFrontForStop(
    context: Context,
    displayId: Int,
): Boolean =
    runCatchingCancellable {
        val intent =
            Intent().apply {
                setClassName(context.packageName, DisplayOrchestrator.EXTERNAL_MAIN_ACTIVITY_CLASS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                putExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID, displayId)
                putExtra(EXTRA_EXIT_STOP_SURFACE, true)
            }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        context.startActivity(intent, options.toBundle())
        true
    }.onFailure { err -> Log.w(TAG, "bringExternalMainToFrontForStop failed displayId=$displayId", err) }
        .getOrDefault(false)

internal fun bringMainActivityToFrontOnDefaultDisplay(context: Context): Boolean =
    runCatchingCancellable {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        context.startActivity(intent, options.toBundle())
        true
    }.onFailure { err -> Log.w(TAG, "bringMainActivityToFrontOnDefaultDisplay failed", err) }
        .getOrDefault(false)

internal fun scheduleDefaultDisplayResurface(
    scope: CoroutineScope,
    shouldResurface: () -> Boolean,
    resurface: () -> Unit,
): Job =
    scope.launch {
        var elapsedMs = 0L
        for (checkpointMs in DEFAULT_DISPLAY_RESURFACE_DELAYS_MS) {
            val deltaMs = (checkpointMs - elapsedMs).coerceAtLeast(0L)
            if (deltaMs > 0L) delay(deltaMs)
            elapsedMs = checkpointMs
            if (shouldResurface()) {
                resurface()
            }
        }
    }

package dev.odindeck.launcher.core.display

import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private const val RETURN_CHANNEL_ID = "odindeck_companion_return"
private const val RETURN_NOTIFICATION_ID = 4207
private const val DRAG_SLOP_PX = 14f

@Singleton
class CompanionReturnOverlayController
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private var activeWindowManager: WindowManager? = null
        private var activeOverlayView: View? = null

        fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

        fun show(
            targetDisplayId: Int,
            appLabel: String,
            pillEnabled: Boolean,
            canRefocusGame: Boolean,
            onReturnToCompanion: () -> Unit,
            onRefocusGame: () -> Unit,
            onOutsideTouch: () -> Unit = {},
        ) {
            dismiss()
            if (pillEnabled && canDrawOverlays()) {
                val attached =
                    attachFloatingPill(
                        targetDisplayId = targetDisplayId,
                        canRefocusGame = canRefocusGame,
                        onReturnToCompanion = onReturnToCompanion,
                        onRefocusGame = onRefocusGame,
                        onOutsideTouch = onOutsideTouch,
                    )
                if (attached) return
            }
            postReturnNotification(
                targetDisplayId = targetDisplayId,
                appLabel = appLabel,
                canRefocusGame = canRefocusGame,
            )
        }

        fun dismiss() {
            val wm = activeWindowManager
            val view = activeOverlayView
            activeWindowManager = null
            activeOverlayView = null
            if (wm != null && view != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
            runCatching { NotificationManagerCompat.from(context).cancel(RETURN_NOTIFICATION_ID) }
        }

        private fun attachFloatingPill(
            targetDisplayId: Int,
            canRefocusGame: Boolean,
            onReturnToCompanion: () -> Unit,
            onRefocusGame: () -> Unit,
            onOutsideTouch: () -> Unit = {},
        ): Boolean {
            val dm = context.getSystemService(DisplayManager::class.java) ?: return false
            val display = dm.getDisplay(targetDisplayId) ?: return false
            val overlayContext = resolveDisplayOverlayContext(display)
            val wm = overlayContext.getSystemService(WindowManager::class.java) ?: return false
            val params =
                WindowManager
                    .LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT,
                    ).apply {
                        gravity = Gravity.END or Gravity.CENTER_VERTICAL
                        x = dp(overlayContext, 6)
                        y = 0
                    }
            val pillView =
                buildPillView(
                    uiContext = overlayContext,
                    wm = wm,
                    params = params,
                    canRefocusGame = canRefocusGame,
                    onReturnToCompanion = onReturnToCompanion,
                    onRefocusGame = onRefocusGame,
                    onOutsideTouch = onOutsideTouch,
                )
            return runCatching {
                wm.addView(pillView, params)
                activeWindowManager = wm
                activeOverlayView = pillView
                true
            }.getOrDefault(false)
        }

        private fun resolveDisplayOverlayContext(display: Display): Context =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else {
                context.createDisplayContext(display)
            }

        private fun buildPillView(
            uiContext: Context,
            wm: WindowManager,
            params: WindowManager.LayoutParams,
            canRefocusGame: Boolean,
            onReturnToCompanion: () -> Unit,
            onRefocusGame: () -> Unit,
            onOutsideTouch: () -> Unit = {},
        ): View {
            val container =
                OverlayPillContainer(uiContext, onOutsideTouch).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    alpha = 0.82f
                    setPadding(dp(uiContext, 8), dp(uiContext, 10), dp(uiContext, 8), dp(uiContext, 10))
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(uiContext, 18).toFloat()
                            setColor(Color.argb(220, 18, 22, 32))
                            setStroke(dp(uiContext, 1), Color.argb(140, 130, 180, 255))
                        }
                }
            val deckBtn = createPillActionLabel(uiContext, "Deck", isPrimary = true)
            attachDragAndTapListener(deckBtn, wm, params, onTap = onReturnToCompanion)
            container.addView(deckBtn)
            if (canRefocusGame) {
                val divider =
                    View(uiContext).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(uiContext, 28), dp(uiContext, 1)).apply {
                                topMargin = dp(uiContext, 6)
                                bottomMargin = dp(uiContext, 6)
                            }
                        setBackgroundColor(Color.argb(90, 255, 255, 255))
                    }
                val gameBtn = createPillActionLabel(uiContext, "Game", isPrimary = false)
                attachDragAndTapListener(gameBtn, wm, params, onTap = onRefocusGame)
                container.addView(divider)
                container.addView(gameBtn)
            }
            return container
        }

        private fun createPillActionLabel(
            uiContext: Context,
            text: String,
            isPrimary: Boolean,
        ): TextView =
            TextView(uiContext).apply {
                this.text = text
                setTextColor(if (isPrimary) Color.WHITE else Color.rgb(165, 210, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(uiContext, 4), dp(uiContext, 6), dp(uiContext, 4), dp(uiContext, 6))
                isFocusable = false
                isFocusableInTouchMode = false
            }

        private fun attachDragAndTapListener(
            view: View,
            wm: WindowManager,
            params: WindowManager.LayoutParams,
            onTap: () -> Unit,
        ) {
            var startRawY = 0f
            var startY = 0
            var dragged = false
            view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawY = event.rawY
                        startY = params.y
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaY = event.rawY - startRawY
                        if (abs(deltaY) > DRAG_SLOP_PX) dragged = true
                        if (dragged) {
                            params.y = startY + deltaY.toInt()
                            runCatching { wm.updateViewLayout(v.parent as View, params) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            v.performClick()
                            onTap()
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        private fun postReturnNotification(
            targetDisplayId: Int,
            appLabel: String,
            canRefocusGame: Boolean,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val channel =
                NotificationChannel(
                    RETURN_CHANNEL_ID,
                    "Companion Deck Return",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Quick return to ${BrandConfig.appName} Companion Deck"
                    setShowBadge(false)
                }
            nm.createNotificationChannel(channel)
            val returnPi = buildReturnActivityPendingIntent(targetDisplayId)
            val builder =
                NotificationCompat
                    .Builder(context, RETURN_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Return to ${BrandConfig.appName} Companion")
                    .setContentText("Running $appLabel on companion screen • Tap to return")
                    .setOngoing(true)
                    .setSilent(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentIntent(returnPi)
            if (canRefocusGame) {
                val refocusPi = buildRefocusGamePendingIntent()
                builder.addAction(0, "Refocus Game", refocusPi)
            }
            runCatching { NotificationManagerCompat.from(context).notify(RETURN_NOTIFICATION_ID, builder.build()) }
        }

        private fun buildReturnActivityPendingIntent(targetDisplayId: Int): PendingIntent {
            val isDefaultDisplay = targetDisplayId == Display.DEFAULT_DISPLAY
            val intent =
                if (isDefaultDisplay) {
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_RETURN_TO_COMPANION, true)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                        )
                    }
                } else {
                    Intent(context, SecondaryDisplayActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                        )
                    }
                }
            val options =
                if (isDefaultDisplay) null else ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId).toBundle()
            return PendingIntent.getActivity(
                context,
                RETURN_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options,
            )
        }

        private fun buildRefocusGamePendingIntent(): PendingIntent {
            val intent =
                Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_REFOCUS_EXTERNAL_GAME, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            return PendingIntent.getActivity(
                context,
                RETURN_NOTIFICATION_ID + 1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun dp(
            uiContext: Context,
            value: Int,
        ): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), uiContext.resources.displayMetrics).toInt()
    }

private class OverlayPillContainer(
    context: Context,
    private val onOutsideTouch: () -> Unit,
) : LinearLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch()
        }
        return super.dispatchTouchEvent(ev)
    }
}

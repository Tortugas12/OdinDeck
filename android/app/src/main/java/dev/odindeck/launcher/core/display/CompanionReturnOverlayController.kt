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
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private const val TAG = "CompanionReturnOverlay"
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
            canRefocusMainDisplay: Boolean,
            refocusActionLabel: String = "Refocus Main Screen",
            onReturnToCompanion: () -> Unit,
            onRefocusMainDisplay: () -> Unit,
            onOutsideTouch: () -> Unit = {},
        ) {
            dismiss()
            if (pillEnabled && canDrawOverlays()) {
                val attached =
                    attachFloatingPill(
                        targetDisplayId = targetDisplayId,
                        canRefocusMainDisplay = canRefocusMainDisplay,
                        onReturnToCompanion = onReturnToCompanion,
                        onRefocusMainDisplay = onRefocusMainDisplay,
                        onOutsideTouch = onOutsideTouch,
                    )
                if (attached) return
            }
            postReturnNotification(
                targetDisplayId = targetDisplayId,
                appLabel = appLabel,
                canRefocusMainDisplay = canRefocusMainDisplay,
                refocusActionLabel = refocusActionLabel,
            )
        }

        fun dismiss() {
            val wm = activeWindowManager
            val view = activeOverlayView
            activeWindowManager = null
            activeOverlayView = null
            if (wm != null && view != null) {
                runCatchingCancellable { wm.removeViewImmediate(view) }
                    .onFailure { err -> Log.w(TAG, "removeViewImmediate failed", err) }
            }
            runCatchingCancellable { NotificationManagerCompat.from(context).cancel(RETURN_NOTIFICATION_ID) }
                .onFailure { err -> Log.w(TAG, "cancel return notification failed", err) }
        }

        private fun attachFloatingPill(
            targetDisplayId: Int,
            canRefocusMainDisplay: Boolean,
            onReturnToCompanion: () -> Unit,
            onRefocusMainDisplay: () -> Unit,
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
                    canRefocusMainDisplay = canRefocusMainDisplay,
                    onReturnToCompanion = onReturnToCompanion,
                    onRefocusMainDisplay = onRefocusMainDisplay,
                    onOutsideTouch = onOutsideTouch,
                )
            return runCatchingCancellable {
                wm.addView(pillView, params)
                activeWindowManager = wm
                activeOverlayView = pillView
                true
            }.onFailure { err -> Log.w(TAG, "addView overlay failed displayId=$targetDisplayId", err) }
                .getOrDefault(false)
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
            canRefocusMainDisplay: Boolean,
            onReturnToCompanion: () -> Unit,
            onRefocusMainDisplay: () -> Unit,
            onOutsideTouch: () -> Unit = {},
        ): View {
            val container =
                OverlayPillContainer(uiContext, onOutsideTouch).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    alpha = 0.84f
                    setPadding(dp(uiContext, 4), dp(uiContext, 6), dp(uiContext, 4), dp(uiContext, 6))
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(uiContext, 20).toFloat()
                            setColor(Color.argb(220, 18, 22, 32))
                            setStroke(dp(uiContext, 1), Color.argb(140, 130, 180, 255))
                        }
                }
            val homeBtn =
                createPillIconButton(
                    uiContext = uiContext,
                    drawableRes = R.drawable.ic_companion_pill_home,
                    tintColor = Color.WHITE,
                    description = uiContext.getString(R.string.companion_overlay_return_desc),
                )
            attachDragAndTapListener(homeBtn, wm, params, onTap = onReturnToCompanion)
            container.addView(homeBtn)
            if (canRefocusMainDisplay) {
                val divider =
                    View(uiContext).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(uiContext, 20), dp(uiContext, 1)).apply {
                                topMargin = dp(uiContext, 4)
                                bottomMargin = dp(uiContext, 4)
                            }
                        setBackgroundColor(Color.argb(90, 255, 255, 255))
                    }
                val controllerBtn =
                    createPillIconButton(
                        uiContext = uiContext,
                        drawableRes = R.drawable.ic_companion_pill_controller,
                        tintColor = Color.rgb(165, 210, 255),
                        description = uiContext.getString(R.string.companion_overlay_refocus_desc),
                    )
                attachDragAndTapListener(controllerBtn, wm, params, onTap = onRefocusMainDisplay)
                container.addView(divider)
                container.addView(controllerBtn)
            }
            return container
        }

        private fun createPillIconButton(
            uiContext: Context,
            drawableRes: Int,
            tintColor: Int,
            description: String,
        ): ImageView =
            ImageView(uiContext).apply {
                val sizePx = dp(uiContext, 48)
                val padPx = dp(uiContext, 14)
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                setPadding(padPx, padPx, padPx, padPx)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(drawableRes)
                setColorFilter(tintColor)
                contentDescription = description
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
                            val maxOffsetY = ((v.resources.displayMetrics.heightPixels / 2) - v.height).coerceAtLeast(0)
                            params.y = (startY + deltaY.toInt()).coerceIn(-maxOffsetY, maxOffsetY)
                            runCatchingCancellable { wm.updateViewLayout(v.parent as View, params) }
                                .onFailure { err -> Log.w(TAG, "updateViewLayout failed", err) }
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
            canRefocusMainDisplay: Boolean,
            refocusActionLabel: String,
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
                    context.getString(R.string.companion_overlay_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.companion_overlay_channel_desc, BrandConfig.appName)
                    setShowBadge(false)
                }
            nm.createNotificationChannel(channel)
            val returnPi = buildReturnActivityPendingIntent(targetDisplayId)
            val builder =
                NotificationCompat
                    .Builder(context, RETURN_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(context.getString(R.string.companion_overlay_notif_title, BrandConfig.appName))
                    .setContentText(context.getString(R.string.companion_overlay_notif_text, appLabel))
                    .setOngoing(true)
                    .setSilent(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentIntent(returnPi)
            if (canRefocusMainDisplay) {
                val refocusPi = buildRefocusGamePendingIntent()
                builder.addAction(0, refocusActionLabel, refocusPi)
            }
            runCatchingCancellable { NotificationManagerCompat.from(context).notify(RETURN_NOTIFICATION_ID, builder.build()) }
                .onFailure { err -> Log.w(TAG, "notify return notification failed", err) }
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

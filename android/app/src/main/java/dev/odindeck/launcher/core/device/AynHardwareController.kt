package dev.odindeck.launcher.core.device

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AynPerformanceMode(
    val sysValue: Int,
    val shortLabel: String,
) {
    STANDARD(0, "Std"),
    PERFORMANCE(1, "Perf"),
    HIGH_PERFORMANCE(2, "High"),
    ;

    fun next(): AynPerformanceMode =
        when (this) {
            STANDARD -> PERFORMANCE
            PERFORMANCE -> HIGH_PERFORMANCE
            HIGH_PERFORMANCE -> STANDARD
        }

    companion object {
        fun fromSysValue(value: Int?): AynPerformanceMode? = entries.firstOrNull { it.sysValue == value }
    }
}

enum class AynFanMode(
    val sysValue: Int,
    val shortLabel: String,
) {
    OFF(0, "Off"),
    QUIET(1, "Quiet"),
    SMART(4, "Smart"),
    SPORT(5, "Sport"),
    ;

    companion object {
        fun fromSysValue(value: Int?): AynFanMode? = entries.firstOrNull { it.sysValue == value }
    }
}

data class AynHardwareState(
    val isSupported: Boolean = false,
    val performanceMode: AynPerformanceMode = AynPerformanceMode.STANDARD,
    val fanMode: AynFanMode = AynFanMode.SMART,
    val chargingSeparation: Boolean = false,
    val verified: Boolean = true,
    val statusMessage: String? = null,
)

object AynHardwareController {
    private const val KEY_PERFORMANCE_MODE = "performance_mode"
    private const val KEY_FAN_MODE = "fan_mode"
    private const val KEY_CHARGING_SEPARATION = "is_charging_separation"
    private const val PSERVER_SERVICE_NAME = "PServerBinder"
    private const val PSERVER_TX_EXEC = 0

    fun resolveSafeFanMode(
        perfMode: AynPerformanceMode,
        requestedFan: AynFanMode,
    ): AynFanMode =
        when (perfMode) {
            AynPerformanceMode.STANDARD -> requestedFan
            AynPerformanceMode.PERFORMANCE ->
                if (requestedFan == AynFanMode.OFF) AynFanMode.SMART else requestedFan
            AynPerformanceMode.HIGH_PERFORMANCE ->
                if (requestedFan == AynFanMode.OFF || requestedFan == AynFanMode.QUIET) {
                    AynFanMode.SMART
                } else {
                    requestedFan
                }
        }

    fun legalFanModes(perfMode: AynPerformanceMode): List<AynFanMode> =
        when (perfMode) {
            AynPerformanceMode.STANDARD -> listOf(AynFanMode.OFF, AynFanMode.QUIET, AynFanMode.SMART, AynFanMode.SPORT)
            AynPerformanceMode.PERFORMANCE -> listOf(AynFanMode.QUIET, AynFanMode.SMART, AynFanMode.SPORT)
            AynPerformanceMode.HIGH_PERFORMANCE -> listOf(AynFanMode.SMART, AynFanMode.SPORT)
        }

    fun nextFanMode(
        perfMode: AynPerformanceMode,
        currentFan: AynFanMode,
    ): AynFanMode {
        val legal = legalFanModes(perfMode)
        val idx = legal.indexOf(currentFan)
        return if (idx < 0) legal.first() else legal[(idx + 1) % legal.size]
    }

    suspend fun readState(allowRoot: Boolean): AynHardwareState =
        withContext(Dispatchers.IO) {
            val binder = getPServerBinder()
            val canUseRoot = binder == null && allowRoot && isRootGranted()
            if (binder == null && !canUseRoot) return@withContext AynHardwareState(isSupported = false)

            val perfRaw = readSystemSettingInt(KEY_PERFORMANCE_MODE, binder, canUseRoot)
            val fanRaw = readSystemSettingInt(KEY_FAN_MODE, binder, canUseRoot)
            val bypassRaw = readSystemSettingInt(KEY_CHARGING_SEPARATION, binder, canUseRoot)
            val hasAnyKey = perfRaw != null || fanRaw != null || bypassRaw != null
            if (binder == null && !hasAnyKey) return@withContext AynHardwareState(isSupported = false)

            val perf = AynPerformanceMode.fromSysValue(perfRaw) ?: AynPerformanceMode.STANDARD
            val fan = resolveSafeFanMode(perf, AynFanMode.fromSysValue(fanRaw) ?: AynFanMode.SMART)
            AynHardwareState(
                isSupported = true,
                performanceMode = perf,
                fanMode = fan,
                chargingSeparation = bypassRaw == 1,
                verified = true,
            )
        }

    suspend fun setPerformanceMode(
        current: AynHardwareState,
        target: AynPerformanceMode,
        allowRoot: Boolean,
    ): AynHardwareState =
        withContext(Dispatchers.IO) {
            val binder = getPServerBinder()
            val canUseRoot = binder == null && allowRoot && isRootGranted()
            if (binder == null && !canUseRoot) return@withContext current.copy(verified = false, statusMessage = "AYN control unavailable")

            val ok = writeAndVerifyInt(KEY_PERFORMANCE_MODE, target.sysValue, binder, canUseRoot)
            if (!ok) {
                return@withContext current.copy(
                    verified = false,
                    statusMessage = "Firmware rejected performance mode change",
                )
            }
            val safeFan = resolveSafeFanMode(target, current.fanMode)
            if (safeFan != current.fanMode) {
                writeAndVerifyInt(KEY_FAN_MODE, safeFan.sysValue, binder, canUseRoot)
            }
            current.copy(performanceMode = target, fanMode = safeFan, verified = true, statusMessage = null)
        }

    suspend fun setFanMode(
        current: AynHardwareState,
        requested: AynFanMode,
        allowRoot: Boolean,
    ): AynHardwareState =
        withContext(Dispatchers.IO) {
            val binder = getPServerBinder()
            val canUseRoot = binder == null && allowRoot && isRootGranted()
            if (binder == null && !canUseRoot) return@withContext current.copy(verified = false, statusMessage = "AYN control unavailable")

            val safeFan = resolveSafeFanMode(current.performanceMode, requested)
            val ok = writeAndVerifyInt(KEY_FAN_MODE, safeFan.sysValue, binder, canUseRoot)
            if (!ok) {
                return@withContext current.copy(verified = false, statusMessage = "Firmware rejected fan mode change")
            }
            current.copy(fanMode = safeFan, verified = true, statusMessage = null)
        }

    suspend fun setChargingSeparation(
        current: AynHardwareState,
        enabled: Boolean,
        allowRoot: Boolean,
    ): AynHardwareState =
        withContext(Dispatchers.IO) {
            val binder = getPServerBinder()
            val canUseRoot = binder == null && allowRoot && isRootGranted()
            if (binder == null && !canUseRoot) return@withContext current.copy(verified = false, statusMessage = "AYN control unavailable")

            val expected = if (enabled) 1 else 0
            val ok = writeAndVerifyInt(KEY_CHARGING_SEPARATION, expected, binder, canUseRoot)
            if (!ok) {
                return@withContext current.copy(verified = false, statusMessage = "Firmware rejected charging bypass change")
            }
            current.copy(chargingSeparation = enabled, verified = true, statusMessage = null)
        }

    private fun writeAndVerifyInt(
        key: String,
        value: Int,
        binder: IBinder?,
        canUseRoot: Boolean,
    ): Boolean {
        executeCommand("settings put system $key $value", binder, canUseRoot) ?: return false
        return readSystemSettingInt(key, binder, canUseRoot) == value
    }

    private fun readSystemSettingInt(
        key: String,
        binder: IBinder?,
        canUseRoot: Boolean,
    ): Int? {
        val raw = executeCommand("settings get system $key", binder, canUseRoot)?.trim() ?: return null
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
        return raw.toIntOrNull()
    }

    private fun executeCommand(
        cmd: String,
        binder: IBinder?,
        canUseRoot: Boolean,
    ): String? {
        if (binder != null) return execViaPServerBinder(binder, cmd)
        if (!canUseRoot) return null
        return runCatching {
            val result = Shell.cmd(cmd).exec()
            if (result.isSuccess) result.out.joinToString("\n").trim() else null
        }.getOrNull()
    }

    private fun execViaPServerBinder(
        binder: IBinder,
        cmd: String,
    ): String? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(cmd, "1"))
            val transacted = binder.transact(PSERVER_TX_EXEC, data, reply, 0)
            if (!transacted) {
                null
            } else {
                reply
                    .createByteArray()
                    ?.toString(Charsets.UTF_8)
                    ?.trim()
                    .orEmpty()
            }
        } catch (_: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    @SuppressLint("PrivateApi")
    private fun getPServerBinder(): IBinder? =
        runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val method = sm.getDeclaredMethod("getService", String::class.java)
            method.invoke(null, PSERVER_SERVICE_NAME) as? IBinder
        }.getOrNull()

    private fun isRootGranted(): Boolean = runCatching { Shell.isAppGrantedRoot() == true }.getOrDefault(false)
}

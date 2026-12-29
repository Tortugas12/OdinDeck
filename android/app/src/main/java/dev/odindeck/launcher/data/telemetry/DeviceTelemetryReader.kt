package dev.odindeck.launcher.data.telemetry

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

object TelemetryMath {
    private const val MICROAMP_THRESHOLD = 20_000

    fun normalizeCurrentMilliamps(raw: Int): Double {
        val magnitude = abs(raw.toDouble())
        return if (magnitude >= MICROAMP_THRESHOLD) magnitude / 1000.0 else magnitude
    }

    fun computeWatts(
        rawCurrent: Int,
        voltageMv: Int,
    ): Double {
        if (voltageMv <= 0) return 0.0
        val milliamps = normalizeCurrentMilliamps(rawCurrent)
        return (milliamps / 1000.0) * (voltageMv / 1000.0)
    }

    fun parseGpuBusyPercent(raw: String): Int? {
        val tokens = raw.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (tokens.size < 2 || tokens[1] <= 0L) return null
        return ((tokens[0] * 100L) / tokens[1]).toInt().coerceIn(0, 100)
    }

    fun parseSurfaceFlingerFps(lines: List<String>): Float? {
        val timestamps =
            lines
                .drop(1)
                .mapNotNull { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    cols.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L && it != Long.MAX_VALUE }
                }
        if (timestamps.size < 2) return null
        val spanNs = timestamps.last() - timestamps.first()
        if (spanNs <= 0L) return null
        val fps = ((timestamps.size - 1) * 1_000_000_000.0) / spanNs.toDouble()
        return fps.toFloat().coerceIn(0f, 240f)
    }
}

data class DeviceTelemetrySnapshot(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val watts: Double = 0.0,
    val batteryTempC: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val cpuFreqMhz: List<Int> = emptyList(),
    val fps: Float? = null,
    val gpuLoadPercent: Int? = null,
    val gpuFreqMhz: Int? = null,
    val elevatedActive: Boolean = false,
    val statusNote: String? = null,
)

@Singleton
class DeviceTelemetryReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val rootAdapter: RootLibsuAdapter,
        private val shizukuAdapter: ShizukuAdapter,
    ) {
        suspend fun readSnapshot(
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ): DeviceTelemetrySnapshot =
            withContext(Dispatchers.IO) {
                val batteryInfo = readBatteryInfo()
                val memoryInfo = readMemoryMb()
                val cpuFreqs = readCpuFrequenciesMhz()
                val rootOk = allowRoot && rootAdapter.isAvailable()
                val shizukuOk = allowShizuku && shizukuAdapter.isAvailable()
                val elevated =
                    if (rootOk || shizukuOk) {
                        readElevatedMetrics(useRoot = rootOk)
                    } else {
                        ElevatedMetrics()
                    }
                DeviceTelemetrySnapshot(
                    batteryPercent = batteryInfo.percent,
                    isCharging = batteryInfo.isCharging,
                    watts = batteryInfo.watts,
                    batteryTempC = batteryInfo.tempC,
                    ramUsedMb = memoryInfo.first,
                    ramTotalMb = memoryInfo.second,
                    cpuFreqMhz = cpuFreqs,
                    fps = elevated.fps,
                    gpuLoadPercent = elevated.gpuLoadPercent,
                    gpuFreqMhz = elevated.gpuFreqMhz,
                    elevatedActive = rootOk || shizukuOk,
                    statusNote = elevated.note,
                )
            }

        private fun readBatteryInfo(): BatteryInfo = readBatteryInfoForContext(context)

        private fun readMemoryMb(): Pair<Long, Long> {
            val am = context.getSystemService(ActivityManager::class.java) ?: return 0L to 0L
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val totalMb = info.totalMem / BYTES_PER_MB
            val usedMb = ((info.totalMem - info.availMem).coerceAtLeast(0L)) / BYTES_PER_MB
            return usedMb to totalMb
        }

        private fun readCpuFrequenciesMhz(): List<Int> {
            val freqs = mutableListOf<Int>()
            for (core in 0 until MAX_CPU_CORES) {
                val file = File("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
                val khz =
                    runCatching {
                        if (file.exists() && file.canRead()) file.readText().trim().toIntOrNull() else null
                    }.getOrNull()
                if (khz != null && khz > 0) {
                    freqs += khz / 1000
                }
            }
            return freqs
        }

        private fun readElevatedMetrics(useRoot: Boolean): ElevatedMetrics {
            val gpuBusyRaw =
                readSysfsOrRoot(
                    path = "/sys/class/kgsl/kgsl-3d0/gpubusy",
                    useRoot = useRoot,
                )
            val gpuClkRaw =
                readSysfsOrRoot(
                    path = "/sys/class/kgsl/kgsl-3d0/gpuclk",
                    useRoot = useRoot,
                )
            val fps =
                if (useRoot) {
                    runCatching {
                        val shellResult = Shell.cmd("dumpsys SurfaceFlinger --latency").exec()
                        TelemetryMath.parseSurfaceFlingerFps(shellResult.out)
                    }.getOrNull()
                } else {
                    null
                }
            val gpuLoad = gpuBusyRaw?.let(TelemetryMath::parseGpuBusyPercent)
            val gpuFreqMhz = gpuClkRaw?.trim()?.toLongOrNull()?.let { (it / 1_000_000L).toInt() }
            val note = if (useRoot) "Root telemetry active" else "Shizuku active (root needed for SurfaceFlinger FPS)"
            return ElevatedMetrics(fps = fps, gpuLoadPercent = gpuLoad, gpuFreqMhz = gpuFreqMhz, note = note)
        }

        private fun readSysfsOrRoot(
            path: String,
            useRoot: Boolean,
        ): String? =
            runCatching {
                val file = File(path)
                when {
                    file.exists() && file.canRead() -> file.readText()
                    useRoot -> {
                        val result = Shell.cmd("cat $path").exec()
                        result.out.firstOrNull()
                    }
                    else -> null
                }
            }.getOrNull()

        private data class BatteryInfo(
            val percent: Int,
            val isCharging: Boolean,
            val watts: Double,
            val tempC: Float,
        )

        private data class ElevatedMetrics(
            val fps: Float? = null,
            val gpuLoadPercent: Int? = null,
            val gpuFreqMhz: Int? = null,
            val note: String? = null,
        )

        companion object {
            private const val BYTES_PER_MB = 1024L * 1024L
            private const val MAX_CPU_CORES = 8

            fun readQuickBatterySnapshot(context: Context): DeviceTelemetrySnapshot {
                val info = readBatteryInfoForContext(context)
                return DeviceTelemetrySnapshot(
                    batteryPercent = info.percent,
                    isCharging = info.isCharging,
                    watts = info.watts,
                    batteryTempC = info.tempC,
                )
            }

            private fun readBatteryInfoForContext(context: Context): BatteryInfo {
                val bm = context.getSystemService(BatteryManager::class.java)
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val percent =
                    bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
                        ?: intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val status =
                    bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
                        ?: intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val isCharging =
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
                val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
                return BatteryInfo(
                    percent = percent,
                    isCharging = isCharging,
                    watts = TelemetryMath.computeWatts(rawCurrent, voltageMv),
                    tempC = tempTenths / 10f,
                )
            }
        }
    }

package dev.odindeck.launcher.core.plugin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.plugin.ExternalPluginJson
import dev.odindeck.plugin.ExternalPluginManifestDto
import dev.odindeck.plugin.ExternalPluginProtocol
import dev.odindeck.plugin.IOdinDeckPlugin
import dev.odindeck.plugin.IOdinDeckPluginCallback
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.PluginLifecycleEventDto
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrLiveImuSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ExternalPluginBridge"

/** Structured lifecycle status for a discovered Tier 2 external plugin. */
enum class ExternalPluginStatus {
    DISCOVERED,
    BINDING,
    BOUND,
    DISCONNECTED,
    DISABLED,
    ERROR,
}

data class DiscoveredExternalPlugin(
    val packageName: String,
    val serviceClassName: String,
    val manifest: ExternalPluginManifestDto,
    val status: ExternalPluginStatus = ExternalPluginStatus.DISCOVERED,
    val lastError: String? = null,
) {
    val isBound: Boolean get() = status == ExternalPluginStatus.BOUND
}

/** Pure parsing and decision helpers (no Android framework calls) so they stay JVM-testable. */
object ExternalPluginParsing {
    fun parseManifest(raw: String): Result<ExternalPluginManifestDto> =
        runCatching {
            ExternalPluginJson.json.decodeFromString(ExternalPluginManifestDto.serializer(), raw).also {
                require(it.id.isNotBlank() && it.name.isNotBlank()) { "Plugin manifest must specify id and name." }
            }
        }

    fun parseXrState(raw: String): Result<XrDeviceStateDto> =
        runCatching { ExternalPluginJson.json.decodeFromString(XrDeviceStateDto.serializer(), raw) }

    fun placeholderManifest(
        packageName: String,
        label: String,
        versionName: String,
        metaPluginId: String?,
    ): ExternalPluginManifestDto =
        ExternalPluginManifestDto(
            id = metaPluginId?.takeIf { it.isNotBlank() } ?: packageName,
            name = label.ifBlank { packageName },
            versionName = versionName,
            summary = "External APK plugin ($packageName)",
            category = "External",
            capabilities = emptySet(),
        )

    fun isProtocolCompatible(remoteVersion: Int): Boolean = remoteVersion == ExternalPluginProtocol.PROTOCOL_VERSION
}

/** Tracks active Settings diagnostic subscribers so 20 Hz IMU IPC is enabled only when needed. */
internal class ImuTelemetryDemandTracker {
    private var activeConsumers: Int = 0

    val isEnabled: Boolean get() = activeConsumers > 0

    /** Returns the new desired enabled state if a transition occurred, or null if unchanged. */
    fun setEnabled(enabled: Boolean): Boolean? {
        val wasEnabled = isEnabled
        activeConsumers = if (enabled) activeConsumers + 1 else (activeConsumers - 1).coerceAtLeast(0)
        val nowEnabled = isEnabled
        return if (nowEnabled != wasEnabled) nowEnabled else null
    }

    fun reset() {
        activeConsumers = 0
    }
}

@Singleton
class ExternalPluginBridge
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val themePackRepository: ThemePackRepository,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val _plugins = MutableStateFlow<List<DiscoveredExternalPlugin>>(emptyList())
        private val _xrState = MutableStateFlow<XrDeviceStateDto?>(null)
        private val _liveImuSample = MutableStateFlow<XrLiveImuSample?>(null)
        private val connections = java.util.concurrent.ConcurrentHashMap<String, PluginConnection>()
        private val imuTelemetryLock = Any()
        private val imuTelemetryDemand = ImuTelemetryDemandTracker()
        private var prefsJob: Job? = null

        @Volatile
        private var disabledIds: Set<String> = emptySet()

        @Volatile
        private var xrSourcePackage: String? = null

        val plugins: StateFlow<List<DiscoveredExternalPlugin>> = _plugins.asStateFlow()
        val xrState: StateFlow<XrDeviceStateDto?> = _xrState.asStateFlow()
        val liveImuSample: StateFlow<XrLiveImuSample?> = _liveImuSample.asStateFlow()

        private class PluginConnection(
            val connection: ServiceConnection,
            @Volatile var binder: IOdinDeckPlugin? = null,
        )

        fun start() {
            if (prefsJob != null) return
            prefsJob =
                scope.launch {
                    themePackRepository
                        .observePreferences()
                        .map { it.disabledExternalPluginIds }
                        .distinctUntilChanged()
                        .collect { disabled ->
                            disabledIds = disabled
                            reconcile()
                        }
                }
        }

        fun stop() {
            prefsJob?.cancel()
            prefsJob = null
            synchronized(imuTelemetryLock) { imuTelemetryDemand.reset() }
            connections.keys.toList().forEach(::unbind)
            _xrState.value = null
            _liveImuSample.value = null
            xrSourcePackage = null
        }

        fun setImuTelemetryEnabled(enabled: Boolean) {
            val transition = synchronized(imuTelemetryLock) { imuTelemetryDemand.setEnabled(enabled) } ?: return
            if (!transition) {
                _liveImuSample.value = null
            }
            scope.launch(Dispatchers.IO) {
                sendXrCommand(XrCommandDto(XrCommandDto.SET_IMU_TELEMETRY_ENABLED, boolValue = transition))
            }
        }

        fun refresh() = reconcile()

        private fun discover(): List<DiscoveredExternalPlugin> {
            val pm = context.packageManager
            val intent = Intent(ExternalPluginProtocol.ACTION_ODINDECK_PLUGIN)
            val resolved: List<ResolveInfo> =
                runCatching { pm.queryIntentServices(intent, PackageManager.GET_META_DATA) }
                    .onFailure { Log.w(TAG, "Plugin discovery failed", it) }
                    .getOrDefault(emptyList())
            return resolved.mapNotNull { info ->
                val service = info.serviceInfo ?: return@mapNotNull null
                val pkg = service.packageName
                if (!isTrustedPluginPackage(pm, context.packageName, pkg)) {
                    Log.w(TAG, "Skipping untrusted plugin package $pkg")
                    return@mapNotNull null
                }
                val existing =
                    _plugins.value.firstOrNull {
                        pluginComponentKey(it.packageName, it.serviceClassName) == pluginComponentKey(pkg, service.name)
                    }
                val versionName =
                    runCatching { pm.getPackageInfo(pkg, 0).versionName.orEmpty() }.getOrDefault("")
                val placeholder =
                    ExternalPluginParsing.placeholderManifest(
                        packageName = pkg,
                        label = info.loadLabel(pm).toString(),
                        versionName = versionName,
                        metaPluginId = service.metaData?.getString(ExternalPluginProtocol.META_PLUGIN_ID),
                    )
                DiscoveredExternalPlugin(
                    packageName = pkg,
                    serviceClassName = service.name,
                    manifest = existing?.manifest?.takeIf { it.id == placeholder.id || existing.isBound } ?: placeholder,
                    status = existing?.status ?: ExternalPluginStatus.DISCOVERED,
                    lastError = existing?.lastError,
                )
            }
        }

        private fun reconcile() {
            val discovered = discover()
            val installed = discovered.map { it.packageName }.toSet()
            connections.keys.filter { it !in installed }.forEach(::unbind)
            _plugins.value = discovered
            discovered.forEach { plugin ->
                val enabled = plugin.manifest.id !in disabledIds
                val connected = connections.containsKey(plugin.packageName)
                when {
                    enabled && !connected -> bind(plugin)
                    !enabled && connected -> {
                        unbind(plugin.packageName)
                        updatePlugin(plugin.packageName) { it.copy(status = ExternalPluginStatus.DISABLED, lastError = null) }
                    }
                    !enabled -> updatePlugin(plugin.packageName) { it.copy(status = ExternalPluginStatus.DISABLED) }
                }
            }
        }

        private fun updatePlugin(
            packageName: String,
            transform: (DiscoveredExternalPlugin) -> DiscoveredExternalPlugin,
        ) {
            _plugins.update { list -> list.map { if (it.packageName == packageName) transform(it) else it } }
        }

        private fun bind(plugin: DiscoveredExternalPlugin) {
            val pkg = plugin.packageName
            val connection =
                object : ServiceConnection {
                    override fun onServiceConnected(
                        name: ComponentName,
                        service: IBinder,
                    ) {
                        val binder = IOdinDeckPlugin.Stub.asInterface(service)
                        connections[pkg]?.binder = binder
                        scope.launch(Dispatchers.IO) { handshake(pkg, binder) }
                    }

                    override fun onServiceDisconnected(name: ComponentName) {
                        connections[pkg]?.binder = null
                        clearXrIfSource(pkg)
                        updatePlugin(pkg) { it.copy(status = ExternalPluginStatus.DISCONNECTED) }
                    }

                    override fun onBindingDied(name: ComponentName) {
                        unbind(pkg)
                        updatePlugin(pkg) { it.copy(status = ExternalPluginStatus.DISCONNECTED) }
                        scope.launch { reconcile() }
                    }

                    override fun onNullBinding(name: ComponentName) {
                        unbind(pkg)
                        updatePlugin(pkg) {
                            it.copy(status = ExternalPluginStatus.ERROR, lastError = "Plugin service returned no binder.")
                        }
                    }
                }
            val intent =
                Intent(ExternalPluginProtocol.ACTION_ODINDECK_PLUGIN).apply {
                    component = ComponentName(pkg, plugin.serviceClassName)
                }
            connections[pkg] = PluginConnection(connection)
            updatePlugin(pkg) { it.copy(status = ExternalPluginStatus.BINDING, lastError = null) }
            val bound =
                try {
                    context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Bind denied for $pkg", e)
                    failBind(pkg, "Bind denied: ${e.message}")
                    return
                }
            if (!bound) failBind(pkg, "Service could not be bound.")
        }

        private fun failBind(
            pkg: String,
            message: String,
        ) {
            unbind(pkg)
            updatePlugin(pkg) { it.copy(status = ExternalPluginStatus.ERROR, lastError = message) }
        }

        private fun unbind(pkg: String) {
            val entry = connections.remove(pkg) ?: return
            val callback = synchronized(callbacks) { callbacks.remove(pkg) }
            runCatching {
                if (callback != null) {
                    entry.binder
                        ?.asBinder()
                        ?.takeIf { it.isBinderAlive }
                        ?.let { entry.binder?.unregisterCallback(callback) }
                }
            }.onFailure { Log.w(TAG, "unregisterCallback failed for $pkg", it) }
            runCatching { context.unbindService(entry.connection) }
                .onFailure { Log.w(TAG, "unbindService failed for $pkg", it) }
            clearXrIfSource(pkg)
        }

        private val callbacks = mutableMapOf<String, IOdinDeckPluginCallback.Stub>()

        private fun callbackFor(pkg: String): IOdinDeckPluginCallback.Stub =
            synchronized(callbacks) {
                callbacks.getOrPut(pkg) {
                    object : IOdinDeckPluginCallback.Stub() {
                        override fun onPluginStateChanged(
                            pluginId: String?,
                            stateJson: String?,
                        ) {
                            val raw = stateJson ?: return
                            ExternalPluginParsing
                                .parseXrState(raw)
                                .onSuccess {
                                    xrSourcePackage = pkg
                                    _xrState.value = it
                                    if (!it.isConnected) {
                                        _liveImuSample.value = null
                                    }
                                }.onFailure { Log.w(TAG, "Bad state payload from $pkg", it) }
                        }

                        override fun onImuPitchUpdated(
                            pluginId: String?,
                            pitchDegrees: Float,
                            timestampMs: Long,
                        ) {
                            recordImuSample(XrLiveImuSample(pitchDegrees = pitchDegrees, timestampMs = timestampMs))
                        }

                        override fun onImuAxesUpdated(
                            pluginId: String?,
                            pitchDegrees: Float,
                            accelX: Float,
                            accelY: Float,
                            accelZ: Float,
                            timestampMs: Long,
                        ) {
                            recordImuSample(
                                XrLiveImuSample(
                                    pitchDegrees = pitchDegrees,
                                    accelX = accelX,
                                    accelY = accelY,
                                    accelZ = accelZ,
                                    timestampMs = timestampMs,
                                ),
                            )
                        }

                        override fun onPluginError(
                            pluginId: String?,
                            errorMessage: String?,
                        ) {
                            updatePlugin(pkg) { it.copy(lastError = errorMessage) }
                        }
                    }
                }
            }

        private fun recordImuSample(sample: XrLiveImuSample) {
            _liveImuSample.value = sample
            if (_xrState.value?.imuSampleReceived != true) {
                _xrState.update { current ->
                    current?.copy(lastPitchDegrees = sample.pitchDegrees, imuSampleReceived = true)
                }
            }
        }

        private fun handshake(
            pkg: String,
            binder: IOdinDeckPlugin,
        ) {
            try {
                val remoteVersion = binder.protocolVersion
                if (!ExternalPluginParsing.isProtocolCompatible(remoteVersion)) {
                    updatePlugin(pkg) {
                        it.copy(status = ExternalPluginStatus.ERROR, lastError = "Unsupported protocol version $remoteVersion.")
                    }
                    return
                }
                val manifest = ExternalPluginParsing.parseManifest(binder.manifestJson).getOrThrow()
                binder.registerCallback(callbackFor(pkg))
                updatePlugin(pkg) { it.copy(manifest = manifest, status = ExternalPluginStatus.BOUND, lastError = null) }
                if (manifest.id in disabledIds) {
                    scope.launch { reconcile() }
                    return
                }
                val result = executeOn(binder, XrCommandDto(XrCommandDto.GET_XR_STATE))
                result.xrState?.let {
                    xrSourcePackage = pkg
                    _xrState.value = it
                }
                val shouldStreamImu = synchronized(imuTelemetryLock) { imuTelemetryDemand.isEnabled }
                if (shouldStreamImu && manifest.supportsXrDisplay) {
                    executeOn(binder, XrCommandDto(XrCommandDto.SET_IMU_TELEMETRY_ENABLED, boolValue = true))
                }
            } catch (e: DeadObjectException) {
                recordFailure(pkg, e)
            } catch (e: RemoteException) {
                recordFailure(pkg, e)
            } catch (e: SecurityException) {
                recordFailure(pkg, e)
            } catch (e: SerializationException) {
                recordFailure(pkg, e)
            } catch (e: IllegalArgumentException) {
                recordFailure(pkg, e)
            }
        }

        private fun recordFailure(
            pkg: String,
            error: Exception,
        ) {
            Log.w(TAG, "Plugin $pkg failed", error)
            updatePlugin(pkg) { it.copy(status = ExternalPluginStatus.ERROR, lastError = error.message ?: error.javaClass.simpleName) }
        }

        private fun clearXrIfSource(pkg: String) {
            if (xrSourcePackage == pkg) {
                xrSourcePackage = null
                _xrState.value = null
                _liveImuSample.value = null
            }
        }

        private fun executeOn(
            binder: IOdinDeckPlugin,
            command: XrCommandDto,
        ): PluginCommandResultDto {
            val raw = binder.executeCommandJson(ExternalPluginJson.json.encodeToString(XrCommandDto.serializer(), command))
            return ExternalPluginJson.json.decodeFromString(PluginCommandResultDto.serializer(), raw)
        }

        private fun boundXrBinder(): Pair<String, IOdinDeckPlugin>? {
            val plugin =
                _plugins.value.firstOrNull { it.isBound && it.manifest.supportsXrDisplay && it.manifest.id !in disabledIds }
                    ?: return null
            val binder = connections[plugin.packageName]?.binder ?: return null
            return plugin.packageName to binder
        }

        suspend fun sendXrCommand(command: XrCommandDto): PluginCommandResultDto =
            withContext(Dispatchers.IO) {
                val (pkg, binder) =
                    boundXrBinder()
                        ?: return@withContext PluginCommandResultDto(ok = false, message = "No XR plugin bound.")
                try {
                    executeOn(binder, command).also { result ->
                        result.xrState?.let {
                            xrSourcePackage = pkg
                            _xrState.value = it
                        }
                    }
                } catch (e: DeadObjectException) {
                    failCommand(pkg, e)
                } catch (e: RemoteException) {
                    failCommand(pkg, e)
                } catch (e: SecurityException) {
                    failCommand(pkg, e)
                } catch (e: SerializationException) {
                    failCommand(pkg, e)
                }
            }

        private fun failCommand(
            pkg: String,
            error: Exception,
        ): PluginCommandResultDto {
            recordFailure(pkg, error)
            return PluginCommandResultDto(ok = false, message = error.message ?: error.javaClass.simpleName)
        }

        fun onGameLaunched(
            game: GameItem,
            targetPackage: String?,
            launchIn3dSbs: Boolean,
            ultraWideRequested: Boolean,
        ) = dispatchLifecycle(
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                gameId = game.id,
                platformSlug = game.platformSlug,
                packageName = targetPackage,
                launchIn3dSbs = launchIn3dSbs,
                ultraWideRequested = ultraWideRequested,
            ),
        )

        fun onGameExited() = dispatchLifecycle(PluginLifecycleEventDto(eventType = PluginLifecycleEventDto.GAME_EXITED))

        private fun dispatchLifecycle(event: PluginLifecycleEventDto) {
            val targets =
                _plugins.value
                    .filter { it.isBound && it.manifest.id !in disabledIds }
                    .mapNotNull { plugin -> connections[plugin.packageName]?.binder?.let { plugin.packageName to it } }
            if (targets.isEmpty()) return
            val payload = ExternalPluginJson.json.encodeToString(PluginLifecycleEventDto.serializer(), event)
            scope.launch(Dispatchers.IO) {
                targets.forEach { (pkg, binder) ->
                    try {
                        binder.onLifecycleEventJson(payload)
                    } catch (e: DeadObjectException) {
                        recordFailure(pkg, e)
                    } catch (e: RemoteException) {
                        recordFailure(pkg, e)
                    } catch (e: SecurityException) {
                        recordFailure(pkg, e)
                    }
                }
            }
        }
    }

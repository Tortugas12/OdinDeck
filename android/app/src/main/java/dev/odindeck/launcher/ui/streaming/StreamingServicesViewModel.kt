package dev.odindeck.launcher.ui.streaming

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.ArtemisLauncher
import dev.odindeck.launcher.data.pc.PcStreamingClientRegistry
import dev.odindeck.launcher.data.pc.PcStreamingClientUiState
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel
class StreamingServicesViewModel
    @Inject
    constructor(
        private val registry: StreamingServicesRegistry,
        private val apolloClient: ApolloAdminClient,
        private val artemisLauncher: ArtemisLauncher,
    ) : ViewModel() {
        private val _services = MutableStateFlow<List<ResolvedStreamingService>>(emptyList())
        val services: StateFlow<List<ResolvedStreamingService>> = _services.asStateFlow()

        private val _pcStreamingClientState = MutableStateFlow(PcStreamingClientUiState())
        val pcStreamingClientState: StateFlow<PcStreamingClientUiState> = _pcStreamingClientState.asStateFlow()

        /** One at a time, so a refresh that began before a new choice cannot put the old one back. */
        private val refreshMutex = Mutex()

        private val _isRefreshing = MutableStateFlow(false)
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

        init {
            refresh()
        }

        fun refresh() {
            viewModelScope.launch(Dispatchers.IO) {
                _isRefreshing.value = true
                try {
                    refreshMutex.withLock { loadClientsAndServices() }
                } finally {
                    _isRefreshing.value = false
                }
            }
        }

        private suspend fun loadClientsAndServices() {
            val extra = apolloClient.getExtraConfig()
            val resolution = artemisLauncher.resolveActiveClient(extra)
            _pcStreamingClientState.value =
                PcStreamingClientUiState(
                    selectedClientId = extra.pcStreamingClientId.trim().ifBlank { PcStreamingClientRegistry.CLIENT_AUTO },
                    installedClients = artemisLauncher.detectInstalledClients(extra.artemisPackageOverride),
                    autoClient = artemisLauncher.resolveAutoClient(extra),
                    resolution = resolution,
                )
            _services.value = registry.resolveServices(activePcClient = resolution)
        }

        fun selectPcStreamingClient(clientId: String) {
            viewModelScope.launch(Dispatchers.IO) {
                apolloClient.setPcStreamingClientId(clientId)
                refresh()
            }
        }

        fun launchService(
            service: ResolvedStreamingService,
            onLaunchIntent: (Intent) -> Unit,
            onBanner: (message: String, isError: Boolean) -> Unit,
        ) {
            val launchIntent = registry.buildLaunchIntent(service)
            if (launchIntent != null) {
                onLaunchIntent(launchIntent)
                return
            }
            onBanner(
                "${service.spec.displayName} is not installed — install it from Google Play to launch.",
                false,
            )
            runCatching { onLaunchIntent(registry.buildStoreIntent(service)) }
        }
    }

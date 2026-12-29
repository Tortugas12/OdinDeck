package dev.odindeck.launcher.ui.streaming

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StreamingServicesViewModel
    @Inject
    constructor(
        private val registry: StreamingServicesRegistry,
    ) : ViewModel() {
        private val _services = MutableStateFlow<List<ResolvedStreamingService>>(emptyList())
        val services: StateFlow<List<ResolvedStreamingService>> = _services.asStateFlow()

        private val _isRefreshing = MutableStateFlow(false)
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

        init {
            refresh()
        }

        fun refresh() {
            viewModelScope.launch(Dispatchers.IO) {
                _isRefreshing.value = true
                try {
                    _services.value = registry.resolveServices()
                } finally {
                    _isRefreshing.value = false
                }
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

package dev.odindeck.launcher.data.jellyfin

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JellyfinPlaybackSessionStore
    @Inject
    constructor() {
        private val _activePlaybackPlan = MutableStateFlow<JellyfinPlaybackPlan?>(null)
        val activePlaybackPlan: StateFlow<JellyfinPlaybackPlan?> = _activePlaybackPlan.asStateFlow()

        private val _activePlaybackItem = MutableStateFlow<JellyfinMediaItem?>(null)
        val activePlaybackItem: StateFlow<JellyfinMediaItem?> = _activePlaybackItem.asStateFlow()

        fun startSession(
            plan: JellyfinPlaybackPlan,
            item: JellyfinMediaItem,
        ) {
            _activePlaybackItem.value = item
            _activePlaybackPlan.value = plan
        }

        fun clearSession() {
            _activePlaybackPlan.value = null
            _activePlaybackItem.value = null
        }
    }

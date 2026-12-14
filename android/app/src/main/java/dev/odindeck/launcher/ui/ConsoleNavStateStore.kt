package dev.odindeck.launcher.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-scoped navigation state store so switching displays
 * (`MainActivity` <-> `ExternalMainActivity` or display ID handoffs)
 * preserves the active tab and per-tab destination stacks.
 */
@Singleton
class ConsoleNavStateStore
    @Inject
    constructor() {
        private val mutableState = MutableStateFlow<ConsoleNavState?>(null)
        val state: StateFlow<ConsoleNavState?> = mutableState.asStateFlow()

        fun currentOrNull(): ConsoleNavState? = mutableState.value

        fun update(navState: ConsoleNavState) {
            if (mutableState.value != navState) {
                mutableState.value = navState
            }
        }

        fun resolveOrInit(initialProvider: () -> ConsoleNavState): ConsoleNavState =
            mutableState.value ?: initialProvider().also { mutableState.value = it }

        fun clear() {
            mutableState.value = null
        }
    }

package dev.odindeck.launcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.data.romm.BiosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BiosViewModel
    @Inject
    constructor(
        private val biosRepository: BiosRepository,
    ) : ViewModel() {
        private val _items = MutableStateFlow<List<BiosFileItem>>(emptyList())
        val items: StateFlow<List<BiosFileItem>> = _items.asStateFlow()

        private val _selectedPlatform = MutableStateFlow<String?>(null)
        val selectedPlatform: StateFlow<String?> = _selectedPlatform.asStateFlow()

        private val _isLoading = MutableStateFlow(false)
        val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

        private val _downloadingIds = MutableStateFlow<Set<Long>>(emptySet())
        val downloadingIds: StateFlow<Set<Long>> = _downloadingIds.asStateFlow()

        private val _errorMessage = MutableStateFlow<String?>(null)
        val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

        private val _statusBanner = MutableStateFlow<StatusBanner?>(null)
        val statusBanner: StateFlow<StatusBanner?> = _statusBanner.asStateFlow()

        fun refresh() {
            viewModelScope.launch(Dispatchers.IO) {
                _isLoading.value = true
                _errorMessage.value = null
                biosRepository
                    .fetchBiosFiles()
                    .onSuccess { list -> _items.value = list }
                    .onFailure { err -> _errorMessage.value = ErrorUnwrapper.unwrap(err).message }
                _isLoading.value = false
            }
        }

        fun selectPlatform(platformName: String?) {
            _selectedPlatform.value = platformName
        }

        fun downloadBios(item: BiosFileItem) {
            viewModelScope.launch(Dispatchers.IO) {
                _downloadingIds.update { it + item.id }
                biosRepository
                    .downloadBiosFile(item)
                    .onSuccess {
                        _statusBanner.value = StatusBanner(id = System.nanoTime(), message = "Downloaded ${item.fileName}")
                        refresh()
                    }.onFailure { err ->
                        _statusBanner.value =
                            StatusBanner(
                                id = System.nanoTime(),
                                message = ErrorUnwrapper.unwrap(err).message,
                                isError = true,
                            )
                    }
                _downloadingIds.update { it - item.id }
            }
        }

        fun deleteLocalBios(item: BiosFileItem) {
            viewModelScope.launch(Dispatchers.IO) {
                val ok = biosRepository.deleteLocalBiosFile(item)
                _statusBanner.value =
                    StatusBanner(
                        id = System.nanoTime(),
                        message = if (ok) "Deleted local ${item.fileName}" else "Could not delete ${item.fileName}",
                        isError = !ok,
                    )
                refresh()
            }
        }

        fun clearBanner() {
            _statusBanner.value = null
        }
    }

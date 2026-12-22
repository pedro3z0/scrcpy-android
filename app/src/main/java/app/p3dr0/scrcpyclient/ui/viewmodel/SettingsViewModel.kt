package app.p3dr0.scrcpyclient.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.p3dr0.scrcpyclient.data.repository.ConnectionHistoryRepository
import app.p3dr0.scrcpyclient.data.repository.SavedConnection
import app.p3dr0.scrcpyclient.data.repository.SettingsRepository
import app.p3dr0.scrcpyclient.data.repository.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Settings screen.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val historyRepository: ConnectionHistoryRepository
) : ViewModel() {
    
    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )
    
    val history: StateFlow<List<SavedConnection>> = historyRepository.connections
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    
    private val _selectedAdbMethod = MutableStateFlow("Auto")
    val selectedAdbMethod: StateFlow<String> = _selectedAdbMethod.asStateFlow()
    
    fun updateMaxSize(value: Int) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveVideoSettings(value, current.videoBitrate, current.maxFps)
        }
    }
    
    fun updateVideoBitrate(value: Int) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveVideoSettings(current.maxSize, value, current.maxFps)
        }
    }
    
    fun updateMaxFps(value: Int) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveVideoSettings(current.maxSize, current.videoBitrate, value)
        }
    }
    
    fun updateEnableAudio(enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveAudioSettings(enabled, current.audioDup, current.audioBufferMs)
        }
    }
    
    fun updateAudioDup(enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveAudioSettings(current.enableAudio, enabled, current.audioBufferMs)
        }
    }
    
    fun updateAudioBuffer(value: Int) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveAudioSettings(current.enableAudio, current.audioDup, value)
        }
    }
    
    fun updateShowTouchFeedback(enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveDisplaySettings(enabled, current.stayAwake)
        }
    }
    
    fun updateKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.saveDisplaySettings(current.showTouches, enabled)
        }
    }
    
    fun updateAdbMethod(method: String) {
        _selectedAdbMethod.value = method
    }
    
    fun updateSettings(newSettings: UserSettings) {
        viewModelScope.launch {
            settingsRepository.updateSettings(newSettings)
        }
    }
    
    fun removeFromHistory(connection: SavedConnection) {
        viewModelScope.launch {
            historyRepository.removeConnection(connection.host, connection.port)
        }
    }
    
    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
        }
    }
    
    fun resetToDefaults() {
        viewModelScope.launch {
            settingsRepository.updateSettings(UserSettings())
            _selectedAdbMethod.value = "Auto"
        }
    }
}


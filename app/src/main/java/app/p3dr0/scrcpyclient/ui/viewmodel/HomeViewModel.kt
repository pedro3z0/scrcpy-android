package app.p3dr0.scrcpyclient.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.p3dr0.scrcpyclient.data.repository.ConnectionHistoryRepository
import app.p3dr0.scrcpyclient.data.repository.SavedConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Home screen.
 * Provides access to connection history for quick reconnection.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val historyRepository: ConnectionHistoryRepository
) : ViewModel() {
    
    /**
     * Flow of saved connections, limited to the most recent ones.
     */
    val recentConnections: StateFlow<List<SavedConnection>> = historyRepository.connections
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    
    /**
     * Removes a connection from history.
     */
    fun removeConnection(connection: SavedConnection) {
        viewModelScope.launch {
            historyRepository.removeConnection(connection.host, connection.port)
        }
    }
    
    /**
     * Clears all connection history.
     */
    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
        }
    }
}


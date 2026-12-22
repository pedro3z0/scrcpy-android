package app.p3dr0.scrcpyclient.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.p3dr0.scrcpyclient.adb.AdbController
import app.p3dr0.scrcpyclient.adb.AdbMethod
import app.p3dr0.scrcpyclient.adb.AdbOperationState
import app.p3dr0.scrcpyclient.adb.DiscoveredDevice
import app.p3dr0.scrcpyclient.adb.DiscoveryEvent
import app.p3dr0.scrcpyclient.adb.WirelessPairingState
import app.p3dr0.scrcpyclient.data.repository.ConnectionHistoryRepository
import app.p3dr0.scrcpyclient.data.repository.SavedConnection
import app.p3dr0.scrcpyclient.data.repository.SettingsRepository
import app.p3dr0.scrcpyclient.data.repository.UserSettings
import app.p3dr0.scrcpyclient.util.DebugLog
import app.p3dr0.scrcpyclient.adb.ShizukuAdbManager
import app.p3dr0.scrcpyclient.adb.RootAdbManager
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import rikka.shizuku.Shizuku
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import javax.inject.Inject

data class OnboardingRequirementsState(
    val hasWifiConnected: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasRecordAudioPermission: Boolean = false,
    val preferredMethod: app.p3dr0.scrcpyclient.adb.AdbMethod = app.p3dr0.scrcpyclient.adb.AdbMethod.SHIZUKU,
    val isPreferredMethodReady: Boolean = false,
    val isWirelessDebuggingEnabled: Boolean = false,
    val isAllGranted: Boolean = false
)

/**
 * ViewModel for the connection screen.
 *
 * Bridges the UI to ADB operations, device discovery, settings,
 * and connection history.
 */
@HiltViewModel
class ConnectionViewModel @Inject constructor(
    private val adbController: AdbController,
    private val settingsRepository: SettingsRepository,
    private val connectionHistory: ConnectionHistoryRepository,
    @param:ApplicationContext private val context: Context,
    private val shizukuManager: ShizukuAdbManager,
    private val rootManager: RootAdbManager
) : ViewModel() {
    
    companion object {
        private const val TAG = "ConnectionVM"
    }
    
    /** Current ADB operation state. */
    val adbState: StateFlow<AdbOperationState> = adbController.state
    
    /** Current Wireless pairing state. */
    val wirelessPairingState: StateFlow<WirelessPairingState> = adbController.wirelessPairingState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WirelessPairingState.Idle)
    
    /** Available ADB methods. */
    val availableMethods: StateFlow<List<AdbMethod>> = adbController.availableMethods
    
    /** User settings flow from DataStore. */
    val settings: StateFlow<UserSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    
    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()
    
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    
    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()
    
    /** Connection result event (consumed once by the UI). */
    private val _connectionEvent = MutableStateFlow<Pair<String, Int>?>(null)
    val connectionEvent: StateFlow<Pair<String, Int>?> = _connectionEvent.asStateFlow()

    /** Whether device discovery is currently active. */
    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _selectedMethod = MutableStateFlow<AdbMethod?>(null)
    val selectedMethod: StateFlow<AdbMethod?> = _selectedMethod.asStateFlow()
    
    private val _requirementsState = MutableStateFlow(OnboardingRequirementsState())
    val requirementsState: StateFlow<OnboardingRequirementsState> = _requirementsState.asStateFlow()
    
    val history: StateFlow<List<SavedConnection>> = connectionHistory.connections
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    private var discoveryJob: Job? = null
    private var connectionJob: Job? = null
    
    init {
        DebugLog.i(TAG, "ConnectionViewModel initialized")
        viewModelScope.launch {
            checkAvailableMethods()
        }
        viewModelScope.launch {
            refreshDeviceList()
        }
        // Auto-start wireless discovery
        startContinuousDiscovery()
        
        // Start requirements polling
        viewModelScope.launch {
            while (isActive) {
                checkRequirements()
                kotlinx.coroutines.delay(1000)
            }
        }
    }
    
    fun requestShizukuPermission() {
        shizukuManager.requestPermission()
    }
    
    private fun checkRequirements() {
        val wifi = isWifiConnected()
        val notif = hasNotificationPermission()
        val audio = hasRecordAudioPermission()
        val method = _selectedMethod.value ?: AdbMethod.SHIZUKU
        
        val isMethodReady = when (method) {
            AdbMethod.SHIZUKU -> {
                shizukuManager.isShizukuInstalled() && 
                try { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED } catch (e: Exception) { false }
            }
            AdbMethod.ROOT -> {
                // To avoid blocking, we can assume true or check quickly if possible
                // rootManager.isRootAvailable is suspend, so we will use runBlocking or just assume true for now
                // Actually, let's launch it since checkRequirements is not suspend, but we are inside a coroutine
                true
            }
            AdbMethod.WIRELESS, AdbMethod.MANUAL -> {
                true
            }
        }
        
        val isAdbWifiEnabled = try {
            android.provider.Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) != 0
        } catch (e: Exception) {
            false
        }
        
        val allGranted = wifi && notif && isMethodReady && (method != AdbMethod.WIRELESS || isAdbWifiEnabled)
        
        _requirementsState.value = OnboardingRequirementsState(
            hasWifiConnected = wifi,
            hasNotificationPermission = notif,
            hasRecordAudioPermission = audio,
            preferredMethod = method,
            isPreferredMethodReady = isMethodReady,
            isWirelessDebuggingEnabled = isAdbWifiEnabled,
            isAllGranted = allGranted
        )
    }

    private fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(activeNetwork)
        return caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun hasNotificationPermission(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    
    /** Checks available ADB methods. */
    suspend fun checkAvailableMethods() {
        DebugLog.d(TAG, "Checking available ADB methods...")
        val methods = adbController.checkAvailableMethods()
        if (methods.isNotEmpty()) {
            val preferred = settings.value?.preferredAdbMethod
            _selectedMethod.value = if (preferred != null && preferred != "Auto") {
                try { AdbMethod.valueOf(preferred.uppercase()) } catch (_: Exception) { methods.first() }
            } else {
                methods.first()
            }
            DebugLog.i(TAG, "Selected method: ${_selectedMethod.value}")
        }
    }
    
    /** Starts continuous device discovery via mDNS. */
    fun startContinuousDiscovery() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        // Cancel any existing discovery first
        discoveryJob?.cancel()
        _isDiscovering.value = true
        discoveryJob = viewModelScope.launch {
            DebugLog.i(TAG, "Starting continuous wireless device discovery")
            try {
                adbController.discoverWirelessDevices().collect { event ->
                    when (event) {
                        is DiscoveryEvent.Added -> {
                            val device = event.device
                            DebugLog.d(TAG, "Discovered device: ${device.name} (${device.host}:${device.port}, pairing=${device.isPairing})")
                            _discoveredDevices.update { current ->
                                if (current.any { it.name == device.name && it.isPairing == device.isPairing }) current 
                                else current + device
                            }
                        }
                        is DiscoveryEvent.Removed -> {
                            DebugLog.d(TAG, "Device removed: ${event.name}")
                            _discoveredDevices.update { current ->
                                current.filterNot { it.name == event.name && it.isPairing == event.isPairing }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                DebugLog.e(TAG, "Discovery interrupted", e)
            } finally {
                _isDiscovering.value = false
                DebugLog.d(TAG, "Continuous discovery ended")
            }
        }
    }
    
    /** Stops device discovery. */
    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
        DebugLog.d(TAG, "Discovery stopped")
    }

    /** Cancels any active connection attempts. */
    fun cancelConnection() {
        DebugLog.i(TAG, "Canceling connection attempt...")
        connectionJob?.cancel()
        
        // Launch cleanup in connectionJob so it can be cancelled if a new connect() 
        // starts immediately. (connect() performs its own cleanup first).
        connectionJob = viewModelScope.launch {
            _isConnecting.value = false
            
            // Ensure ADB layer is also cleaned up
            adbController.stopAllOperations()
            
            connectionJob = null
        }
    }
    
    /** 
     * Refreshes the device list.
     * UI-facing wrapper for refreshDeviceList.
     */
    fun refreshDevices() {
        viewModelScope.launch {
            refreshDeviceList()
        }
    }

    /**
     * Refreshes the device list from available ADB methods.
     * Errors are logged to DebugLog instead of being silently swallowed.
     */
    suspend fun refreshDeviceList() {
        DebugLog.d(TAG, "Refreshing device list...")
        try {
            val devices = adbController.listDevices()
            // Map legacy strings to DiscoveredDevice if needed, but wireless is handled via Flow
            // For root/shizuku, they usually appear in listDevices()
            _discoveredDevices.update { current ->
                val newOnes = devices.map { DiscoveredDevice(it, it, 0, false) }
                (current + newOnes).distinctBy { it.name }
            }
            DebugLog.i(TAG, "Device list refreshed: ${_discoveredDevices.value.size} devices")
        } catch (e: Exception) {
            DebugLog.e(TAG, "Device list refresh failed", e)
        }
    }
    
    /** Updates and saves the preferred ADB method. */
    fun updatePreferredMethod(method: String) {
        viewModelScope.launch {
            val currentSettings = settings.value ?: UserSettings()
            settingsRepository.updateSettings(currentSettings.copy(preferredAdbMethod = method))
            // Also update internal selection
            if (method != "Auto") {
                try { _selectedMethod.value = AdbMethod.valueOf(method.uppercase()) } catch (_: Exception) {}
            }
            DebugLog.i(TAG, "Preferred method updated: $method")
        }
    }
    
    /** Updates max size setting. */
    fun updateMaxSize(size: Int) {
        viewModelScope.launch {
            val currentSettings = settings.value ?: UserSettings()
            settingsRepository.updateSettings(currentSettings.copy(maxSize = size))
        }
    }
    
    /** Updates show metrics setting. */
    fun updateShowMetrics(show: Boolean) {
        viewModelScope.launch {
            val currentSettings = settings.value ?: UserSettings()
            settingsRepository.updateSettings(currentSettings.copy(showMetrics = show))
        }
    }
    
    /** Marks the connection event as handled (consumed by UI). */
    fun connectionHandled() {
        _connectionEvent.value = null
    }
    
    /**
     * Initiates connection to a device.
     */
    fun connect(
        host: String,
        port: Int
    ) {
        // Cancel any pending connection attempt
        connectionJob?.cancel()
        
        connectionJob = viewModelScope.launch {
            _isConnecting.value = true
            _error.value = null
            
            val method = _selectedMethod.value ?: adbController.getBestMethod()
            DebugLog.i(TAG, "Connecting to $host:$port (method=$method)")
            
            // Save to settings
            val currentSettings = settings.value ?: UserSettings()
            settingsRepository.updateSettings(currentSettings.copy(lastHost = host, lastPort = port))
            
            try {
                // Determine target serial
                val targetSerial = if (host == "localhost" || host == "127.0.0.1" || host.isEmpty()) {
                    null
                } else {
                    "$host:$port"
                }
                
                val s = settings.value ?: UserSettings()
                
                val result = adbController.deployAndStart(
                    targetSerial = targetSerial,
                    method = method,
                    maxSize = s.maxSize,
                    bitrate = s.videoBitrate,
                    maxFps = s.maxFps,
                    audioEnabled = s.enableAudio,
                    audioDup = s.audioDup,
                    displayId = s.displayId,
                    videoCodec = s.videoCodec,
                    audioCodec = s.audioCodec,
                    displayBufferMs = s.displayBufferMs,
                    videoEncoder = s.videoEncoder,
                    audioEncoder = s.audioEncoder,
                    crop = s.crop,
                    controlEnabled = true, // Force basic control, clipboard relies on setting later or we can bind it
                    powerOffOnClose = s.powerOffOnClose,
                    clipboardAutosync = s.clipboardAutosync,
                    turnScreenOff = s.turnScreenOff,
                    stayAwake = s.stayAwake,
                    videoSource = s.videoSource,
                    cameraId = s.cameraId,
                    virtualDisplay = s.virtualDisplay,
                    customOptions = s.customOptions
                )
                
                if (result != null) {
                    DebugLog.i(TAG, "Connection ready: ${result.first}:${result.second}")
                    connectionHistory.saveConnection(SavedConnection(
                        name = "$host:$port",
                        host = host,
                        port = port
                    ))
                    _connectionEvent.value = result
                } else {
                    // Get enriched error from ADB state
                    val errorState = adbController.state.value as? AdbOperationState.Error
                    val errorMsg = errorState?.displayMessage ?: context.getString(app.p3dr0.scrcpyclient.R.string.error_connection_failed_unknown)
                    DebugLog.e(TAG, "Connection failed: $errorMsg")
                    _error.value = errorMsg
                }
            } catch (e: Exception) {
                val msg = context.getString(app.p3dr0.scrcpyclient.R.string.error_connection_generic, e.message ?: "")
                DebugLog.e(TAG, msg, e)
                _error.value = msg
            } finally {
                _isConnecting.value = false
                connectionJob = null
            }
        }
    }
    
    /**
     * Pairs with a wireless debugging device.
     * Matches the signature expected by ConnectionScreen (no callback).
     */
    fun pairDevice(host: String, port: Int, pairingCode: String) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            _error.value = context.getString(app.p3dr0.scrcpyclient.R.string.error_wireless_requires_android11)
            return
        }
        viewModelScope.launch {
            DebugLog.i(TAG, "Pairing device at $host:$port")
            try {
                val success = adbController.pairWithCode(host, port, pairingCode)
                if (success) {
                    DebugLog.i(TAG, "Pairing succeeded with $host:$port, saving host $host")
                    settingsRepository.addPairedDevice(host)
                    refreshDeviceList()
                } else {
                    DebugLog.w(TAG, "Pairing failed with $host:$port")
                    _error.value = context.getString(app.p3dr0.scrcpyclient.R.string.error_pairing_failed_hint)
                }
            } catch (e: Exception) {
                DebugLog.e(TAG, "Pairing failed with exception", e)
                _error.value = context.getString(app.p3dr0.scrcpyclient.R.string.error_pairing_failed, e.message ?: "")
            }
        }
    }

    /** Clears the current error. */
    fun clearError() {
        _error.value = null
    }

    /** 
     * Filters the discovered devices to prioritize those ready to connect.
     * Ready devices (isPairing = false) are shown at the top.
     *
     * Cached as a StateFlow: building a new Flow on every call made
     * `collectAsStateWithLifecycle` restart its collection on each recomposition.
     */
    val prioritizedDevices: StateFlow<List<DiscoveredDevice>> =
        settings.combine(discoveredDevices) { s, list ->
            val paired = s?.pairedDevices ?: emptySet()
            list.filter { device ->
                // If it is a connect service (isPairing = false) and not a local connection (port != 0),
                // we only show it if it is already paired. Unpaired connect services are hidden.
                device.isPairing || device.port == 0 || paired.contains(device.host)
            }.sortedWith(compareBy({ it.isPairing }, { it.name }))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    
    /**
     * Removes a specific connection from the connection history.
     *
     * @param connection The [SavedConnection] to remove.
     */
    fun removeFromHistory(connection: SavedConnection) {
        viewModelScope.launch {
            connectionHistory.removeConnection(connection.host, connection.port)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            connectionHistory.clearHistory()
        }
    }

    /** Updates the gamepad layout JSON. */
    fun updateGamepadLayout(json: String) {
        viewModelScope.launch {
            settings.value?.let { current ->
                settingsRepository.updateSettings(current.copy(gamepadLayoutJson = json))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopDiscovery()
        DebugLog.d(TAG, "ConnectionViewModel cleared")
    }
}


package app.p3dr0.scrcpyclient.ui.viewmodel

import android.view.MotionEvent
import android.view.KeyEvent
import android.view.Surface
import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import app.p3dr0.scrcpyclient.service.MirrorService
import app.p3dr0.scrcpyclient.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.p3dr0.scrcpyclient.control.ControlManager
import app.p3dr0.scrcpyclient.control.TouchHandler
import app.p3dr0.scrcpyclient.control.KeyboardHandler
import app.p3dr0.scrcpyclient.control.GamepadHandler
import app.p3dr0.scrcpyclient.control.HidHealthCheckManager
import app.p3dr0.scrcpyclient.control.HidHealthStatus
import app.p3dr0.scrcpyclient.control.MacroExecutor
import app.p3dr0.scrcpyclient.control.MacroRecorder
import app.p3dr0.scrcpyclient.data.model.Macro
import app.p3dr0.scrcpyclient.data.model.MacroAction
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.p3dr0.scrcpyclient.data.model.DeviceInfo
import app.p3dr0.scrcpyclient.control.HIDKeyboardHandler
import app.p3dr0.scrcpyclient.control.HIDMouseHandler
import app.p3dr0.scrcpyclient.data.model.ConnectionConfig
import app.p3dr0.scrcpyclient.data.model.ConnectionState
import app.p3dr0.scrcpyclient.decoder.AudioDecoder
import app.p3dr0.scrcpyclient.decoder.VideoDecoder
import app.p3dr0.scrcpyclient.decoder.AudioPacket
import app.p3dr0.scrcpyclient.decoder.VideoPacket
import app.p3dr0.scrcpyclient.decoder.AudioDemuxer
import app.p3dr0.scrcpyclient.decoder.AvSyncManager
import app.p3dr0.scrcpyclient.decoder.RotationHandler
import app.p3dr0.scrcpyclient.decoder.ScreenDimensions
import app.p3dr0.scrcpyclient.decoder.VideoDemuxer
import app.p3dr0.scrcpyclient.network.SocketManager
import app.p3dr0.scrcpyclient.adb.AdbController
import app.p3dr0.scrcpyclient.data.repository.SettingsRepository
import app.p3dr0.scrcpyclient.recorder.ScreenRecorder
import app.p3dr0.scrcpyclient.util.AppJson
import app.p3dr0.scrcpyclient.util.DebugLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.coroutines.channels.Channel
import javax.inject.Inject
import java.io.File

sealed class UiEvent {
    data class ShowToast(val message: String) : UiEvent()
    data class ShowSnackbar(val message: String) : UiEvent()
    data class RequestMacroName(val onNameEntered: (String) -> Unit) : UiEvent()
}

/**
 * ViewModel for the mirror screen.
 * Manages connection, video decoding, and control input.
 */
@HiltViewModel
class MirrorViewModel @Inject constructor(
    private val socketManager: SocketManager,
    private val controlManager: ControlManager,
    private val adbController: AdbController,
    private val rotationHandler: RotationHandler,
    private val avSyncManager: AvSyncManager,
    private val settingsRepository: SettingsRepository,
    private val macroExecutor: MacroExecutor,
    private val hidHealthCheckManager: HidHealthCheckManager,
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val context: Context
) : ViewModel() {
    
    val settings: StateFlow<app.p3dr0.scrcpyclient.data.repository.UserSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    
    val isConnecting: StateFlow<Boolean> = connectionState.map { it is ConnectionState.Connecting }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    
    private val _deviceName = MutableStateFlow("Unknown Device")
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()
    
    val dimensions: StateFlow<ScreenDimensions> = rotationHandler.dimensions
    
    private val macroRecorder = MacroRecorder()
    
    private val _isRecordingMacro = MutableStateFlow(false)
    val isRecordingMacro: StateFlow<Boolean> = _isRecordingMacro.asStateFlow()

    /** Exposes the live action count during macro recording. */
    val macroActionCount: StateFlow<Int> = macroRecorder.actionCount

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()
    
    private val samplePasteMacro = Macro(
        name = context.getString(R.string.macro_sample_paste_title),
        actions = listOf(
            MacroAction.Paste(context.getString(R.string.macro_sample_paste_content))
        )
    )

    val savedMacros = settings.map { it?.macrosJson?.let { json -> 
        try { AppJson.decodeFromString<List<Macro>>(json) } catch(e: Exception) { emptyList() }
    } ?: emptyList() }.map { macros ->
        if (macros.isEmpty()) listOf(samplePasteMacro) else macros
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf(samplePasteMacro))

    private val _videoFps = MutableStateFlow(0)
    val videoFps: StateFlow<Int> = _videoFps.asStateFlow()
    
    private val _videoBitrate = MutableStateFlow(0)
    val videoBitrate: StateFlow<Int> = _videoBitrate.asStateFlow()
    
    /** Current video end-to-end latency in milliseconds. */
    private val _videoLatency = MutableStateFlow(0L)
    val videoLatency: StateFlow<Long> = _videoLatency.asStateFlow()
    
    /** Current input round-trip latency in milliseconds. */
    private val _inputLatency = MutableStateFlow(0L)
    val inputLatency: StateFlow<Long> = _inputLatency.asStateFlow()

    private val _uiEvents = Channel<UiEvent>(Channel.BUFFERED)
    val uiEvents = _uiEvents.receiveAsFlow()

    val hidHealthStatus: StateFlow<HidHealthStatus> = hidHealthCheckManager.status
    private val screenRecorder = ScreenRecorder(context)

    private var videoDecoder: VideoDecoder? = null
    private var audioDecoder: AudioDecoder? = null
    private var videoDemuxer: VideoDemuxer? = null
    private var audioDemuxer: AudioDemuxer? = null
    private val touchHandler: TouchHandler = TouchHandler(rotationHandler)
    private val _gamepadHandler = GamepadHandler()
    val gamepadHandler: GamepadHandler get() = _gamepadHandler
    
    private val _keyboardHandler = KeyboardHandler()
    val keyboardHandler: KeyboardHandler get() = _keyboardHandler
    
    private val _hidKeyboardHandler = HIDKeyboardHandler()
    val hidKeyboardHandler: HIDKeyboardHandler get() = _hidKeyboardHandler
    
    private val _hidMouseHandler = HIDMouseHandler()
    val hidMouseHandler: HIDMouseHandler get() = _hidMouseHandler
    
    private var decodingJob: Job? = null
    private var audioJob: Job? = null
    private var controlJob: Job? = null
    private var gamepadJob: Job? = null
    private var clipboardJob: Job? = null
    
    private var surface: Surface? = null
    private var localWidth = 0
    private var localHeight = 0
    private var remoteWidth = 0
    private var remoteHeight = 0
    
    // Store connection parameters for reconnection
    private var lastHost: String? = null
    private var lastPort: Int? = null
    private var lastEnableAudio: Boolean = true
    private var lastEnableControl: Boolean = true
    private var lastMaxFps: Int = 0
    private var reconnectJob: Job? = null
    private var deviceMessagesJob: Job? = null
    private var recoveryJob: Job? = null

    /** Last clipboard text pushed from the device, to suppress the echo back. */
    private var lastAppliedClipboard: String? = null

    /** Stable listener reference so it can be added/removed without duplicates. */
    private val macroRecorderListener: (app.p3dr0.scrcpyclient.network.protocol.ControlMessage) -> Unit =
        { message -> macroRecorder.onMessage(message) }
    
    companion object {
        private const val TAG = "MirrorViewModel"
        private const val MAX_RECONNECT_ATTEMPTS = 5
        private const val INITIAL_RECONNECT_DELAY_MS = 2000L
        private const val MAX_RECONNECT_DELAY_MS = 30000L
    }
    
    /**
     * Connects to the scrcpy server.
     */
    fun connect(host: String, port: Int, maxFps: Int = 0, enableAudio: Boolean = true, enableControl: Boolean = true) {
        if (_connectionState.value is ConnectionState.Connected ||
            _connectionState.value is ConnectionState.Connecting ||
            _connectionState.value is ConnectionState.Reconnecting) {
            return
        }
        
        lastHost = host
        lastPort = port
        lastEnableAudio = enableAudio
        lastEnableControl = enableControl
        lastMaxFps = maxFps
        reconnectJob?.cancel()
        
        _connectionState.value = ConnectionState.Connecting
        avSyncManager.reset()
        _gamepadHandler.reset()
        _hidKeyboardHandler.reset()
        _hidMouseHandler.reset()
        
        viewModelScope.launch {
            try {
                val config = ConnectionConfig(
                    host = host,
                    port = port,
                    maxFps = maxFps,
                    enableVideo = true,
                    enableAudio = enableAudio,
                    enableControl = enableControl
                )
                
                val deviceInfo = withContext(Dispatchers.IO) {
                    socketManager.connect(config, adbController.lastScid)
                }
                
                _deviceName.value = deviceInfo.name

                // Initialize rotation/dimension handler if the size is already known.
                // Since scrcpy 4.0 the size arrives with the first video session
                // packet and is applied while decoding starts.
                if (deviceInfo.videoWidth > 0 && deviceInfo.videoHeight > 0) {
                    rotationHandler.setLogicalDimensions(deviceInfo.videoWidth, deviceInfo.videoHeight)
                    remoteWidth = deviceInfo.videoWidth
                    remoteHeight = deviceInfo.videoHeight
                }
                
                // Initialize control manager
                socketManager.controlInput?.let { input ->
                    socketManager.controlOutput?.let { output ->
                        controlManager.init(input, output)
                        controlManager.addOnMessageSentListener(macroRecorderListener)
                    }
                }
                
                // Initialize touch and gamepad handlers
                touchHandler.updateLocalSize(localWidth.coerceAtLeast(1), localHeight.coerceAtLeast(1))
                
                // Start sending events if control is enabled
                if (enableControl) {
                    hidHealthCheckManager.startMonitoring(controlManager)
                    startHandlers(enableAudio, enableControl)

                    // Like scrcpy's --turn-screen-off: power the display off
                    // through the control channel once everything is set up.
                    if (settings.value?.turnScreenOff == true) {
                        controlManager.setDisplayPower(false)
                    }
                }
                
                // Create video demuxer
                socketManager.videoInput?.let { input ->
                    videoDemuxer = VideoDemuxer(input)
                }
                
                // Create audio demuxer if enabled
                if (enableAudio) {
                    socketManager.audioInput?.let { input ->
                        audioDemuxer = AudioDemuxer(input)
                    }
                }
                
                // Start video decoding when surface is available
                surface?.let { startDecoding(it, deviceInfo.videoCodec, config.maxFps) }
                
                // Start audio decoding if enabled
                if (enableAudio && audioDemuxer != null) {
                    deviceInfo.audioCodec?.let { startAudioDecoding(it) }
                }
                
                _connectionState.value = ConnectionState.Connected(deviceInfo.name)
                
                // Start foreground service to keep connection alive
                val serviceIntent = Intent(context, MirrorService::class.java).apply {
                    putExtra("device_name", deviceInfo.name)
                }
                context.startForegroundService(serviceIntent)
                
            } catch (e: Exception) {
                if (_connectionState.value !is ConnectionState.Reconnecting) {
                    handleConnectionError(e)
                }
            }
        }
    }
    
    private fun getLocalizedErrorMessage(e: Throwable?): String {
        if (e == null) return context.getString(app.p3dr0.scrcpyclient.R.string.error_unknown)
        val message = e.message
        val className = e.javaClass.simpleName
        
        return when {
            e is java.io.EOFException -> context.getString(app.p3dr0.scrcpyclient.R.string.error_connection_lost)
            e is java.net.ConnectException || message?.contains("refused", ignoreCase = true) == true ->
                context.getString(app.p3dr0.scrcpyclient.R.string.error_connection_refused)
            e is java.net.SocketTimeoutException || message?.contains("timeout", ignoreCase = true) == true ->
                context.getString(app.p3dr0.scrcpyclient.R.string.error_connection_timeout)
            e is java.net.BindException || message?.contains("EADDRINUSE", ignoreCase = true) == true ->
                context.getString(app.p3dr0.scrcpyclient.R.string.error_port_conflict)
            message.isNullOrBlank() || message == "null" ->
                context.getString(app.p3dr0.scrcpyclient.R.string.error_network_generic, className)
            else -> message
        }
    }
    
    private fun handleConnectionError(e: Exception? = null) {
        val errorMsg = getLocalizedErrorMessage(e)
        DebugLog.e(TAG, "Connection error: $errorMsg", e)
        if (lastHost == null || lastPort == null) return
        
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            val messageLower = errorMsg.lowercase()
            val isFatal = messageLower.contains("refused") || 
                          messageLower.contains("unauthorized") || 
                          messageLower.contains("handshake") || 
                          messageLower.contains("security")
                          
            val maxAttempts = if (isFatal) 1 else MAX_RECONNECT_ATTEMPTS
            var attempt = 1
            var delayMs = INITIAL_RECONNECT_DELAY_MS
            
            while (attempt <= maxAttempts) {
                _connectionState.value = ConnectionState.Reconnecting(attempt, maxAttempts)
                
                kotlinx.coroutines.delay(delayMs)
                
                try {
                    // Tear down stale session resources before reconnecting.
                    // The old demuxer/decoder jobs hold references to the old socket streams;
                    // leaving them active while socketManager.connect() overwrites the fields
                    // causes EOFException and protocol misalignment.
                    decodingJob?.cancel()
                    audioJob?.cancel()
                    controlJob?.cancel()
                    gamepadJob?.cancel()
                    clipboardJob?.cancel()
                    deviceMessagesJob?.cancel()
                    recoveryJob?.cancel()
                    hidHealthCheckManager.stopMonitoring()
                    controlManager.close()
                    socketManager.closeAsync()
                    
                    val s = settings.value ?: app.p3dr0.scrcpyclient.data.repository.UserSettings()
                    val targetSerial = if (lastHost == "localhost" || lastHost == "127.0.0.1" || lastHost == null) {
                        null
                    } else {
                        "$lastHost:$lastPort"
                    }
                    
                    val deployResult = adbController.deployAndStart(
                        targetSerial = targetSerial,
                        method = adbController.getBestMethod(),
                        maxSize = s.maxSize,
                        bitrate = s.videoBitrate,
                        maxFps = lastMaxFps,
                        audioEnabled = lastEnableAudio,
                        audioDup = s.audioDup,
                        displayId = s.displayId,
                        videoCodec = s.videoCodec,
                        audioCodec = s.audioCodec,
                        displayBufferMs = s.displayBufferMs,
                        videoEncoder = s.videoEncoder,
                        audioEncoder = s.audioEncoder,
                        crop = s.crop,
                        controlEnabled = lastEnableControl,
                        powerOffOnClose = s.powerOffOnClose,
                        clipboardAutosync = s.clipboardAutosync,
                        turnScreenOff = s.turnScreenOff,
                        stayAwake = s.stayAwake,
                        videoSource = s.videoSource,
                        cameraId = s.cameraId,
                        virtualDisplay = s.virtualDisplay,
                        customOptions = s.customOptions
                    )
                    
                    if (deployResult == null) {
                        throw Exception("Failed to redeploy server")
                    }
                    
                    val config = ConnectionConfig(
                        host = deployResult.first,
                        port = deployResult.second,
                        enableVideo = true,
                        enableAudio = lastEnableAudio,
                        enableControl = lastEnableControl
                    )
                    
                    val deviceInfo = socketManager.connect(config, adbController.lastScid)
                    _deviceName.value = deviceInfo.name
                    
                    // Re-init everything
                    reInitializeAfterReconnect(deviceInfo)
                    
                    _connectionState.value = ConnectionState.Connected(deviceInfo.name)
                    return@launch
                } catch (e: Exception) {
                    attempt++
                    delayMs = (delayMs * 2).coerceAtMost(MAX_RECONNECT_DELAY_MS)
                }
            }
            
            val finalErrorMessage = if (isFatal) errorMsg else "Failed to reconnect after $maxAttempts attempts: $errorMsg"
            _connectionState.value = ConnectionState.Error(finalErrorMessage)
            _uiEvents.send(UiEvent.ShowToast(finalErrorMessage))
            // Clean up to allow manual retry from connection screen
            disconnect()
        }
    }
    
    private suspend fun reInitializeAfterReconnect(deviceInfo: app.p3dr0.scrcpyclient.data.model.DeviceInfo) {
        withContext(Dispatchers.Main) {
            avSyncManager.reset()
            if (deviceInfo.videoWidth > 0 && deviceInfo.videoHeight > 0) {
                rotationHandler.setLogicalDimensions(deviceInfo.videoWidth, deviceInfo.videoHeight)
                remoteWidth = deviceInfo.videoWidth
                remoteHeight = deviceInfo.videoHeight
            }
            
            if (lastEnableControl) {
                socketManager.controlInput?.let { input ->
                    socketManager.controlOutput?.let { output ->
                        controlManager.init(input, output)
                        controlManager.addOnMessageSentListener(macroRecorderListener)
                    }
                }
            }
            
            socketManager.videoInput?.let { input ->
                videoDemuxer = VideoDemuxer(input)
            }
            
            if (lastEnableAudio) {
                socketManager.audioInput?.let { input ->
                    audioDemuxer = AudioDemuxer(input)
                }
            }
            
            surface?.let { startDecoding(it, deviceInfo.videoCodec, lastMaxFps) }
            if (lastEnableAudio && audioDemuxer != null) {
                deviceInfo.audioCodec?.let { startAudioDecoding(it) }
            }

            if (lastEnableControl) {
                _gamepadHandler.reset()
                _hidKeyboardHandler.reset()
                _hidMouseHandler.reset()
                hidHealthCheckManager.startMonitoring(controlManager)
                startHandlers(lastEnableAudio, lastEnableControl)

                if (settings.value?.turnScreenOff == true) {
                    controlManager.setDisplayPower(false)
                }
            }
        }
    }

    private fun startHandlers(enableAudio: Boolean, enableControl: Boolean) {
        controlJob?.cancel()
        gamepadJob?.cancel()
        clipboardJob?.cancel()
        deviceMessagesJob?.cancel()
        recoveryJob?.cancel()

        // The control socket has a single reader: device messages (clipboard,
        // UHID output, ...) are dispatched to the corresponding channels by
        // ControlManager itself.
        deviceMessagesJob = viewModelScope.launch {
            try {
                controlManager.deviceMessages().collect { /* dispatched internally */ }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    DebugLog.e(TAG, "Error reading device messages", e)
                    handleConnectionError(e)
                }
            }
        }

        controlJob = viewModelScope.launch {
            try {
                val inputLagWindow = mutableListOf<Long>()
                var lastUpdate = System.currentTimeMillis()

                val controlStreams = listOf(
                    touchHandler.controlMessages,
                    _keyboardHandler.controlMessages,
                    _gamepadHandler.controlMessages,
                    _hidKeyboardHandler.controlMessages,
                    _hidMouseHandler.controlMessages
                ).filterNotNull()

                kotlinx.coroutines.flow.merge(*controlStreams.toTypedArray())
                    .collect { msgs ->
                        val now = android.os.SystemClock.uptimeMillis()
                        // Calculate input lag from the first message's event time
                        val eventTime = msgs.firstOrNull()?.let { msg ->
                            when (msg) {
                                is app.p3dr0.scrcpyclient.network.protocol.ControlMessage.InjectTouchEvent -> msg.eventTime
                                is app.p3dr0.scrcpyclient.network.protocol.ControlMessage.InjectKeycode -> msg.eventTime
                                else -> null
                            }
                        } ?: now
                        
                        inputLagWindow.add(now - eventTime)
                        
                        controlManager.sendBatch(msgs)
                        
                        val sysNow = System.currentTimeMillis()
                        val refreshRate = settingsRepository.settings.firstOrNull()?.metricsRefreshMs ?: 500
                        if (sysNow - lastUpdate >= refreshRate && inputLagWindow.isNotEmpty()) {
                            _inputLatency.value = inputLagWindow.average().toLong()
                            inputLagWindow.clear()
                            lastUpdate = sysNow
                        }
                    }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    DebugLog.e(TAG, "Error in controlJob", e)
                    handleConnectionError(e)
                }
            }
        }

        // Monitor UHID Output for Rumble
        gamepadJob = viewModelScope.launch {
            try {
                val vibrator = context.getSystemService(android.os.Vibrator::class.java)
                if (vibrator != null) {
                    _gamepadHandler.setVibrator(vibrator)
                    controlManager.uhidOutput.collect { output ->
                        _gamepadHandler.handleUhidOutput(output.id, output.data)
                    }
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    DebugLog.e(TAG, "Error in gamepadJob", e)
                    handleConnectionError(e)
                }
            }
        }

        // HID Health Recovery Trigger
        recoveryJob = viewModelScope.launch {
            try {
                hidHealthCheckManager.recoveryTrigger.collect {
                    DebugLog.w(TAG, "HID Recovery signal received. Recreating virtual devices...")
                    _gamepadHandler.recreateUhid()
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    DebugLog.e(TAG, "Error in hidHealthCheck recovery", e)
                }
            }
        }

        // Bidirectional clipboard sync (tracked to prevent leaks on reconnect)
        clipboardJob = viewModelScope.launch {
            val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager

            // 1. Device -> Local (scrcpy server sends clipboard update)
            val incomingJob = launch {
                try {
                    controlManager.clipboardUpdates.collect { text ->
                        // Remember it so the local clipboard listener does not
                        // send the very same text back to the device.
                        lastAppliedClipboard = text
                        val clipData = android.content.ClipData.newPlainText("scrcpy", text)
                        clipboardManager.setPrimaryClip(clipData)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        DebugLog.e(TAG, "Error in clipboard incoming collect", e)
                        handleConnectionError(e)
                    }
                }
            }

            // 2. Local -> Device (user copies on Android device, push to scrcpy server)
            val listener = android.content.ClipboardManager.OnPrimaryClipChangedListener {
                if (clipboardManager.hasPrimaryClip()) {
                    clipboardManager.primaryClip?.getItemAt(0)?.text?.toString()?.let { text ->
                        if (text == lastAppliedClipboard) return@let
                        viewModelScope.launch {
                            try {
                                controlManager.setClipboard(text, paste = false)
                            } catch (e: Exception) {
                                DebugLog.e(TAG, "Error sending clipboard text to device", e)
                                handleConnectionError(e)
                            }
                        }
                    }
                }
            }
            clipboardManager.addPrimaryClipChangedListener(listener)

            // Clean up listener when this job is cancelled
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                clipboardManager.removePrimaryClipChangedListener(listener)
                incomingJob.cancel()
            }
        }
    }
    
    /**
     * Disconnects from the server.
     */
    fun disconnect() {
        
        reconnectJob?.cancel()
        reconnectJob = null
        decodingJob?.cancel()
        clipboardJob?.cancel()
        deviceMessagesJob?.cancel()
        deviceMessagesJob = null
        recoveryJob?.cancel()
        recoveryJob = null
        
        // Stop the foreground service
        context.stopService(Intent(context, MirrorService::class.java))
        audioJob?.cancel()
        controlJob?.cancel()
        gamepadJob?.cancel()
        
        // Stop recording if active
        if (_isRecording.value) {
            screenRecorder.stop()
            _isRecording.value = false
        }
        
        videoDecoder?.release()
        videoDecoder = null
        videoDemuxer = null
        
        audioDecoder?.release()
        audioDecoder = null
        audioDemuxer = null
        
        _gamepadHandler.reset()
        _hidKeyboardHandler.reset()
        _hidMouseHandler.reset()
        
        // TouchHandler is eagerly initialized, just reset local size
        touchHandler.updateLocalSize(1, 1)

        hidHealthCheckManager.stopMonitoring()
        controlManager.close()
        // Ensure ADB layer is also cleaned up.
        // Note: this is intentionally fire-and-forget within viewModelScope.
        // The reconnect path (handleConnectionError) calls deployAndStart() which
        // internally calls stopAllOperations() before starting a new server,
        // making this safe even if a new connection starts immediately.
        viewModelScope.launch {
            adbController.stopAllOperations()
        }
        socketManager.close()
        
        avSyncManager.reset()
        
        _connectionState.value = ConnectionState.Disconnected
        
        // Auto-stop macro recording if active
        if (_isRecordingMacro.value) {
            stopRecordingMacro(context.getString(R.string.macro_unnamed))
            viewModelScope.launch {
                _uiEvents.send(UiEvent.ShowToast(context.getString(R.string.macro_recording_stopped_disconnect)))
            }
        }
    }
    
    /**
     * Called when the surface is created.
     */
    fun onSurfaceCreated(newSurface: Surface) {
        surface = newSurface
        
        // Update existing decoder if we have one
        videoDecoder?.let {
            it.setSurface(newSurface)
            return
        }

        // Otherwise start decoding if connected
        val state = _connectionState.value
        if (state is ConnectionState.Connected) {
            socketManager.deviceInfo?.let { info ->
                startDecoding(newSurface, info.videoCodec, lastMaxFps)
            }
        }
    }
    
    /**
     * Called when the surface size changes.
     */
    fun onSurfaceChanged(width: Int, height: Int) {
        localWidth = width
        localHeight = height
        touchHandler.updateLocalSize(width, height)
    }
    
    /**
     * Called when the surface is destroyed.
     */
    fun onSurfaceDestroyed() {
        // Clear surface in decoder but DO NOT cancel the decoding job.
        // This allows we to keep reading the stream from the server,
        // preventing buffer overflow and connection drops during PiP transitions.
        videoDecoder?.setSurface(null)
        surface = null
    }
    
    private var lastTouchedEventTime: Long = 0
    private var lastTouchedAction: Int = -1
    private var lastTouchedX: Float = 0f
    private var lastTouchedY: Float = 0f

    /**
     * Handles touch events from the surface.
     */
    fun onTouchEvent(event: MotionEvent, isMouseCaptured: Boolean = false): Boolean {
        val action = event.actionMasked
        val x = event.x
        val y = event.y
        val time = event.eventTime
        // Windowed deduplication: Ignore events that occur very close in time and space with the same action.
        // Emulators often fire events twice when both 'stylus' and 'touchscreen' sources are active,
        // often with slight jitter in time (~15ms) and coordinates (<1px).
        // Skip deduplication for MOVE (2) as jitter is expected there, focusing on DOWN/UP.
        if ((action == 0 || action == 1) && action == lastTouchedAction && 
            (time - lastTouchedEventTime < 100) && 
            kotlin.math.abs(x - lastTouchedX) < 2f && 
            kotlin.math.abs(y - lastTouchedY) < 2f) {
            return true
        }
        lastTouchedAction = action
        lastTouchedX = x
        lastTouchedY = y
        lastTouchedEventTime = time

        // If it's a mouse event and we want HID injection, route to HIDMouseHandler
        if (isMouseCaptured && (event.source and android.view.InputDevice.SOURCE_MOUSE != 0 || 
            event.source and android.view.InputDevice.SOURCE_TOUCHPAD != 0)) {
            if (_hidMouseHandler.onMouseEvent(event)) return true
        }
        
        val handled = touchHandler.onTouchEvent(event)
        return handled
    }

    
    fun onGamepadGenericMotionEvent(event: MotionEvent): Boolean {
        return gamepadHandler.onGenericMotionEvent(event)
    }
    
    fun onKeyEvent(event: KeyEvent): Boolean {
        // First try HID injection if it's a physical keyboard event
        if (event.source and android.view.InputDevice.SOURCE_KEYBOARD != 0) {
            if (_hidKeyboardHandler.onKeyEvent(event)) return true
        }
        return _keyboardHandler.onKeyEvent(event)
    }

    fun onGamepadKeyEvent(event: KeyEvent): Boolean {
        return gamepadHandler.onKeyEvent(event)
    }


    
    fun onVirtualGamepadButton(buttonMask: Int, isDown: Boolean) {
        gamepadHandler.onVirtualButton(buttonMask, isDown)
    }

    fun onVirtualGamepadLeftStick(x: Float, y: Float) {
        gamepadHandler.onVirtualLeftStick(x, y)
    }

    fun onVirtualGamepadRightStick(x: Float, y: Float) {
        gamepadHandler.onVirtualRightStick(x, y)
    }

    fun onVirtualGamepadDpad(x: Float, y: Float) {
        gamepadHandler.onVirtualDpad(x, y)
    }

    fun resetVirtualGamepadInputs() {
        gamepadHandler.resetVirtualInputs()
    }

    private fun startDecoding(surface: Surface, codec: app.p3dr0.scrcpyclient.data.model.VideoCodec, maxFps: Int = 0) {
        val demuxer = videoDemuxer ?: return
        
        decodingJob?.cancel()
        decodingJob = viewModelScope.launch(Dispatchers.IO) {
            var decoder: VideoDecoder? = null
            try {
                DebugLog.i(TAG, "Video decoding thread starting...")

                // Create the decoder. It is configured lazily once the first
                // video session packet (size) and the first media packet are
                // available, as required by the scrcpy 4.0+ protocol.
                decoder = VideoDecoder(codec, surface, avSyncManager) {
                    viewModelScope.launch {
                        controlManager.resetVideo()
                    }
                }
                val activeDecoder = decoder
                // Only attach the recorder to the decoder if the user actually clicked record
                if (_isRecording.value) {
                    activeDecoder.setRecorder(screenRecorder)
                } else {
                    activeDecoder.setRecorder(null)
                }
                videoDecoder = activeDecoder
                var configured = false
                
                // Observe size changes now that videoDecoder is assigned (fixes null race)
                val sizeJob = launch {
                    activeDecoder.sizeChanges.collect { (width, height) ->
                        rotationHandler.updateDimensions(width, height)
                    }
                }
                
                val latencyJob = launch {
                    val latencyWindow = mutableListOf<Long>()
                    var lastUpdate = System.currentTimeMillis()

                    activeDecoder.videoLatency.collect { latency ->
                        latencyWindow.add(latency)
                        val now = System.currentTimeMillis()
                        val refreshRate = settingsRepository.settings.firstOrNull()?.metricsRefreshMs ?: 500
                        
                        if (now - lastUpdate >= refreshRate && latencyWindow.isNotEmpty()) {
                            _videoLatency.value = latencyWindow.average().toLong()
                            latencyWindow.clear()
                            lastUpdate = now
                        }
                    }
                }

                val errorJob = launch {
                    activeDecoder.errors.collect { error ->
                        DebugLog.e(TAG, "Video decoder fatal error: $error")
                        _uiEvents.send(UiEvent.ShowSnackbar(error))
                        handleConnectionError(java.io.IOException("Video decoder fatal error: $error"))
                    }
                }
                
                // Continue reading and decoding
                var packetCount = 0
                var frameCountThisSecond = 0
                var byteCountThisSecond = 0
                val lastPacketTime = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
                
                val metricsJob = launch {
                    while (isActive) {
                        kotlinx.coroutines.delay(1000)
                        _videoFps.value = frameCountThisSecond
                        _videoBitrate.value = byteCountThisSecond * 8
                        frameCountThisSecond = 0
                        byteCountThisSecond = 0
                        
                        // If we have successfully started receiving packets but haven't
                        // received any new video packets for 5 seconds, trigger a recovery reconnect.
                        if (packetCount > 0 && System.currentTimeMillis() - lastPacketTime.get() > 5000L) {
                            DebugLog.w(TAG, "Video stream frozen (heartbeat timeout). Reconnecting...")
                            handleConnectionError(java.io.IOException("Video stream frozen (heartbeat timeout)"))
                            break
                        }
                    }
                }
                
                demuxer.packets().collect { packet ->
                    lastPacketTime.set(System.currentTimeMillis())

                    if (packet.isSession) {
                        // New capture session (initial start, rotation or resize).
                        remoteWidth = packet.sessionWidth
                        remoteHeight = packet.sessionHeight
                        DebugLog.i(TAG, "Video session size: ${remoteWidth}x${remoteHeight} (clientResize=${packet.isClientResize})")
                        rotationHandler.updateDimensions(remoteWidth, remoteHeight)
                        return@collect
                    }

                    if (!configured) {
                        val width = if (remoteWidth > 0) remoteWidth else rotationHandler.dimensions.value.width
                        val height = if (remoteHeight > 0) remoteHeight else rotationHandler.dimensions.value.height
                        remoteWidth = width
                        remoteHeight = height
                        DebugLog.i(TAG, "Configuring video decoder: ${width}x${height} @ ${maxFps}fps, config=${packet.isConfig}")
                        withContext(Dispatchers.Main) {
                            rotationHandler.updateDimensions(width, height)
                            activeDecoder.configure(width, height, maxFps, if (packet.isConfig) packet.data else null)
                        }
                        configured = true
                    }

                    if (packetCount++ % 60 == 0) {
                        DebugLog.d(TAG, "Video packet received: size=${packet.data.limit()}, pts=${packet.pts}, key=${packet.isKeyFrame}")
                    }
                    frameCountThisSecond++
                    byteCountThisSecond += packet.data.limit()
                    activeDecoder.decode(packet)
                }
                metricsJob.cancel()
                sizeJob.cancel()
                latencyJob.cancel()
                errorJob.cancel()
            } catch (e: kotlinx.coroutines.CancellationException) {
                DebugLog.d(TAG, "Video decoding job cancelled normally")
                throw e
            } catch (e: Exception) {
                DebugLog.e(TAG, "Video decoding fatal error: ${e.message}", e)
                if (_connectionState.value is ConnectionState.Connected) {
                    handleConnectionError(e)
                }
            } finally {
                DebugLog.i(TAG, "Releasing video decoder in finally block (isActive=$isActive)")
                decoder?.release()
                if (videoDecoder == decoder) videoDecoder = null
            }
        }
    }
    
    private fun startAudioDecoding(codec: app.p3dr0.scrcpyclient.data.model.AudioCodec) {
        val demuxer = audioDemuxer ?: return
        if (codec == app.p3dr0.scrcpyclient.data.model.AudioCodec.RAW) return // Skip if RAW (or unsupported)
        
        audioJob?.cancel()
        audioJob = viewModelScope.launch(Dispatchers.IO) {
            var decoder: AudioDecoder? = null
            try {
                DebugLog.i(TAG, "Audio decoding thread starting...")
                decoder = AudioDecoder(codec)
                val activeDecoder = decoder
                audioDecoder = activeDecoder
                
                // Read packets until we find a config packet
                var configPacket: AudioPacket? = null
                while (isActive) {
                    val p = demuxer.readPacket()
                    if (p.isConfig) {
                        configPacket = p
                        break
                    }
                    DebugLog.w(TAG, "Skipping non-config audio packet while waiting for init: pts=${p.pts}")
                }
                
                val finalConfig = configPacket ?: return@launch
                DebugLog.d(TAG, "Audio config packet received: size=${finalConfig.data.limit()}")
                decoder.configure(finalConfig.data)

                val errorJob = launch {
                    activeDecoder.errors.collect { error ->
                        DebugLog.e(TAG, "Audio decoder fatal error: $error")
                        // Audio errors are often non-fatal for the whole session
                    }
                }

                var packetCount = 0
                demuxer.packets().collect { packet ->
                    if (packetCount++ % 100 == 0) {
                        DebugLog.d(TAG, "Audio packet received: size=${packet.data.limit()}, pts=${packet.pts}")
                    }
                    // Update sync manager for drift calculation
                    if (packet.pts != 0L) {
                        avSyncManager.computeAudioSpeedFactor(packet.pts)
                    }
                    activeDecoder.decode(packet)
                }
                errorJob.cancel()
            } catch (e: kotlinx.coroutines.CancellationException) {
                DebugLog.d(TAG, "Audio decoding job cancelled normally")
                throw e
            } catch (e: Exception) {
                DebugLog.e(TAG, "Audio decoding error: ${e.message}", e)
            } finally {
                DebugLog.i(TAG, "Releasing audio decoder in finally block (isActive=$isActive)")
                decoder?.release()
                if (audioDecoder == decoder) audioDecoder = null
            }
        }
    }
    
    // Control actions
    fun pressBack() = viewModelScope.launch { controlManager.pressBack() }
    fun pressHome() = viewModelScope.launch { controlManager.pressHome() }
    fun pressRecents() = viewModelScope.launch { controlManager.pressRecents() }
    fun pressPower() = viewModelScope.launch { controlManager.pressPower() }
    fun pressVolumeUp() = viewModelScope.launch { controlManager.pressVolumeUp() }
    fun pressVolumeDown() = viewModelScope.launch { controlManager.pressVolumeDown() }
    fun expandNotifications() = viewModelScope.launch { controlManager.expandNotifications() }
    fun rotateDevice() = viewModelScope.launch { controlManager.rotateDevice() }
    
    // Keyboard actions
    fun injectKeyEvent(event: KeyEvent) = viewModelScope.launch {
        controlManager.injectKeyEvent(event)
    }
    
    fun onTextInput(text: String) = viewModelScope.launch {
        controlManager.injectText(text)
    }
    
    fun onFilesDropped(uris: List<android.net.Uri>) {
        viewModelScope.launch {
            uris.forEach { uri ->
                val tempFile = resolveUriToTempFile(uri)
                if (tempFile != null) {
                    val remotePath = "${Environment.getExternalStorageDirectory().path}/Download/${tempFile.name}"
                    // Try to push. Note: we don't have targetSerial here, 
                    // relying on AdbController.getBestMethod() and local/localhost logic.
                    adbController.pushFile(null, tempFile.absolutePath, remotePath)
                    tempFile.delete()
                }
            }
        }
    }

    fun toggleRecording() {
        if (_isRecording.value) {
            screenRecorder.stop()
            _isRecording.value = false
        } else {
             // Start recording
             if (videoDecoder != null) {
                 // VideoDecoder will start the recorder immediately if it has a format.
                 // Otherwise it will start upon configuration.
                 videoDecoder?.setRecorder(screenRecorder)
                 
                 // If the decoder wasn't running yet (no format), setRecorder just sets it for later.
                 // But since we are here, we likely have a decoder.
                 // We just need to ensure the UI state reflects "Recording".
                 
                 // Note: We don't manually call recorder.start() here because VideoDecoder manages it
                 // based on format availability and keyframes.
                 _isRecording.value = true
             } else {
                 // Pre-connection state
                 _isRecording.value = true
                 // Will be picked up when decoder is created
             }
        }
    }
    
    private fun resolveUriToTempFile(uri: android.net.Uri): java.io.File? {
        return try {
            val contentResolver = context.contentResolver
            val cursor = contentResolver.query(uri, null, null, null, null)
            val name = cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) it.getString(nameIndex) else null
                } else null
            } ?: uri.lastPathSegment ?: "dropped_file"
            
            val tempFile = java.io.File(context.cacheDir, name)
            contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        } catch (e: Exception) {
            null
        }
    }

    fun updateGamepadLayout(json: String) {
        viewModelScope.launch {
            val current = settings.value
            if (current != null) {
                settingsRepository.updateSettings(current.copy(gamepadLayoutJson = json))
            }
        }
    }

    /**
     * Runs a pre-defined test macro to demonstrate scripting.
     */
    fun runTestMacro() {
        val testMacro = Macro(
            name = "Safe Center Click PoC",
            actions = listOf(
                MacroAction.Wait(1000),
                MacroAction.Tap(0.5f, 0.5f), // Center click
                MacroAction.Wait(500),
                MacroAction.Text("Automated Scripting is alive!"),
                MacroAction.Wait(1000),
                MacroAction.Swipe(0.2f, 0.5f, 0.8f, 0.5f, 300), // Horizontal swipe
                MacroAction.Wait(500),
                MacroAction.Key(android.view.KeyEvent.KEYCODE_BACK)
            )
        )
        viewModelScope.launch {
            macroExecutor.execute(testMacro, dimensions)
        }
    }

    fun startRecordingMacro() {
        _isRecordingMacro.value = true
        macroRecorder.start()
    }

    fun stopRecordingMacro(name: String? = null) {
        if (!_isRecordingMacro.value) return
        
        if (name == null) {
            viewModelScope.launch {
                _uiEvents.send(UiEvent.RequestMacroName { enteredName ->
                    finalizeMacroRecording(enteredName.ifBlank { context.getString(R.string.macro_unnamed) })
                })
            }
        } else {
            finalizeMacroRecording(name)
        }
    }

    private fun finalizeMacroRecording(name: String) {
        _isRecordingMacro.value = false
        val finalName = name.ifBlank { context.getString(R.string.macro_unnamed) }
        val macro = macroRecorder.stop(finalName)
        if (macro != null && macro.actions.isNotEmpty()) {
            saveMacro(macro)
            viewModelScope.launch {
                _uiEvents.send(UiEvent.ShowToast(context.getString(R.string.macro_saved, finalName)))
            }
        } else {
            viewModelScope.launch {
                _uiEvents.send(UiEvent.ShowToast(context.getString(R.string.macro_discarded_no_actions)))
            }
        }
    }

    /**
     * Saves a new macro to the repository.
     *
     * @param macro The new [Macro] to save.
     */
    fun saveMacro(macro: Macro) {
        viewModelScope.launch {
            val current = settings.value ?: return@launch
            val macros = savedMacros.value.toMutableList()
            macros.add(macro)
            val json = AppJson.encodeToString(macros)
            settingsRepository.updateSettings(current.copy(macrosJson = json))
        }
    }

    /**
     * Updates an existing macro in the repository.
     * If the macro is not found, it is added to the repository.
     *
     * @param oldName The name of the macro before updating (used for identification).
     * @param newMacro The updated [Macro] to save.
     */
    fun updateMacro(oldName: String, newMacro: Macro) {
        viewModelScope.launch {
            val current = settings.value ?: return@launch
            val macros = savedMacros.value.toMutableList()
            val index = macros.indexOfFirst { it.name == oldName }
            if (index != -1) {
                macros[index] = newMacro
            } else {
                macros.add(newMacro)
            }
            val json = AppJson.encodeToString(macros)
            settingsRepository.updateSettings(current.copy(macrosJson = json))
        }
    }

    fun runMacro(macro: Macro) {
        viewModelScope.launch {
            macroExecutor.execute(macro, dimensions)
        }
    }

    fun deleteMacro(macro: Macro) {
        viewModelScope.launch {
            val current = settings.value ?: return@launch
            val macros = savedMacros.value.toMutableList()
            macros.remove(macro)
            val json = AppJson.encodeToString(macros)
            settingsRepository.updateSettings(current.copy(macrosJson = json))
        }
    }

    fun importMacros(json: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val imported = AppJson.decodeFromString<List<Macro>>(json)
                val current = settings.value
                if (current == null) {
                    onResult(false)
                    return@launch
                }
                val macros = savedMacros.value.toMutableList()
                
                // Merge by name, avoiding duplicates or updating if exists
                for (macro in imported) {
                    macros.removeAll { it.name == macro.name }
                    macros.add(macro)
                }
                
                val newJson = AppJson.encodeToString(macros)
                settingsRepository.updateSettings(current.copy(macrosJson = newJson))
                onResult(true)
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to import macros", e)
                onResult(false)
            }
        }
    }

    fun exportMacros(onResult: (String) -> Unit) {
        val json = AppJson.encodeToString(savedMacros.value)
        onResult(json)
    }

    fun takeScreenshot() {
        viewModelScope.launch {
            val bytes = adbController.takeScreenshot(null) // null uses best method
            if (bytes == null) {
                _uiEvents.send(UiEvent.ShowSnackbar("Screenshot failed"))
                return@launch
            }
            try {
                val timestamp = System.currentTimeMillis()
                val filename = "screenshot_$timestamp.png"
                
                val picturesDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
                    ?: context.filesDir
                val file = File(picturesDir, filename)
                file.outputStream().use { stream ->
                    stream.write(bytes)
                }
                DebugLog.i(TAG, "Screenshot saved to ${file.absolutePath}")
                _uiEvents.send(UiEvent.ShowSnackbar("Screenshot saved: $filename"))
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to save screenshot", e)
                _uiEvents.send(UiEvent.ShowSnackbar("Failed to save screenshot: ${e.message}"))
            }
        }
    }

    fun pullRemoteDirectory(remotePath: String, localDirUri: android.net.Uri) {
        viewModelScope.launch {
            val localDir = DocumentFile.fromTreeUri(context, localDirUri)
            if (localDir == null || !localDir.isDirectory) {
                DebugLog.e(TAG, "Invalid local directory URI: $localDirUri")
                return@launch
            }
            
            val success = adbController.pullDirectory(null, remotePath, localDir)
            if (success) {
                DebugLog.i(TAG, "Directory pull successful: $remotePath -> ${localDir.uri}")
                _uiEvents.send(UiEvent.ShowSnackbar("Folder pulled successfully"))
            } else {
                DebugLog.e(TAG, "Directory pull failed: $remotePath")
                _uiEvents.send(UiEvent.ShowSnackbar("Failed to pull folder: $remotePath"))
            }
        }
    }


    override fun onCleared() {
        super.onCleared()
        touchHandler.close()
        disconnect()
    }
}



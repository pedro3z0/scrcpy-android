package app.p3dr0.scrcpyclient.control

import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import app.p3dr0.scrcpyclient.network.protocol.ControlMessageType
import app.p3dr0.scrcpyclient.util.DebugLog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Health status for the virtual HID system.
 */
sealed class HidHealthStatus {
    data object Idle : HidHealthStatus()
    data object Initializing : HidHealthStatus()
    data object Healthy : HidHealthStatus()
    data class Warning(val reason: String) : HidHealthStatus()
    data class Error(val reason: String) : HidHealthStatus()
}

/**
 * Monitors the reliability of the virtual HID (gamepad/keyboard) system.
 * 
 * Tracks:
 * 1. UhidCreate handshake success.
 * 2. Input/Output correlation (feedback loop).
 * 3. Control stream heartbeat.
 */
@Singleton
class HidHealthCheckManager @Inject constructor() {
    companion object {
        private const val TAG = "HidHealthCheck"
        private const val MONITOR_INTERVAL_MS = 5000L
        private const val STALL_THRESHOLD_MS = 10000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    private val _status = MutableStateFlow<HidHealthStatus>(HidHealthStatus.Idle)
    val status: StateFlow<HidHealthStatus> = _status.asStateFlow()

    private val lastInputTime = AtomicLong(0)
    private val lastOutputTime = AtomicLong(0)
    private val uhidCreated = AtomicLong(0)
    private val lastRecoveryTime = AtomicLong(0)

    private val _recoveryTrigger = MutableSharedFlow<Unit>(replay = 0)
    val recoveryTrigger = _recoveryTrigger.asSharedFlow()

    private var monitorJob: Job? = null
    private var monitoredControlManager: ControlManager? = null

    // Stable reference so it can be removed again on stopMonitoring().
    private val messageListener: (ControlMessage) -> Unit = { message ->
        when (message) {
            is ControlMessage.UhidCreate -> {
                uhidCreated.set(System.currentTimeMillis())
                _status.value = HidHealthStatus.Initializing
                DebugLog.d(TAG, "HID Initialization tracked for ID ${message.id}")
            }
            is ControlMessage.UhidInput -> {
                lastInputTime.set(System.currentTimeMillis())
                // If we are initializing, the first input sent is a good sign
                if (_status.value is HidHealthStatus.Initializing) {
                    _status.value = HidHealthStatus.Healthy
                }
            }
            else -> {}
        }
    }

    /**
     * Starts monitoring by observing messages via the ControlManager.
     */
    fun startMonitoring(controlManager: ControlManager) {
        monitorJob?.cancel()
        monitoredControlManager?.removeOnMessageSentListener(messageListener)
        monitoredControlManager = controlManager

        // Reset state
        lastInputTime.set(0)
        lastOutputTime.set(0)
        uhidCreated.set(0)
        _status.value = HidHealthStatus.Idle

        monitorJob = scope.launch {
            // Monitor output activity (feedback loop)
            launch {
                controlManager.uhidOutput.collect {
                    lastOutputTime.set(System.currentTimeMillis())
                    // Feedback loop is the "gold standard" of health
                    _status.value = HidHealthStatus.Healthy
                    DebugLog.d(TAG, "HID Feedback Loop active (received UHID output)")
                }
            }
            
            // Heartbeat check for stalls
            while (isActive) {
                delay(MONITOR_INTERVAL_MS)
                checkHealth()
            }
        }
        
        // Setup listener for outgoing creation and input
        controlManager.addOnMessageSentListener(messageListener)
    }

    private fun checkHealth() {
        val now = System.currentTimeMillis()
        val created = uhidCreated.get()
        val lastIn = lastInputTime.get()
        val lastOut = lastOutputTime.get()

        if (created == 0L) {
            _status.value = HidHealthStatus.Idle
            return
        }

        // 1. Check for initialization timeout
        if (_status.value == HidHealthStatus.Initializing && (now - created > STALL_THRESHOLD_MS)) {
            _status.value = HidHealthStatus.Warning("Initialization pending. Check server logs.")
            triggerRecovery()
            return
        }

        // 2. Check for feedback loop stalls (only if we've sent recent input)
        // Note: rumble is not guaranteed, but highly active communication usually triggers some device state updates
        if (lastIn > 0 && (now - lastIn > MONITOR_INTERVAL_MS)) {
            // We haven't sent anything in a while, so we don't expect outputs. Still healthy.
            if (_status.value is HidHealthStatus.Warning) {
                 _status.value = HidHealthStatus.Healthy
            }
        }

        if (lastIn > 0 && (now - lastIn < MONITOR_INTERVAL_MS) && lastOut > 0 && (now - lastOut > STALL_THRESHOLD_MS * 2)) {
             // We are sending inputs but haven't received ANY outputs for a long time. 
             // This MIGHT indicate a silent driver fail if the game normally rumbles.
             // We use a looser threshold for warnings here.
             DebugLog.d(TAG, "HID output quiet during active input session.")
             // On persistent silence during active input, we might want to flag a Warning, but not auto-recover yet
             // as rumble is optional.
        }
    }

    private fun triggerRecovery() {
        val now = System.currentTimeMillis()
        if (now - lastRecoveryTime.get() > STALL_THRESHOLD_MS * 2) {
            lastRecoveryTime.set(now)
            DebugLog.i(TAG, "Triggering HID auto-recovery...")
            scope.launch { _recoveryTrigger.emit(Unit) }
        }
    }

    /**
     * Resets the health state (e.g. after a reconnection).
     */
    fun reset() {
        uhidCreated.set(0)
        lastInputTime.set(0)
        lastOutputTime.set(0)
        _status.value = HidHealthStatus.Idle
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
        monitoredControlManager?.removeOnMessageSentListener(messageListener)
        monitoredControlManager = null
        _status.value = HidHealthStatus.Idle
    }
}


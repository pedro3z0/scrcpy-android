package app.p3dr0.scrcpyclient.adb

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.DebugLog
import app.p3dr0.scrcpyclient.util.shellQuote
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import androidx.documentfile.provider.DocumentFile
import javax.inject.Inject
import javax.inject.Singleton
import java.net.NetworkInterface

/**
 * Available ADB connection methods.
 */
enum class AdbMethod {
    SHIZUKU,      // Shizuku app (no root required)
    ROOT,          // Root access via su
    WIRELESS,      // Wireless debugging pairing (Android 11+)
    MANUAL         // User-handled external ADB
}

/**
 * State of ADB operations with enriched error context.
 */
sealed class AdbOperationState {
    data object Idle : AdbOperationState()
    data object CheckingAvailability : AdbOperationState()
    data class MethodAvailable(val methods: List<AdbMethod>) : AdbOperationState()
    data object PushingServer : AdbOperationState()
    data object StartingServer : AdbOperationState()
    data object ForwardingPort : AdbOperationState()
    data object ConnectingClient : AdbOperationState()
    data class Ready(val host: String, val port: Int) : AdbOperationState()

    /**
     * Error state with structured context for debugging.
     *
     * @property message Human-readable error description
     * @property method ADB method that was in use when the error occurred
     * @property step Pipeline step where the failure happened
     * @property cause Underlying exception, if any
     */
    data class Error(
        val message: String,
        val method: AdbMethod? = null,
        val step: String? = null,
        val cause: Throwable? = null
    ) : AdbOperationState() {
        /** Full display text including method and step context. */
        val displayMessage: String
            get() = buildString {
                append(message)
                if (method != null) append(" [method=$method]")
                if (step != null) append(" [step=$step]")
                if (cause != null) append("\n${cause::class.simpleName}: ${cause.message}")
            }
    }
}

/**
 * Unified ADB controller that selects the best available method.
 * Priority: Shizuku > Root > Wireless Debugging > Manual
 */
@Singleton
class AdbController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val shizukuManager: ShizukuAdbManager,
    private val rootManager: RootAdbManager,
    private val adbConnectionManager: AdbConnectionManager
) {
    companion object {
        private const val TAG = "AdbController"
        private const val SERVER_FILENAME = "scrcpy-server.jar"
    }
    
    private val _state = MutableStateFlow<AdbOperationState>(AdbOperationState.Idle)
    val state: StateFlow<AdbOperationState> = _state.asStateFlow()
    
    private val _availableMethods = MutableStateFlow<List<AdbMethod>>(emptyList())
    val availableMethods: StateFlow<List<AdbMethod>> = _availableMethods.asStateFlow()
    
    private var wirelessManager: WirelessPairingManager? = null
    private var forwardJob: kotlinx.coroutines.Job? = null
    private var serverJob: kotlinx.coroutines.Job? = null
    
    private val localPort = 27183
    // Random 31-bit id, unique per controller instance: scrcpy uses it to name
    // the abstract socket, so a fixed value would clash between instances.
    private var _lastScid = java.security.SecureRandom().nextInt(Int.MAX_VALUE)
    val lastScid: Int get() = _lastScid

    // Tracking for cleanup
    private var lastTargetSerial: String? = null
    private var lastAdbMethod: AdbMethod? = null
    private var lastForwardedPort: Int? = null
    private val operationMutex = Mutex()
    
    /** Inject wireless manager from DI (nullable for API < 30). */
    @Inject
    fun setWirelessManager(manager: WirelessPairingManager?) {
        wirelessManager = manager
    }
    
    /**
     * Checks which ADB methods are available on this device.
     */
    suspend fun checkAvailableMethods(): List<AdbMethod> = withContext(Dispatchers.IO) {
        _state.value = AdbOperationState.CheckingAvailability
        DebugLog.i(TAG, "Checking available ADB methods...")
        
        val methods = mutableListOf<AdbMethod>()
        
        // Check Shizuku
        if (shizukuManager.isShizukuInstalled() && 
            shizukuManager.state.value == ShizukuState.Ready) {
            methods.add(AdbMethod.SHIZUKU)
            DebugLog.i(TAG, "  Shizuku: AVAILABLE")
        } else {
            DebugLog.d(TAG, "  Shizuku: not available (installed=${shizukuManager.isShizukuInstalled()}, state=${shizukuManager.state.value})")
        }
        
        // Check root
        if (rootManager.isRootAvailable()) {
            methods.add(AdbMethod.ROOT)
            DebugLog.i(TAG, "  Root: AVAILABLE")
        } else {
            DebugLog.d(TAG, "  Root: not available")
        }
        
        // Check wireless debugging availability (Android 11+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            methods.add(AdbMethod.WIRELESS)
            DebugLog.i(TAG, "  Wireless: AVAILABLE (API ${Build.VERSION.SDK_INT})")
        } else {
            DebugLog.d(TAG, "  Wireless: not available (API ${Build.VERSION.SDK_INT} < 30)")
        }
        
        // Manual is always available as fallback
        methods.add(AdbMethod.MANUAL)
        
        _availableMethods.value = methods
        _state.value = AdbOperationState.MethodAvailable(methods)
        
        DebugLog.i(TAG, "Available methods: $methods")
        methods
    }
    
    /**
     * Gets the best available method.
     */
    suspend fun getBestMethod(): AdbMethod {
        val methods = if (_availableMethods.value.isEmpty()) {
            checkAvailableMethods()
        } else {
            _availableMethods.value
        }
        
        return methods.firstOrNull() ?: AdbMethod.MANUAL
    }
    
    /**
     * Runs a diagnostic check and returns a structured report.
     */
    suspend fun runDiagnostics(): String = withContext(Dispatchers.IO) {
        DebugLog.i(TAG, "Running connection diagnostics...")
        
        buildString {
            appendLine("=== ADB Diagnostics ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine()
            
            // Root
            val rootAvail = rootManager.isRootAvailable()
            appendLine("Root: $rootAvail")
            if (rootAvail) {
                val adbBin = rootManager.checkAdbBinary()
                appendLine("  ADB binary: $adbBin")
            }
            
            // Shizuku
            appendLine("Shizuku installed: ${shizukuManager.isShizukuInstalled()}")
            appendLine("Shizuku state: ${shizukuManager.state.value}")
            
            // Wireless
            appendLine("Wireless supported: ${Build.VERSION.SDK_INT >= Build.VERSION_CODES.R}")
            
            // Network interfaces
            appendLine()
            appendLine("Network Interfaces:")
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val ni = interfaces.nextElement()
                    if (ni.isUp && !ni.isLoopback) {
                        val addrs = ni.inetAddresses.toList()
                            .filter { !it.isLoopbackAddress }
                            .map { it.hostAddress }
                        if (addrs.isNotEmpty()) {
                            appendLine("  ${ni.displayName}: ${addrs.joinToString()}")
                        }
                    }
                }
            } catch (e: Exception) {
                appendLine("  Error reading interfaces: ${e.message}")
            }
            
            // Native ADB connection
            appendLine()
            appendLine("Native ADB connected: ${adbConnectionManager.isConnected()}")
        }.also {
            DebugLog.i(TAG, "Diagnostics:\n$it")
        }
    }
    
    /**
     * Deploys scrcpy server to target device and starts it.
     * 
     * @param targetSerial Device serial (null for localhost/self)
     * @param method ADB method to use (auto-selects best if null)
     * @param options Server options
     * @return Host and port to connect to, or null on failure
     */
    suspend fun deployAndStart(
        targetSerial: String?,
        method: AdbMethod? = null,
        maxSize: Int = 0,
        bitrate: Int = 8_000_000,
        maxFps: Int = 0,
        audioEnabled: Boolean = true,
        audioDup: Boolean = false,
        displayId: Int = 0,
        crop: String? = null,
        controlEnabled: Boolean = true,
        powerOffOnClose: Boolean = false,
        clipboardAutosync: Boolean = true,
        turnScreenOff: Boolean = false,
        stayAwake: Boolean = true,
        videoSource: String = "screen",
        cameraId: String? = null,
        virtualDisplay: String? = null,
        initialPort: Int = 27183,
        videoCodec: app.p3dr0.scrcpyclient.data.model.VideoCodec = app.p3dr0.scrcpyclient.data.model.VideoCodec.H264,
        audioCodec: app.p3dr0.scrcpyclient.data.model.AudioCodec = app.p3dr0.scrcpyclient.data.model.AudioCodec.OPUS,
        displayBufferMs: Int = 0,
        videoEncoder: String? = null,
        audioEncoder: String? = null,
        customOptions: String = ""
    ): Pair<String, Int>? = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            // Clean up any existing operations on this controller before starting a new one
            cleanup()
        
        val useMethod = method ?: getBestMethod()
        
        // try to use the same port
        var currentLocalPort = initialPort
        var connectionReady = false
        var lastResult: Pair<String, Int>? = null
        
        // Try the initial port multiple times before giving up and jumping
        // This helps if a previous socket is still in a slightly lingering state.
        for (portOffset in 0..1) {
            currentLocalPort = initialPort + portOffset
            var bindRetries = if (portOffset == 0) 2 else 1 // Be fast
            
            while (bindRetries > 0) {
                try {
                    lastResult = attemptDeployWithPort(
                        targetSerial, useMethod, maxSize, bitrate, maxFps, audioEnabled, audioDup,
                        displayId, crop, controlEnabled, powerOffOnClose, clipboardAutosync,
                        turnScreenOff, stayAwake, videoSource, cameraId, virtualDisplay, currentLocalPort,
                        videoCodec, audioCodec, displayBufferMs, videoEncoder, audioEncoder, customOptions
                    )
                    if (lastResult != null) {
                        connectionReady = true
                        break
                    }
                } catch (e: Exception) {
                    val isBindError = e is java.net.BindException || 
                                     e.message?.contains("EADDRINUSE") == true || 
                                     e.cause?.message?.contains("EADDRINUSE") == true
                    
                    if (isBindError && bindRetries > 1) {
                        DebugLog.w(TAG, "Port $currentLocalPort busy, retrying (${bindRetries-1} left)...")
                        kotlinx.coroutines.delay(200L)
                        bindRetries--
                        continue
                    }
                    
                    if (isBindError) {
                        DebugLog.w(TAG, "Port $currentLocalPort is busy after retries, trying next one...")
                        break
                    }
                    throw e
                }
                bindRetries = 0
            }
            if (connectionReady) break
        }
        
        lastResult
    }
}

    private suspend fun attemptDeployWithPort(
        targetSerial: String?,
        useMethod: AdbMethod,
        maxSize: Int,
        bitrate: Int,
        maxFps: Int,
        audioEnabled: Boolean,
        audioDup: Boolean,
        displayId: Int,
        crop: String?,
        controlEnabled: Boolean,
        powerOffOnClose: Boolean,
        clipboardAutosync: Boolean,
        turnScreenOff: Boolean,
        stayAwake: Boolean,
        videoSource: String,
        cameraId: String?,
        virtualDisplay: String?,
        localPort: Int,
        videoCodec: app.p3dr0.scrcpyclient.data.model.VideoCodec,
        audioCodec: app.p3dr0.scrcpyclient.data.model.AudioCodec,
        displayBufferMs: Int,
        videoEncoder: String?,
        audioEncoder: String?,
        customOptions: String
    ): Pair<String, Int>? = withContext(Dispatchers.IO) {
        
        var useMethod = useMethod
        if (targetSerial != null && !isLocalAddress(targetSerial)) {
            if (useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) {
                DebugLog.i(TAG, "Target device $targetSerial is remote. Overriding connection method to WIRELESS.")
                useMethod = AdbMethod.WIRELESS
            }
        }
        
        // Smart "Auto" refinement for Root and Shizuku
        var refinedSerial = targetSerial
        
        // Keep the per-instance random SCID stable for this controller so the
        // server and the forwarder always agree on the socket name.
        val socketName = "localabstract:scrcpy_%08x".format(_lastScid)
        
        // Strip the local IP if we are using Root or Shizuku, as they can run local shell commands.
        // DO NOT strip for Wireless, as it requires a Paired TCP connection to gain shell permissions.
        if ((useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) && targetSerial != null) {
            if (isLocalAddress(targetSerial)) {
                 DebugLog.i(TAG, "Target $targetSerial is local. Using efficient local loopback for $useMethod.")
                 refinedSerial = null 
            }
        }
        
        if (refinedSerial != null && refinedSerial.contains(".")) {
             // Establish a Native ADB connection over TCP (used for remote devices and wireless pairing loopback)
             val port = if (refinedSerial.contains(":")) refinedSerial.substringAfter(":").toIntOrNull() ?: 5555 else 5555
             val host = refinedSerial.substringBefore(":")
             DebugLog.i(TAG, "Connecting via Native ADB to $host:$port")
             
             val connected = adbConnectionManager.connectToDevice(host, port)
             if (!connected) {
                 val error = "Failed to establish ADB connection to $host:$port. " +
                     "Ensure wireless debugging is enabled and the device is paired."
                 DebugLog.e(TAG, error)
                 _state.value = AdbOperationState.Error(
                     message = error,
                     method = useMethod,
                     step = "native_connect"
                 )
                 return@withContext null
             }
             
             // Setup port forwarding for Wireless ADB
             forwardJob = adbConnectionManager.forwardPort(localPort, socketName)
             lastForwardedPort = localPort
             lastAdbMethod = useMethod
             lastTargetSerial = refinedSerial
             DebugLog.i(TAG, "Port forwarder established for Wireless ADB: localhost:$localPort -> $socketName")
        }
        
        DebugLog.i(TAG, "Deploying server using $useMethod to ${refinedSerial ?: "localhost"}")
        
        try {
            // Step 1: Extract server from assets
            val serverFile = extractServerFromAssets()
            if (serverFile == null) {
                forwardJob?.cancelAndJoin()
                forwardJob = null
                removeTargetedForwarding(useMethod, refinedSerial, localPort)
                _state.value = AdbOperationState.Error(
                    message = "Failed to extract scrcpy server from APK assets",
                    method = useMethod,
                    step = "extract_server"
                )
                return@withContext null
            }
            
            // Step 2: Push server
            _state.value = AdbOperationState.PushingServer
            DebugLog.i(TAG, "Step 2: Pushing server (method=$useMethod, target=${refinedSerial ?: "local"})")
            val pushSuccess = when {
                refinedSerial != null && refinedSerial.contains(".") -> {
                     adbConnectionManager.pushFile(serverFile.absolutePath, "/data/local/tmp/$SERVER_FILENAME")
                }
                useMethod == AdbMethod.SHIZUKU -> {
                    if (refinedSerial != null) {
                        shizukuManager.pushServer(refinedSerial)
                    } else {
                        shizukuManager.executeCommand(
                            "cp '${serverFile.absolutePath}' /data/local/tmp/$SERVER_FILENAME"
                        ) != null
                    }
                }
                useMethod == AdbMethod.ROOT -> {
                    if (refinedSerial != null) {
                        rootManager.pushServerToDevice(refinedSerial, serverFile.absolutePath)
                    } else {
                        rootManager.pushServer(serverFile.absolutePath)
                    }
                }
                useMethod == AdbMethod.WIRELESS -> {
                     if (refinedSerial != null && refinedSerial.contains(".")) {
                         DebugLog.i(TAG, "Wireless method: Native push to $refinedSerial")
                         adbConnectionManager.pushFile(serverFile.absolutePath, "/data/local/tmp/$SERVER_FILENAME")
                     } else if (refinedSerial == null) {
                         DebugLog.i(TAG, "Wireless method: Local loopback testing, falling back to internal copy")
                         try {
                             val source = File(serverFile.absolutePath)
                             val dest = File("/data/local/tmp/$SERVER_FILENAME")
                             source.copyTo(dest, overwrite = true)
                             true
                         } catch (e: Exception) {
                             DebugLog.w(TAG, "Local internal copy failed: ${e.message}")
                             false
                         }
                     } else {
                         DebugLog.w(TAG, "Wireless method: unsupported push target")
                         false
                     }
                }
                useMethod == AdbMethod.MANUAL -> {
                    DebugLog.w(TAG, "Manual method â€” server must be pushed externally")
                    true
                }
                else -> false
            }
            
            if (!pushSuccess && useMethod !in listOf(AdbMethod.WIRELESS, AdbMethod.MANUAL)) {
                forwardJob?.cancelAndJoin()
                forwardJob = null
                removeTargetedForwarding(useMethod, refinedSerial, localPort)
                _state.value = AdbOperationState.Error(
                    message = "Failed to push scrcpy server to device",
                    method = useMethod,
                    step = "push_server"
                )
                return@withContext null
            }
            
            // Step 3: Set up port forwarding
            _state.value = AdbOperationState.ForwardingPort
            DebugLog.i(TAG, "Step 3: Port forwarding (method=$useMethod)")
            val forwardSuccess = when {
                refinedSerial != null && refinedSerial.contains(".") -> {
                    // Native ADB: no explicit forwarding needed, we connect directly via ADB stream
                    true
                }
                useMethod == AdbMethod.SHIZUKU -> {
                    if (refinedSerial != null) {
                        shizukuManager.setupForwarding(refinedSerial, localPort, socketName)
                    } else {
                        // Local Shizuku doesn't need explicit forward, server listens on socketName
                        true
                    }
                }
                useMethod == AdbMethod.ROOT -> {
                    if (refinedSerial != null) {
                        rootManager.forwardPort(refinedSerial, localPort, socketName)
                    } else {
                        rootManager.setupLocalForwarding(localPort, socketName)
                    }
                }
                else -> true
            }
            
            if (forwardSuccess) {
                lastForwardedPort = localPort
                lastAdbMethod = useMethod
                lastTargetSerial = refinedSerial
            } else if (useMethod !in listOf(AdbMethod.WIRELESS, AdbMethod.MANUAL)) {
                forwardJob?.cancelAndJoin()
                forwardJob = null
                _state.value = AdbOperationState.Error(
                    message = "Failed to set up port forwarding",
                    method = useMethod,
                    step = "port_forward"
                )
                return@withContext null
            }
            
            // Step 3.5: Ensure execute permissions
            _state.value = AdbOperationState.StartingServer
            val chmodCmd = "chmod 755 /data/local/tmp/$SERVER_FILENAME"
            DebugLog.i(TAG, "Step 3.5: Setting permissions: $chmodCmd (method=$useMethod)")
            
            try {
                when (useMethod) {
                    AdbMethod.SHIZUKU -> shizukuManager.executeCommand(chmodCmd)
                    AdbMethod.ROOT -> rootManager.executeAsRoot(chmodCmd)
                    AdbMethod.WIRELESS -> {
                        if (refinedSerial != null && (refinedSerial.contains(".") || refinedSerial.contains(":"))) {
                             adbConnectionManager.executeCommand(chmodCmd)
                        } else if (refinedSerial == null) {
                             // Local loopback shell
                             Runtime.getRuntime().exec(arrayOf("sh", "-c", chmodCmd)).waitFor()
                        }
                    }
                    else -> {}
                }
            } catch (e: Exception) {
                DebugLog.w(TAG, "chmod failed: ${e.message}")
            }
            
            val command = buildServerCommand(
                maxSize = maxSize,
                bitrate = bitrate,
                maxFps = maxFps,
                audioEnabled = audioEnabled,
                audioDup = audioDup,
                displayId = displayId,
                scid = _lastScid,
                crop = crop,
                controlEnabled = controlEnabled,
                powerOffOnClose = powerOffOnClose,
                clipboardAutosync = clipboardAutosync,
                turnScreenOff = turnScreenOff,
                stayAwake = stayAwake,
                videoSource = videoSource,
                cameraId = cameraId,
                virtualDisplay = virtualDisplay,
                videoCodec = videoCodec,
                audioCodec = audioCodec,
                displayBufferMs = displayBufferMs,
                videoEncoder = videoEncoder,
                audioEncoder = audioEncoder,
                customOptions = customOptions
            )

            // Step 4: Start server
            _state.value = AdbOperationState.StartingServer
            DebugLog.i(TAG, "Step 4: Starting server (method=$useMethod)")
            DebugLog.d(TAG, "Server command: $command")
            val startSuccess = when {
                useMethod == AdbMethod.SHIZUKU -> {
                    if (refinedSerial != null) {
                        shizukuManager.executeCommand("sh -c \"$command\"") != null
                    } else {
                        shizukuManager.executeCommand(command) != null
                    }
                }
                useMethod == AdbMethod.ROOT -> {
                    rootManager.executeAsRoot(command) != null
                }
                useMethod == AdbMethod.WIRELESS -> {
                    if (refinedSerial != null && (refinedSerial.contains(".") || refinedSerial.contains(":"))) {
                        // Trigger server via Native ADB shell (which is already connected!)
                        // Use persistent execution to capture logs and manage lifecycle.
                        serverJob?.cancel()
                        serverJob = adbConnectionManager.executeCommandPersistent(command)
                        serverJob != null
                    } else if (refinedSerial == null) {
                        // Local loopback testing on the device â€” execute directly via Runtime shell.
                        try {
                            Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
                            true
                        } catch (e: Exception) {
                            DebugLog.w(TAG, "Local shell execution failed: ${e.message}")
                            false
                        }
                    } else {
                        DebugLog.w(TAG, "Wireless method requires Native ADB connection or manual start")
                        true
                    }
                }
                useMethod == AdbMethod.MANUAL -> {
                    DebugLog.w(TAG, "Manual method â€” server must be started externally")
                    true
                }
                // Generic fallback for any other Native ADB-like connection
                refinedSerial != null && (refinedSerial.contains(".") || refinedSerial.contains(":")) -> {
                    serverJob?.cancel()
                    serverJob = adbConnectionManager.executeCommandPersistent(command)
                    serverJob != null
                }
                else -> false
            }
            
            if (!startSuccess && useMethod !in listOf(AdbMethod.WIRELESS, AdbMethod.MANUAL)) {
                serverJob?.cancelAndJoin()
                serverJob = null
                forwardJob?.cancelAndJoin()
                forwardJob = null
                removeTargetedForwarding(useMethod, refinedSerial, localPort)
                _state.value = AdbOperationState.Error(
                    message = "Failed to start scrcpy server",
                    method = useMethod,
                    step = "start_server"
                )
                return@withContext null
            }
            
            kotlinx.coroutines.delay(2000)
            
            // Determine host
            val host = when {
                refinedSerial == null -> "localhost"
                useMethod == AdbMethod.WIRELESS -> "localhost" // Standard TCP connected to our local forwarder
                else -> "localhost" // Forwarded through ADB
            }
            
            _state.value = AdbOperationState.Ready(host, localPort)
            DebugLog.i(TAG, "Server deployed successfully: $host:$localPort")
            
            // Track for cleanup
            lastTargetSerial = refinedSerial
            lastAdbMethod = useMethod
            lastForwardedPort = localPort
            
            host to localPort
            
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Never swallow cancellation: cleanup is handled by the caller.
            throw e
        } catch (e: Exception) {
            DebugLog.e(TAG, "Deploy failed", e)
            serverJob?.cancelAndJoin()
            serverJob = null
            forwardJob?.cancelAndJoin()
            forwardJob = null
            removeTargetedForwarding(useMethod, refinedSerial, localPort)
            _state.value = AdbOperationState.Error(
                message = e.message ?: "Unknown deployment error",
                method = useMethod,
                step = "deploy",
                cause = e
            )
            null
        }
    }

    private suspend fun removeTargetedForwarding(method: AdbMethod, serial: String?, port: Int) {
        try {
            when (method) {
                AdbMethod.SHIZUKU -> {
                    if (serial != null) shizukuManager.removeForwarding(serial, port)
                }
                AdbMethod.ROOT -> {
                    if (serial != null) {
                        rootManager.removeForwarding(serial, port)
                    } else {
                        rootManager.stopLocalForwarding(port)
                    }
                }
                else -> {}
            }
        } catch (e: Exception) {
            DebugLog.w(TAG, "Error removing targeted port forwarding for $port", e)
        }
    }
    
    /**
     * Pushes a file to the target device.
     */
    suspend fun pushFile(
        targetSerial: String?,
        localPath: String,
        remotePath: String,
        method: AdbMethod? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var useMethod = method ?: getBestMethod()
        if (targetSerial != null && !isLocalAddress(targetSerial)) {
            if (useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) {
                useMethod = AdbMethod.WIRELESS
            }
        }
        
        DebugLog.i(TAG, "Pushing file $localPath to $remotePath using $useMethod")
        
        try {
            when (useMethod) {
                AdbMethod.SHIZUKU -> {
                    if (targetSerial != null) {
                        shizukuManager.pushFileToDevice(targetSerial, localPath, remotePath)
                    } else {
                        shizukuManager.executeCommand("cp '$localPath' '$remotePath'") != null
                    }
                }
                AdbMethod.ROOT -> {
                    if (targetSerial != null) {
                        rootManager.pushFileToDevice(targetSerial, localPath, remotePath)
                    } else {
                        rootManager.pushFile(localPath, remotePath)
                    }
                }
                AdbMethod.WIRELESS, AdbMethod.MANUAL -> {
                    if (targetSerial != null && !isLocalAddress(targetSerial) && targetSerial.contains(".")) {
                        // Remote/paired device over TCP
                        adbConnectionManager.pushFile(localPath, remotePath)
                    } else if (targetSerial == null || isLocalAddress(targetSerial)) {
                        // Local loopback testing on the device
                        try {
                            val source = File(localPath)
                            val dest = File(remotePath)
                            // Note: Writing to /data/local/tmp from the app process might be restricted by SELinux, 
                            // but this is the only way to "push" to the local device without pushing via localhost ADB.
                            source.copyTo(dest, overwrite = true)
                            true
                        } catch (e: Exception) {
                            DebugLog.w(TAG, "Local file copy failed (likely SELinux restriction on $remotePath): ${e.message}")
                            false
                        }
                    } else {
                        DebugLog.w(TAG, "Push file not supported for $useMethod without IP")
                        false
                    }
                }
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Push file failed", e)
            false
        }
    }

    /**
     * Pulls a file from the remote device to an OutputStream.
     */
    suspend fun pullFile(
        targetSerial: String?,
        remotePath: String,
        outputStream: java.io.OutputStream,
        method: AdbMethod? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var useMethod = method ?: getBestMethod()
        if (targetSerial != null && !isLocalAddress(targetSerial)) {
            if (useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) {
                useMethod = AdbMethod.WIRELESS
            }
        }
        DebugLog.i(TAG, "Pulling file $remotePath to stream using $useMethod")

        try {
            when (useMethod) {
                AdbMethod.SHIZUKU -> {
                    // Shizuku pull is tricky for streams, might need to pull to a temp file first
                    val tempFile = File(context.cacheDir, "pull_temp_${System.currentTimeMillis()}")
                    val success = if (targetSerial != null) {
                        adbConnectionManager.executeCommand("adb -s $targetSerial pull ${shellQuote(remotePath)} ${shellQuote(tempFile.absolutePath)}")?.contains("pulled") == true
                    } else {
                        shizukuManager.executeCommand("cp ${shellQuote(remotePath)} ${shellQuote(tempFile.absolutePath)}") != null
                    }
                    if (success && tempFile.exists()) {
                        tempFile.inputStream().use { it.copyTo(outputStream) }
                        tempFile.delete()
                        true
                    } else {
                        tempFile.delete()
                        false
                    }
                }
                AdbMethod.ROOT -> {
                    val tempFile = File(context.cacheDir, "pull_temp_${System.currentTimeMillis()}")
                    val success = if (targetSerial != null) {
                        rootManager.executeAsRoot("adb -s $targetSerial pull ${shellQuote(remotePath)} ${shellQuote(tempFile.absolutePath)}") != null
                    } else {
                        rootManager.executeAsRoot("cp ${shellQuote(remotePath)} ${shellQuote(tempFile.absolutePath)}") != null
                    }
                    if (success && tempFile.exists()) {
                        tempFile.inputStream().use { it.copyTo(outputStream) }
                        tempFile.delete()
                        true
                    } else {
                        tempFile.delete()
                        false
                    }
                }
                AdbMethod.WIRELESS, AdbMethod.MANUAL -> {
                    if (targetSerial != null && !isLocalAddress(targetSerial) && targetSerial.contains(".")) {
                        adbConnectionManager.pullFile(remotePath, outputStream)
                    } else {
                        // Local copy from system to stream
                         try {
                            File(remotePath).inputStream().use { it.copyTo(outputStream) }
                            true
                        } catch (e: Exception) {
                            DebugLog.w(TAG, "Local file pull to stream failed: ${e.message}")
                            false
                        }
                    }
                }
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Pull file to stream failed", e)
            false
        }
    }

    /**
     * Captures a screenshot using screencap -p.
     */
    suspend fun takeScreenshot(targetSerial: String?, method: AdbMethod? = null): ByteArray? = withContext(Dispatchers.IO) {
        var useMethod = method ?: getBestMethod()
        if (targetSerial != null && !isLocalAddress(targetSerial)) {
            if (useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) {
                useMethod = AdbMethod.WIRELESS
            }
        }
        val command = "screencap -p"
        
        try {
            when (useMethod) {
                AdbMethod.WIRELESS, AdbMethod.MANUAL -> {
                    if (targetSerial != null && targetSerial.contains(".")) {
                        adbConnectionManager.executeCommandBinary(command)
                    } else {
                        // Run locally and make sure the process is reaped.
                        val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
                        try {
                            process.inputStream.readBytes()
                        } finally {
                            process.waitFor()
                            process.destroy()
                        }
                    }
                }
                // Binary-safe exec: converting the PNG through String corrupts it.
                AdbMethod.SHIZUKU -> shizukuManager.executeCommandBinary(command)
                AdbMethod.ROOT -> rootManager.executeBinaryAsRoot(command)
                else -> null
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Screenshot failed", e)
            null
        }
    }

    /**
     * Recursively pulls a directory from the remote device to a local DocumentFile.
     */
    suspend fun pullDirectory(
        targetSerial: String?,
        remotePath: String,
        localDir: DocumentFile,
        onProgress: (String) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        var useMethod = getBestMethod()
        if (targetSerial != null && !isLocalAddress(targetSerial)) {
            if (useMethod == AdbMethod.ROOT || useMethod == AdbMethod.SHIZUKU) {
                useMethod = AdbMethod.WIRELESS
            }
        }
        DebugLog.i(TAG, "Pulling directory $remotePath to ${localDir.uri} using $useMethod")

        try {
            // 1. Get file list
            val findCmd = "find ${shellQuote(remotePath)} -type f"
            val fileListOutput = when (useMethod) {
                AdbMethod.WIRELESS, AdbMethod.MANUAL -> adbConnectionManager.executeCommand(findCmd)
                AdbMethod.SHIZUKU -> shizukuManager.executeCommand(findCmd)
                AdbMethod.ROOT -> rootManager.executeAsRoot(findCmd)
            } ?: return@withContext false

            val files = fileListOutput.lines().filter { it.isNotBlank() }
            if (files.isEmpty()) return@withContext true

            var allSuccess = true
            for (remoteFile in files) {
                val relativePath = remoteFile.removePrefix(remotePath).trimStart('/')
                val parts = relativePath.split('/')
                
                // Navigate/Create subdirectories
                var currentDir = localDir
                for (i in 0 until parts.size - 1) {
                    val part = parts[i]
                    val subDir = currentDir.findFile(part) ?: currentDir.createDirectory(part)
                    if (subDir != null) {
                        currentDir = subDir
                    }
                }
                
                val filename = parts.last()
                val localFile = currentDir.findFile(filename) ?: currentDir.createFile("*/*", filename)
                
                if (localFile != null) {
                    onProgress(relativePath)
                    context.contentResolver.openOutputStream(localFile.uri)?.use { outputStream ->
                        val success = pullFile(targetSerial, remoteFile, outputStream, useMethod)
                        if (!success) {
                            DebugLog.w(TAG, "Failed to pull file: $remoteFile")
                            allSuccess = false
                        }
                    }
                } else {
                    DebugLog.w(TAG, "Failed to create local file: $filename")
                    allSuccess = false
                }
            }
            allSuccess
        } catch (e: Exception) {
            DebugLog.e(TAG, "Pull directory failed", e)
            false
        }
    }
    
    /**
     * Discovers wireless devices via mDNS.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun discoverWirelessDevices(): kotlinx.coroutines.flow.Flow<DiscoveryEvent> {
        return wirelessManager?.discoverDevices() ?: kotlinx.coroutines.flow.emptyFlow()
    }
    
    /**
     * Pairs with a device using wireless debugging.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun pairWithCode(host: String, port: Int, pairingCode: String): Boolean {
        return wirelessManager?.pairWithCode(host, port, pairingCode) ?: false
    }

    /**
     * Gets the last known wireless debugging connect port from mDNS discovery.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun getLastConnectPort(): Int? {
        return wirelessManager?.lastConnectPort?.value
    }

    /**
     * Exposes the wireless debugging pairing state.
     */
    val wirelessPairingState: kotlinx.coroutines.flow.Flow<WirelessPairingState>
        get() = kotlinx.coroutines.flow.flow {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wirelessManager?.state?.collect { emit(it) } ?: emit(WirelessPairingState.Idle)
            } else {
                emit(WirelessPairingState.Idle)
            }
        }
    
    
    /**
     * Lists available target devices from all methods.
     */
    suspend fun listDevices(): List<String> = withContext(Dispatchers.IO) {
        val methods = _availableMethods.value
        val devices = mutableSetOf<String>()
        
        DebugLog.d(TAG, "Listing devices (methods: $methods)")
        
        if (methods.contains(AdbMethod.SHIZUKU)) {
            val shizukuDevices = shizukuManager.listDevices()
            DebugLog.d(TAG, "Shizuku devices: $shizukuDevices")
            devices.addAll(shizukuDevices)
        }
        
        if (methods.contains(AdbMethod.ROOT)) {
            val rootDevices = rootManager.listDevices()
            DebugLog.d(TAG, "Root devices: $rootDevices")
            devices.addAll(rootDevices)
        }
        
        DebugLog.i(TAG, "Total devices found: ${devices.size}")
        devices.toList()
    }

    /**
     * Internal cleanup of all active ADB operations.
     */
    private suspend fun cleanup() {
        DebugLog.d(TAG, "Cleaning up ADB resources (state: ${_state.value})...")
        
        // Explicitly reset state to Idle to unfreeze UI navigation
        _state.value = AdbOperationState.Idle
        
        serverJob?.cancelAndJoin()
        serverJob = null
        
        forwardJob?.cancelAndJoin()
        forwardJob = null
        
        // Targeted port forward removal
        val port = lastForwardedPort
        val method = lastAdbMethod
        val serial = lastTargetSerial
        
        if (port != null && method != null) {
            try {
                when (method) {
                    AdbMethod.SHIZUKU -> {
                        if (serial != null) shizukuManager.removeForwarding(serial, port)
                    }
                    AdbMethod.ROOT -> {
                        if (serial != null) {
                            rootManager.removeForwarding(serial, port)
                        } else {
                            rootManager.stopLocalForwarding(port)
                        }
                    }
                    else -> {}
                }
            } catch (e: Exception) {
                DebugLog.w(TAG, "Error removing port forwarding during cleanup", e)
            }
        }
        
        lastForwardedPort = null
        lastAdbMethod = null
        lastTargetSerial = null
        
        try {
            adbConnectionManager.closeAwait()
        } catch (e: Exception) {
            DebugLog.w(TAG, "Error closing adbConnectionManager", e)
        }
    }

    /**
     * Stops all active ADB operations (server, port forwarding).
     */
    suspend fun stopAllOperations() = operationMutex.withLock {
        DebugLog.i(TAG, "Stopping all active ADB operations...")
        cleanup()
    }
    
    private fun extractServerFromAssets(): File? {
        return try {
            val tempFile = File(context.cacheDir, SERVER_FILENAME)
            context.assets.open(SERVER_FILENAME).use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            DebugLog.d(TAG, "Server extracted to ${tempFile.absolutePath} (${tempFile.length()} bytes)")
            tempFile
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to extract server from assets", e)
            null
        }
    }
    
    private fun buildServerCommand(
        maxSize: Int,
        bitrate: Int,
        maxFps: Int,
        audioEnabled: Boolean,
        audioDup: Boolean = false,
        displayId: Int = 0,
        scid: Int = -1,
        crop: String? = null,
        controlEnabled: Boolean = true,
        powerOffOnClose: Boolean = false,
        clipboardAutosync: Boolean = true,
        turnScreenOff: Boolean = false,
        stayAwake: Boolean = true,
        videoSource: String = "screen",
        cameraId: String? = null,
        virtualDisplay: String? = null,
        videoCodec: app.p3dr0.scrcpyclient.data.model.VideoCodec = app.p3dr0.scrcpyclient.data.model.VideoCodec.H264,
        audioCodec: app.p3dr0.scrcpyclient.data.model.AudioCodec = app.p3dr0.scrcpyclient.data.model.AudioCodec.OPUS,
        displayBufferMs: Int = 0,
        videoEncoder: String? = null,
        audioEncoder: String? = null,
        customOptions: String = ""
    ): String {
        return buildString {
            append("CLASSPATH=/data/local/tmp/$SERVER_FILENAME /system/bin/app_process / com.genymobile.scrcpy.Server ${Constants.SCRCPY_SERVER_VERSION} ")
            append("tunnel_forward=true send_dummy_byte=false cleanup=true")
            
            if (scid >= 0) {
                append(" scid=%08x".format(scid))
            }
            
            if (videoSource == "camera") {
                append(" video_source=camera")
                if (!cameraId.isNullOrBlank()) append(" camera_id=$cameraId")
            } else {
                if (!virtualDisplay.isNullOrBlank()) {
                    append(" new_display=$virtualDisplay")
                } else if (displayId != 0) {
                    append(" display_id=$displayId")
                }
            }
            
            if (maxSize > 0) {
                append(" max_size=$maxSize")
            }
            if (bitrate != 8_000_000) append(" video_bit_rate=$bitrate")
            if (maxFps > 0) append(" max_fps=$maxFps")
            
            append(" video_codec=${videoCodec.name.lowercase()}")
            if (!videoEncoder.isNullOrBlank()) append(" video_encoder=$videoEncoder")

            if (!audioEnabled) {
                append(" audio=false")
            } else {
                append(" audio_codec=${audioCodec.name.lowercase()}")
                if (audioDup) append(" audio_dup=true")
                if (!audioEncoder.isNullOrBlank()) append(" audio_encoder=$audioEncoder")
            }
            
            if (!crop.isNullOrBlank()) append(" crop=$crop")
            if (!controlEnabled) append(" control=false")
            if (powerOffOnClose) append(" power_off_on_close=true")
            if (!clipboardAutosync) append(" clipboard_autosync=false")
            // With control enabled, the screen is turned off through a control
            // message after connecting (like scrcpy). Without control, fall
            // back to the screen-off timeout, which conflicts with stay_awake.
            val screenOffViaTimeout = turnScreenOff && !controlEnabled
            if (screenOffViaTimeout) append(" screen_off_timeout=0")
            append(" stay_awake=${stayAwake && !screenOffViaTimeout}")
            if (customOptions.isNotBlank()) append(" $customOptions")
        }
    }
    
    /**
     * Checks if the serial (IP:Port or just IP) belongs to this device.
     */
    private fun isLocalAddress(serial: String): Boolean {
        return try {
            val host = if (serial.contains(":")) serial.substringBefore(":") else serial
            
            if (host == "localhost" || host == "127.0.0.1" || host == "::1") return true
            
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var isLocal = false
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address.hostAddress == host) {
                        isLocal = true
                        break
                    }
                }
                if (isLocal) break
            }
            isLocal
        } catch (e: Exception) {
            DebugLog.w(TAG, "Failed to check local address: $serial", e)
            false
        }
    }

    suspend fun disconnect() = operationMutex.withLock {
        DebugLog.i(TAG, "Disconnecting ADB controller...")
        cleanup()
    }
}


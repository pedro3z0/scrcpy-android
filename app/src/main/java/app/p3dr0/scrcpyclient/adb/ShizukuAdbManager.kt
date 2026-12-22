package app.p3dr0.scrcpyclient.adb

import android.content.Context
import android.content.pm.PackageManager
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.DebugLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * State of Shizuku availability.
 */
sealed class ShizukuState {
    data object NotInstalled : ShizukuState()
    data object NotRunning : ShizukuState()
    data object PermissionDenied : ShizukuState()
    data object Ready : ShizukuState()
}

/**
 * Manages ADB operations via Shizuku.
 * 
 * Shizuku allows apps to use ADB-level APIs without root.
 * User must have Shizuku installed and activated.
 */
@Singleton
class ShizukuAdbManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "ShizukuAdbManager"
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 1001
        private const val SERVER_FILENAME = "scrcpy-server.jar"
    }
    
    private val _state = MutableStateFlow<ShizukuState>(ShizukuState.NotInstalled)
    
    /** Current Shizuku state. */
    val state: StateFlow<ShizukuState> = _state.asStateFlow()
    
    private var hasAdbBinary: Boolean? = null
    
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        DebugLog.i(TAG, "Shizuku binder received")
        checkPermission()
    }
    
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        DebugLog.w(TAG, "Shizuku binder dead")
        _state.value = ShizukuState.NotRunning
    }
    
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE) {
            _state.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                DebugLog.i(TAG, "Shizuku permission granted")
                ShizukuState.Ready
            } else {
                DebugLog.w(TAG, "Shizuku permission denied")
                ShizukuState.PermissionDenied
            }
        }
    }
    
    /** Initializes Shizuku listeners. Call from Application.onCreate(). */
    fun init() {
        if (!isShizukuInstalled()) {
            _state.value = ShizukuState.NotInstalled
            DebugLog.d(TAG, "Shizuku not installed")
            return
        }
        
        Shizuku.addBinderReceivedListener(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        
        if (Shizuku.pingBinder()) {
            checkPermission()
        } else {
            _state.value = ShizukuState.NotRunning
            DebugLog.w(TAG, "Shizuku not running (binder ping failed)")
        }
    }
    
    /** Cleans up Shizuku listeners. */
    fun destroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
    }
    
    /** Checks if Shizuku is installed. */
    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }
    
    /** Requests Shizuku permission if not already granted. */
    fun requestPermission() {
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            _state.value = ShizukuState.Ready
        } else if (Shizuku.shouldShowRequestPermissionRationale()) {
            _state.value = ShizukuState.PermissionDenied
        } else {
            Shizuku.requestPermission(REQUEST_CODE)
        }
    }
    
    private fun checkPermission() {
        _state.value = if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            DebugLog.i(TAG, "Shizuku permission confirmed")
            ShizukuState.Ready
        } else {
            DebugLog.w(TAG, "Shizuku permission not granted")
            ShizukuState.PermissionDenied
        }
    }

    /**
     * Checks if the `adb` binary is available via Shizuku shell.
     */
    private suspend fun checkAdbBinary(): Boolean {
        if (hasAdbBinary != null) return hasAdbBinary!!
        val result = executeCommand("which adb 2>/dev/null || command -v adb 2>/dev/null")
        hasAdbBinary = !result.isNullOrBlank()
        DebugLog.i(TAG, "ADB binary via Shizuku: $hasAdbBinary (path: ${result?.trim()})")
        return hasAdbBinary!!
    }
    
    /**
     * Executes a shell command via Shizuku.
     * 
     * @param command The command to execute
     * @return Command output or null on failure
     */
    private fun newShellProcess(command: String): java.lang.Process {
        val newProcessMethod = rikka.shizuku.Shizuku::class.java.getMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        return newProcessMethod.invoke(null, arrayOf("sh", "-c", command), null, null) as java.lang.Process
    }

    suspend fun executeCommand(command: String): String? = withContext(Dispatchers.IO) {
        if (_state.value != ShizukuState.Ready) {
            DebugLog.w(TAG, "Shizuku not ready (state: ${_state.value}), cannot execute: $command")
            return@withContext null
        }
        
        try {
            DebugLog.d(TAG, "Shizuku exec: $command")
            // Merge stderr into stdout: draining them sequentially can deadlock
            // if the child fills the stderr pipe while we block on stdout.
            val process = newShellProcess("$command 2>&1")

            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()

            if (exitCode != 0) {
                DebugLog.w(TAG, "Shizuku command exited with code $exitCode: ${output.take(300)}")
                null
            } else {
                output.trim()
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Shizuku command execution failed: $command", e)
            null
        }
    }

    /**
     * Executes a command whose stdout is binary (e.g. `screencap -p`).
     * stderr is drained separately so it cannot corrupt the output.
     */
    suspend fun executeCommandBinary(command: String): ByteArray? = withContext(Dispatchers.IO) {
        if (_state.value != ShizukuState.Ready) return@withContext null
        try {
            DebugLog.d(TAG, "Shizuku exec (binary): $command")
            val process = newShellProcess(command)
            kotlinx.coroutines.coroutineScope {
                val errorJob = launch(Dispatchers.IO) { process.errorStream.readBytes() }
                val output = process.inputStream.readBytes()
                val exitCode = process.waitFor()
                errorJob.join()
                if (exitCode != 0) null else output
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Shizuku binary command failed: $command", e)
            null
        }
    }
    
    /** Pushes the scrcpy server to a device. */
    suspend fun pushServer(targetSerial: String): Boolean = withContext(Dispatchers.IO) {
        if (_state.value != ShizukuState.Ready) return@withContext false
        
        try {
            val serverFile = extractServerToTemp()
            if (serverFile == null) {
                DebugLog.e(TAG, "Failed to extract server from assets")
                return@withContext false
            }
            
            if (!checkAdbBinary()) {
                DebugLog.e(TAG, "Cannot push server to $targetSerial: adb binary not available via Shizuku")
                serverFile.delete()
                return@withContext false
            }
            
            DebugLog.i(TAG, "Pushing server to $targetSerial via Shizuku")
            val result = executeCommand(
                "adb -s $targetSerial push ${serverFile.absolutePath} /data/local/tmp/$SERVER_FILENAME"
            )
            
            serverFile.delete()
            
            val success = result?.contains("pushed") == true || result?.contains("100%") == true
            if (!success) {
                DebugLog.e(TAG, "Server push failed. Output: $result")
            }
            success
        } catch (e: Exception) {
            DebugLog.e(TAG, "Push server failed", e)
            false
        }
    }
    
    /** Pushes a file to a remote device. */
    suspend fun pushFileToDevice(targetSerial: String, localPath: String, remotePath: String): Boolean = withContext(Dispatchers.IO) {
        if (_state.value != ShizukuState.Ready) return@withContext false
        
        if (!checkAdbBinary()) {
            DebugLog.e(TAG, "Cannot push file to $targetSerial: adb binary not available")
            return@withContext false
        }
        
        try {
            DebugLog.i(TAG, "Pushing file to $targetSerial: $localPath -> $remotePath")
            val result = executeCommand(
                "adb -s $targetSerial push '$localPath' '$remotePath'"
            )
            val success = result?.contains("pushed") == true || result?.contains("100%") == true
            if (!success) {
                DebugLog.e(TAG, "File push failed. Output: $result")
            }
            success
        } catch (e: Exception) {
            DebugLog.e(TAG, "Push file failed", e)
            false
        }
    }
    
    /** Starts the scrcpy server on a device. */
    suspend fun startServer(
        targetSerial: String,
        tunnelForward: Boolean = true,
        maxSize: Int = 0,
        bitrate: Int = 8_000_000,
        maxFps: Int = 0,
        audioEnabled: Boolean = true,
        displayId: Int = 0,
        crop: String? = null,
        controlEnabled: Boolean = true,
        powerOffOnClose: Boolean = false,
        clipboardAutosync: Boolean = true,
        turnScreenOff: Boolean = false,
        stayAwake: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (_state.value != ShizukuState.Ready) return@withContext false
        
        try {
            val command = buildString {
                append("adb -s $targetSerial shell ")
                append("CLASSPATH=/data/local/tmp/$SERVER_FILENAME ")
                append("app_process / com.genymobile.scrcpy.Server ${Constants.SCRCPY_SERVER_VERSION} ")
                append("tunnel_forward=$tunnelForward send_dummy_byte=false")
                if (maxSize > 0) append(" max_size=$maxSize")
                if (bitrate != 8_000_000) append(" video_bit_rate=$bitrate")
                if (maxFps > 0) append(" max_fps=$maxFps")
                if (!audioEnabled) append(" audio=false")
                if (displayId != 0) append(" display_id=$displayId")
                if (!crop.isNullOrBlank()) append(" crop=$crop")
                if (!controlEnabled) append(" control=false")
                if (powerOffOnClose) append(" power_off_on_close=true")
                if (!clipboardAutosync) append(" clipboard_autosync=false")
                val screenOffViaTimeout = turnScreenOff && !controlEnabled
                if (screenOffViaTimeout) append(" screen_off_timeout=0")
                append(" stay_awake=${stayAwake && !screenOffViaTimeout}")
            }
            
            DebugLog.i(TAG, "Starting server on $targetSerial via Shizuku")
            executeCommand("$command &")
            Thread.sleep(500)
            true
        } catch (e: Exception) {
            DebugLog.e(TAG, "Start server failed", e)
            false
        }
    }
    
    /** Sets up ADB port forwarding. */
    suspend fun setupForwarding(targetSerial: String, localPort: Int = 27183, socketName: String = "localabstract:scrcpy"): Boolean {
        if (!checkAdbBinary()) {
            DebugLog.e(TAG, "Cannot setup forwarding: adb binary not available")
            return false
        }
        DebugLog.i(TAG, "Setting up forwarding: TCP:$localPort -> $targetSerial:$socketName")
        val result = executeCommand(
            "adb -s $targetSerial forward tcp:$localPort $socketName"
        )
        val success = result?.contains("error")?.not() ?: false
        if (!success) {
            DebugLog.e(TAG, "Forwarding failed. Output: $result")
        }
        return success
    }
    
    /** Removes ADB port forwarding. */
    suspend fun removeForwarding(targetSerial: String, localPort: Int): Boolean {
        if (!checkAdbBinary()) return false
        DebugLog.i(TAG, "Removing forwarding: TCP:$localPort for $targetSerial")
        val result = executeCommand("adb -s $targetSerial forward --remove tcp:$localPort")
        return result?.contains("error")?.not() ?: true
    }
    
    /**
     * Gets list of connected devices.
     * Falls back to empty list if adb binary is unavailable.
     */
    suspend fun listDevices(): List<String> {
        if (!checkAdbBinary()) {
            DebugLog.w(TAG, "Cannot list devices via Shizuku: adb binary not available")
            return emptyList()
        }
        
        val output = executeCommand("adb devices") ?: return emptyList()
        
        val devices = output.lines()
            .drop(1)
            .filter { it.contains("\tdevice") }
            .map { it.split("\t").first() }
        
        DebugLog.i(TAG, "Found ${devices.size} devices via Shizuku: $devices")
        return devices
    }

    /** Connects to a remote device via TCP/IP using Shizuku. */
    suspend fun connectDevice(host: String, port: Int): Boolean {
        if (!checkAdbBinary()) {
            DebugLog.e(TAG, "Cannot connect to remote device via Shizuku: adb binary not available")
            return false
        }
        DebugLog.i(TAG, "Connecting to $host:$port via Shizuku adb")
        val result = executeCommand("adb connect $host:$port")
        val success = result?.contains("connected to") == true
        if (success) {
            DebugLog.i(TAG, "Connected: $result")
        } else {
            DebugLog.e(TAG, "Connection failed. Output: $result")
        }
        return success
    }
    
    private fun extractServerToTemp(): File? {
        return try {
            val tempFile = File(context.cacheDir, SERVER_FILENAME)
            context.assets.open(SERVER_FILENAME).use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to extract server from assets", e)
            null
        }
    }
}


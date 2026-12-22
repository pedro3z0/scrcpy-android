package app.p3dr0.scrcpyclient.adb

import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ADB manager using root access.
 *
 * Executes ADB-like operations directly via su shell.
 * Handles both local operations (on this device) and remote operations
 * (on other devices if the `adb` binary is available).
 */
@Singleton
class RootAdbManager @Inject constructor() {
    companion object {
        private const val TAG = "RootAdbManager"
        private const val SERVER_PATH = "/data/local/tmp/scrcpy-server.jar"
    }
    
    private var hasRoot: Boolean? = null
    private var hasAdbBinary: Boolean? = null
    
    /**
     * Checks if device has root access.
     */
    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        if (hasRoot != null) return@withContext hasRoot!!
        
        try {
            DebugLog.d(TAG, "Checking root availability...")
            val process = Runtime.getRuntime().exec("su -c id")
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = reader.readText()
            process.waitFor()
            
            hasRoot = output.contains("uid=0") || process.exitValue() == 0
            DebugLog.i(TAG, "Root available: $hasRoot (output: ${output.trim()})")
            hasRoot!!
        } catch (e: Exception) {
            DebugLog.w(TAG, "Root not available: ${e.message}")
            hasRoot = false
            false
        }
    }

    /**
     * Checks if the `adb` binary is accessible from this device's shell.
     * Most rooted devices do NOT have the adb CLI tool installed.
     */
    suspend fun checkAdbBinary(): Boolean = withContext(Dispatchers.IO) {
        if (hasAdbBinary != null) return@withContext hasAdbBinary!!
        
        try {
            val result = executeAsRoot("which adb 2>/dev/null || command -v adb 2>/dev/null")
            hasAdbBinary = !result.isNullOrBlank()
            DebugLog.i(TAG, "ADB binary available: $hasAdbBinary (path: ${result?.trim()})")
            hasAdbBinary!!
        } catch (e: Exception) {
            DebugLog.w(TAG, "ADB binary check failed", e)
            hasAdbBinary = false
            false
        }
    }
    
    /**
     * Executes a command as root.
     * 
     * @param command The command to execute
     * @return Command output, or null if failed
     */
    suspend fun executeAsRoot(command: String): String? = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) {
            DebugLog.w(TAG, "Root not available, cannot execute: $command")
            return@withContext null
        }
        
        try {
            DebugLog.d(TAG, "Root exec: $command")
            // Merge stderr into stdout: draining them sequentially can deadlock
            // if the child fills the stderr pipe while we block on stdout.
            val process = ProcessBuilder("su").redirectErrorStream(true).start()
            val outputStream = DataOutputStream(process.outputStream)

            outputStream.writeBytes("$command\n")
            outputStream.writeBytes("exit\n")
            outputStream.flush()

            val output = BufferedReader(InputStreamReader(process.inputStream)).readText()
            process.waitFor()

            val exitCode = process.exitValue()
            if (exitCode != 0) {
                DebugLog.w(TAG, "Root command exited with code $exitCode, output: ${output.take(200)}")
                null
            } else {
                output.trim()
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Root command failed: $command", e)
            null
        }
    }
    
    /**
     * Executes a command as root whose stdout is binary (e.g. `screencap -p`).
     * stderr is drained separately so it cannot corrupt the output.
     */
    suspend fun executeBinaryAsRoot(command: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) return@withContext null
        try {
            val process = ProcessBuilder("su").start()
            val outputStream = DataOutputStream(process.outputStream)
            outputStream.writeBytes("$command\n")
            outputStream.writeBytes("exit\n")
            outputStream.flush()

            kotlinx.coroutines.coroutineScope {
                val errorJob = launch(Dispatchers.IO) { process.errorStream.readBytes() }
                val output = process.inputStream.readBytes()
                val exitCode = process.waitFor()
                errorJob.join()
                if (exitCode != 0) null else output
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Root binary command failed: $command", e)
            null
        }
    }

    /**
     * Pushes a file to a path on device (requires root for protected paths).
     */
    suspend fun pushFile(sourcePath: String, destPath: String): Boolean {
        DebugLog.i(TAG, "Pushing file locally: $sourcePath -> $destPath")
        val result = executeAsRoot("cp '$sourcePath' '$destPath' && chmod 644 '$destPath'")
        val success = result != null
        DebugLog.i(TAG, "Local push ${if (success) "succeeded" else "failed"}")
        return success
    }
    
    /**
     * Pushes scrcpy server from app assets.
     * 
     * @param assetPath Path to server in cache (after extraction)
     * @return true if successful
     */
    suspend fun pushServer(assetPath: String): Boolean {
        return pushFile(assetPath, SERVER_PATH)
    }
    
    /**
     * Starts the scrcpy server locally (for self-mirroring or local connection).
     */
    suspend fun startServerLocal(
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
        val command = buildString {
            append("CLASSPATH=$SERVER_PATH ")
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
            append(" &")
        }
        
        DebugLog.i(TAG, "Starting scrcpy server locally")
        executeAsRoot(command) != null
    }
    
    /**
     * Sets up port forwarding for local connection.
     */
    suspend fun setupLocalForwarding(port: Int = 27183, socketName: String = "localabstract:scrcpy"): Boolean {
        val abstractName = socketName.substringAfter("localabstract:")
        DebugLog.i(TAG, "Setting up local forwarding: TCP:$port -> localabstract:$abstractName")
        // For local use, we need to use abstract socket
        // The server listens on localabstract:scrcpy[_scid]
        // We forward from TCP port to the abstract socket
        val result = executeAsRoot(
            "socat TCP-LISTEN:$port,fork,reuseaddr ABSTRACT-CONNECT:$abstractName &"
        )
        val success = result != null
        if (!success) {
            DebugLog.e(TAG, "Local forwarding setup failed. Is socat installed?")
        }
        return success
    }
    
    /**
     * Executes ADB command on a remote device via root.
     * Requires adb binary accessible from shell.
     */
    suspend fun adbCommand(targetSerial: String, command: String): String? {
        if (!checkAdbBinary()) {
            DebugLog.e(TAG, "Cannot run 'adb $command': adb binary not found on device")
            return null
        }
        val fullCommand = if (targetSerial.isNotBlank()) {
            "adb -s $targetSerial $command"
        } else {
            "adb $command"
        }
        return executeAsRoot(fullCommand)
    }
    
    /**
     * Pushes server to remote device.
     */
    suspend fun pushServerToDevice(targetSerial: String, localServerPath: String): Boolean {
        return pushFileToDevice(targetSerial, localServerPath, SERVER_PATH)
    }
    
    /**
     * Pushes a file to a remote device.
     */
    suspend fun pushFileToDevice(targetSerial: String, localPath: String, remotePath: String): Boolean {
        DebugLog.i(TAG, "Pushing file to remote device $targetSerial: $localPath -> $remotePath")
        val result = adbCommand(targetSerial, "push '$localPath' '$remotePath'")
        val success = result?.contains("pushed") == true || result?.contains("100%") == true
        if (!success) {
            DebugLog.e(TAG, "Remote push failed. Output: $result")
        }
        return success
    }
    
    /**
     * Starts server on remote device.
     */
    suspend fun startServerOnDevice(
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
        val shellCommand = buildString {
            append("CLASSPATH=$SERVER_PATH ")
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
        
        DebugLog.i(TAG, "Starting scrcpy server on remote device $targetSerial")
        adbCommand(targetSerial, "shell '$shellCommand' &") != null
    }
    
    /**
     * Sets up port forwarding to remote device.
     */
    suspend fun forwardPort(targetSerial: String, localPort: Int = 27183, socketName: String = "localabstract:scrcpy"): Boolean {
        DebugLog.i(TAG, "Forwarding TCP:$localPort -> $targetSerial:$socketName")
        val result = adbCommand(targetSerial, "forward tcp:$localPort $socketName")
        val success = result?.contains("error")?.not() ?: false
        if (!success) {
            DebugLog.e(TAG, "Port forwarding failed. Output: $result")
        }
        return success
    }

    /** Removes ADB port forwarding on a remote device. */
    suspend fun removeForwarding(targetSerial: String, localPort: Int): Boolean {
        DebugLog.i(TAG, "Removing remote forwarding: TCP:$localPort for $targetSerial")
        val result = adbCommand(targetSerial, "forward --remove tcp:$localPort")
        return result?.contains("error")?.not() ?: true
    }

    /** Stops local socat forwarders. */
    suspend fun stopLocalForwarding(localPort: Int) {
        DebugLog.i(TAG, "Stopping local socat forwarder on port $localPort")
        // Find and kill socat processes listening on this port
        // pkill -f "socat TCP-LISTEN:$localPort" is the most surgical
        executeAsRoot("pkill -f \"socat TCP-LISTEN:$localPort\"")
    }
    
    /**
     * Lists connected ADB devices.
     *
     * First attempts to use the `adb` binary. If unavailable (common on rooted devices),
     * falls back to checking for connected adbd TCP sockets and local ADB properties.
     */
    suspend fun listDevices(): List<String> {
        DebugLog.d(TAG, "Listing devices...")
        
        // Try using adb binary first
        if (checkAdbBinary()) {
            val output = executeAsRoot("adb devices") ?: return emptyList()
            val devices = output.lines()
                .drop(1)
                .filter { it.contains("\tdevice") }
                .map { it.split("\t").first() }
            DebugLog.i(TAG, "Found ${devices.size} devices via adb binary: $devices")
            return devices
        }
        
        // Fallback: no adb binary (common on rooted devices)
        DebugLog.i(TAG, "No adb binary found, using fallback device detection")
        val devices = mutableListOf<String>()
        
        // Check if ADB over TCP is enabled on this device (self-connection possible)
        val adbPort = executeAsRoot("getprop service.adb.tcp.port")?.trim()
        if (!adbPort.isNullOrBlank() && adbPort != "-1" && adbPort != "0") {
            DebugLog.d(TAG, "ADB TCP enabled on this device, port: $adbPort")
            // Self is available via localhost
            devices.add("localhost:$adbPort")
        }
        
        // Check for USB-connected devices by looking at adbd connections
        // Parse /proc/net/tcp6 for established connections to port 5555
        val netOutput = executeAsRoot("cat /proc/net/tcp6 2>/dev/null || cat /proc/net/tcp 2>/dev/null")
        if (!netOutput.isNullOrBlank()) {
            val connectedPorts = netOutput.lines()
                .filter { it.contains(" 01 ") } // ESTABLISHED state
                .mapNotNull { line ->
                    try {
                        val parts = line.trim().split("\\s+".toRegex())
                        if (parts.size >= 2) {
                            val remoteAddr = parts[2]
                            val port = remoteAddr.substringAfter(":").toInt(16)
                            if (port == 5555 || (port in 37000..44000)) port else null
                        } else null
                    } catch (_: Exception) { null }
                }
            if (connectedPorts.isNotEmpty()) {
                DebugLog.d(TAG, "Found ADB-like connections on remote ports: $connectedPorts")
            }
        }
        
        DebugLog.i(TAG, "Fallback detection found ${devices.size} devices: $devices")
        return devices
    }

    /**
     * Connects to a remote device via TCP/IP using root ADB.
     */
    suspend fun connectDevice(host: String, port: Int): Boolean {
        DebugLog.i(TAG, "Connecting to remote device $host:$port via root")
        
        if (!checkAdbBinary()) {
            DebugLog.e(TAG, "Cannot connect to remote device: adb binary not available on this device")
            return false
        }

        val result = executeAsRoot("adb connect $host:$port")
        val success = result?.contains("connected to") == true
        if (success) {
            DebugLog.i(TAG, "Connected to $host:$port: $result")
        } else {
            DebugLog.e(TAG, "Connection to $host:$port failed. Output: $result")
        }
        return success
    }
}


package app.p3dr0.scrcpyclient.network

import app.p3dr0.scrcpyclient.data.model.ConnectionConfig
import app.p3dr0.scrcpyclient.data.model.DeviceInfo
import app.p3dr0.scrcpyclient.data.model.VideoCodec
import app.p3dr0.scrcpyclient.data.model.AudioCodec
import app.p3dr0.scrcpyclient.network.protocol.AudioCodecMeta
import app.p3dr0.scrcpyclient.network.protocol.VideoCodecMeta
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.readFully
import app.p3dr0.scrcpyclient.util.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/**
 * Manages TCP socket connections to the scrcpy server.
 * Handles the connection handshake and provides access to individual streams.
 */
class SocketManager @Inject constructor() : Closeable {
    
    /** Guards all socket/stream field access against concurrent connect/close races. */
    private val mutex = Mutex()
    
    private var videoSocket: Socket? = null
    private var audioSocket: Socket? = null
    private var controlSocket: Socket? = null
    
    var videoInput: InputStream? = null
        private set
    var audioInput: InputStream? = null
        private set
    var controlInput: InputStream? = null
        private set
    var controlOutput: OutputStream? = null
        private set
    
    var deviceInfo: DeviceInfo? = null
        private set
    
    /**
     * Connects to the scrcpy server.
     * Opens up to 3 sockets (video, audio, control) based on configuration.
     * 
     * @param config Connection configuration
     * @param scid Session ID to send
     * @return DeviceInfo received from the server
     * @throws Exception on connection failure
     */
    suspend fun connect(config: ConnectionConfig, scid: Int = -1): DeviceInfo = withContext(Dispatchers.IO) {
        mutex.withLock {
        val address = InetSocketAddress(config.host, config.port)
        
        // Connect sockets in order: video, audio, control
        var firstSocket: Socket? = null
        
        if (config.enableVideo) {
            videoSocket = Socket().apply {
                reuseAddress = true
                tcpNoDelay = true
                soTimeout = Constants.SOCKET_TIMEOUT_MS
                connect(address, 2000) // 2-second timeout for the initial TCP handshake
            }
            
            videoInput = videoSocket!!.getInputStream()
            firstSocket = videoSocket
        }
        
        if (config.enableAudio) {
            audioSocket = Socket().apply {
                reuseAddress = true
                tcpNoDelay = true
                soTimeout = Constants.SOCKET_TIMEOUT_MS
                connect(address, 2000)
            }
            
            audioInput = audioSocket!!.getInputStream()

            if (firstSocket == null) firstSocket = audioSocket
        }

        if (config.enableControl) {
            controlSocket = Socket().apply {
                reuseAddress = true
                tcpNoDelay = true
                soTimeout = Constants.SOCKET_TIMEOUT_MS
                connect(address, 2000)
            }
            
            controlInput = controlSocket!!.getInputStream()
            controlOutput = controlSocket!!.getOutputStream()
            
            if (firstSocket == null) firstSocket = controlSocket
        }
        
        // Use the already-stored InputStream for the first socket.
        // Calling getInputStream() again would be idempotent on java.net.Socket,
        // but reusing the stored reference is semantically correct and avoids
        // divergence if the socket implementation changes.
        val firstInput = when {
            config.enableVideo -> videoInput
            config.enableAudio -> audioInput
            config.enableControl -> controlInput
            else -> null
        } ?: throw IllegalStateException("At least one stream must be enabled")
        
        // Read device name (64 bytes, null-terminated)
        DebugLog.d("SocketManager", "Reading device info...")
        val nameBytes = firstInput.readFully(Constants.DEVICE_NAME_FIELD_LENGTH)
        val deviceName = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
        DebugLog.i("SocketManager", "Connected to device: $deviceName")
        
        // Read video codec metadata if video is enabled.
        // Since scrcpy 4.0 this is only the codec id; the video size is sent
        // in the session packet that precedes the first media packet, and is
        // handled by the video demuxer.
        var videoCodecId = VideoCodec.H264

        if (config.enableVideo && videoInput != null) {
            DebugLog.d("SocketManager", "Reading video codec meta...")
            val videoMeta = VideoCodecMeta.parse(videoInput!!.readFully(VideoCodecMeta.SIZE))
            videoCodecId = VideoCodec.fromId(videoMeta.codecId)
            DebugLog.i("SocketManager", "Video codec: $videoCodecId")
        }
        
        // Read audio codec metadata if audio is enabled
        var audioCodecId: AudioCodec? = null
        if (config.enableAudio && audioInput != null) {
            DebugLog.d("SocketManager", "Reading audio codec meta...")
            // The server might take a moment to start the audio encoder thread. 
            val audioMeta = AudioCodecMeta.parse(audioInput!!.readFully(AudioCodecMeta.SIZE))
            // Check for disabled stream (codec id 0 or 1)
            if (audioMeta.codecId > 1) {
                audioCodecId = AudioCodec.fromId(audioMeta.codecId)
                DebugLog.i("SocketManager", "Audio codec: $audioCodecId")
            } else {
                DebugLog.w("SocketManager", "Audio stream disabled by server (id=${audioMeta.codecId})")
            }
        }
        
        // The handshake is done: the sockets are long-lived streams. A read
        // timeout would kill idle streams (the control socket can stay silent
        // for minutes), so disable it. Stalls are detected by the video
        // heartbeat and by socket shutdown on disconnect.
        videoSocket?.soTimeout = 0
        audioSocket?.soTimeout = 0
        controlSocket?.soTimeout = 0

        DeviceInfo(
            name = deviceName,
            // Unknown until the first video session packet is received.
            videoWidth = 0,
            videoHeight = 0,
            videoCodec = videoCodecId,
            audioCodec = audioCodecId
        ).also { deviceInfo = it }
        } // mutex.withLock
    }
    
    /**
     * Disconnects all sockets. Shuts down I/O first to unblock any pending reads.
     */
    override fun close() {
        closeInternal()
    }

    /**
     * Suspend-aware close that acquires the mutex first, preventing races
     * with an in-flight [connect] call.
     */
    suspend fun closeAsync() {
        mutex.withLock {
            closeInternal()
        }
    }

    private fun closeInternal() {
        // Shut down I/O to unblock any threads reading from these streams
        runCatching { videoSocket?.shutdownInput() }
        runCatching { audioSocket?.shutdownInput() }
        runCatching { controlSocket?.shutdownInput() }
        runCatching { controlSocket?.shutdownOutput() }
        
        runCatching { videoSocket?.close() }
        runCatching { audioSocket?.close() }
        runCatching { controlSocket?.close() }
        videoSocket = null
        audioSocket = null
        controlSocket = null
        videoInput = null
        audioInput = null
        controlInput = null
        controlOutput = null
        deviceInfo = null
    }
    
    /**
     * Checks if connected to server.
     */
    val isConnected: Boolean
        get() = (videoSocket?.isConnected == true) || 
                (audioSocket?.isConnected == true) || 
                (controlSocket?.isConnected == true)
}


package app.p3dr0.scrcpyclient.data.model

/**
 * Configuration for connecting to a scrcpy server.
 */
data class ConnectionConfig(
    val host: String = "localhost",
    val port: Int = 27183,
    val maxSize: Int = 0,
    val videoBitRate: Int = 8_000_000,
    val maxFps: Int = 0,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val audioCodec: AudioCodec = AudioCodec.OPUS,
    val enableVideo: Boolean = true,
    val enableAudio: Boolean = true,
    val enableControl: Boolean = true,
    val displayId: Int = 0,
    val crop: String? = null,
    val powerOffOnClose: Boolean = false,
    val clipboardAutosync: Boolean = true,
    val turnScreenOff: Boolean = false,
    val stayAwake: Boolean = true,
    val videoSource: String = "screen", // screen or camera
    val cameraId: String? = null,
    val virtualDisplay: String? = null
)

/**
 * Connection state for UI display.
 */
sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data object Connecting : ConnectionState()
    data class Connected(val deviceName: String) : ConnectionState()
    data class Reconnecting(val attempt: Int, val maxAttempts: Int) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

/**
 * Information about the connected device.
 */
data class DeviceInfo(
    val name: String,
    val videoWidth: Int,
    val videoHeight: Int,
    val videoCodec: VideoCodec,
    val audioCodec: AudioCodec?
)

/**
 * Position on the remote device screen.
 * Coordinates are in the remote device's coordinate system.
 */
data class Position(
    val x: Int,
    val y: Int,
    val screenWidth: Int,
    val screenHeight: Int
)


package app.p3dr0.scrcpyclient.decoder

import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import app.p3dr0.scrcpyclient.util.DebugLog

/**
 * Screen rotation values.
 */
enum class ScreenRotation(val degrees: Int) {
    ROTATION_0(0),
    ROTATION_90(90),
    ROTATION_180(180),
    ROTATION_270(270);
    
    companion object {
        fun fromDegrees(degrees: Int): ScreenRotation = when (degrees % 360) {
            0 -> ROTATION_0
            90 -> ROTATION_90
            180 -> ROTATION_180
            270 -> ROTATION_270
            else -> ROTATION_0
        }
    }
}

/**
 * Data class representing device screen dimensions.
 */
data class ScreenDimensions(
    val width: Int,
    val height: Int,
    val rotation: ScreenRotation = ScreenRotation.ROTATION_0
) {
    val isPortrait: Boolean get() = height > width
    val isLandscape: Boolean get() = width > height
    val aspectRatio: Float get() = width.toFloat() / height.toFloat()
}

/**
 * Handles rotation and resize events from the remote device.
 * Notifies listeners when screen dimensions or orientation changes.
 */
class RotationHandler {
    companion object {
        private const val TAG = "RotationHandler"
    }
    
    private val _dimensions = MutableStateFlow(ScreenDimensions(1920, 1080))
    private val _videoDimensions = MutableStateFlow(ScreenDimensions(1920, 1080))
    val dimensions: StateFlow<ScreenDimensions> = _videoDimensions.asStateFlow()
    
    // The server expects touch packets to use the logical screen bounds, even if the video is downscaled
    @Volatile
    private var _logicalDimensions = ScreenDimensions(1920, 1080)
    val logicalDimensions: ScreenDimensions get() = _logicalDimensions

    // Scale factor between logical and downscaled video (e.g. 1080/464)
    @Volatile
    private var videoScale = 1.0f
    
    private val _rotationChanged = Channel<ScreenRotation>(Channel.CONFLATED)
    val rotationChanged: Flow<ScreenRotation> = _rotationChanged.receiveAsFlow()
    
    /**
     * Updates the base logical dimensions of the device (typically from DeviceInfo).
     * This must be called before video decoding starts.
     */
    fun setLogicalDimensions(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        _logicalDimensions = ScreenDimensions(width, height)
        // Reset state
        _videoDimensions.value = ScreenDimensions(width, height)
        videoScale = 1.0f
        DebugLog.d(TAG, "Logical dimensions set to ${width}x${height}")
    }
    
    /**
     * Updates the current screen dimensions.
     *
     * Touch coordinates are expressed in the video coordinate space, so the
     * logical size always follows the video size. The server maps them to the
     * real display size.
     */
    fun updateDimensions(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return

        val current = _videoDimensions.value

        // Detect rotation based on dimension change
        val newRotation = when {
            current.isPortrait && width > height -> {
                // Portrait -> Landscape
                when (current.rotation) {
                    ScreenRotation.ROTATION_0 -> ScreenRotation.ROTATION_90
                    ScreenRotation.ROTATION_180 -> ScreenRotation.ROTATION_270
                    else -> current.rotation
                }
            }
            current.isLandscape && height > width -> {
                // Landscape -> Portrait
                when (current.rotation) {
                    ScreenRotation.ROTATION_90 -> ScreenRotation.ROTATION_0
                    ScreenRotation.ROTATION_270 -> ScreenRotation.ROTATION_180
                    else -> current.rotation
                }
            }
            else -> current.rotation
        }
        
        val newDimensions = ScreenDimensions(width, height, newRotation)
        
        if (newDimensions != current) {
            // Keep the logical (touch) space in sync with the video size.
            _logicalDimensions = ScreenDimensions(width, height, newRotation)
            videoScale = 1.0f
            DebugLog.d(TAG, "Video dimensions changed: ${current.width}x${current.height} -> ${width}x${height}, rotation: $newRotation")
            _videoDimensions.value = newDimensions
            
            if (newRotation != current.rotation) {
                _rotationChanged.trySend(newRotation)
            }
        }
    }
    
    /**
     * Creates a rotation control message to send to the device.
     */
    fun createRotationMessage(): ControlMessage {
        return ControlMessage.RotateDevice
    }
    
    /**
     * Calculates the appropriate scaling for displaying on a given surface.
     * 
     * @param surfaceWidth Width of the display surface
     * @param surfaceHeight Height of the display surface
     * @return Pair of (scale, offsetX, offsetY) for centered display
     */
    fun calculateFitScale(surfaceWidth: Int, surfaceHeight: Int): Triple<Float, Float, Float> {
        val dims = _videoDimensions.value
        
        val scaleX = surfaceWidth.toFloat() / dims.width
        val scaleY = surfaceHeight.toFloat() / dims.height
        val scale = minOf(scaleX, scaleY)
        
        val scaledWidth = dims.width * scale
        val scaledHeight = dims.height * scale
        
        val offsetX = (surfaceWidth - scaledWidth) / 2f
        val offsetY = (surfaceHeight - scaledHeight) / 2f
        
        return Triple(scale, offsetX, offsetY)
    }
    
    /**
     * Maps local touch coordinates to remote device coordinates.
     * 
     * @param localX Touch X in local surface coordinates
     * @param localY Touch Y in local surface coordinates
     * @param surfaceWidth Width of local surface
     * @param surfaceHeight Height of local surface
     * @return Pair of (remoteX, remoteY) or null if touch is outside video area
     */
    fun mapToRemoteCoordinates(
        localX: Float,
        localY: Float,
        surfaceWidth: Int,
        surfaceHeight: Int
    ): Pair<Int, Int>? {
        val (scale, offsetX, offsetY) = calculateFitScale(surfaceWidth, surfaceHeight)
        val videoDims = _videoDimensions.value
        
        // Check if touch is within video bounds
        val videoLeft = offsetX
        val videoTop = offsetY
        val videoRight = offsetX + videoDims.width * scale
        val videoBottom = offsetY + videoDims.height * scale
        
        if (localX < videoLeft || localX > videoRight || 
            localY < videoTop || localY > videoBottom) {
            DebugLog.d(TAG, "Touch rejected: ($localX, $localY) outside bounds. Surface: ${surfaceWidth}x${surfaceHeight}, VideoDims: ${videoDims.width}x${videoDims.height}, Scale: $scale, Offset: ($offsetX, $offsetY)")
            return null // Touch outside video area
        }
        
        // Map to video coordinates first
        val videoX = ((localX - offsetX) / scale).toInt().coerceIn(0, videoDims.width - 1)
        val videoY = ((localY - offsetY) / scale).toInt().coerceIn(0, videoDims.height - 1)
        
        // Then upscale to logical coordinates required by the server's PositionMapper
        val logicalX = (videoX * videoScale).toInt().coerceIn(0, _logicalDimensions.width - 1)
        val logicalY = (videoY * videoScale).toInt().coerceIn(0, _logicalDimensions.height - 1)
        
        DebugLog.d(TAG, "Mapped touch: UI($localX, $localY) -> Video($videoX, $videoY) -> Logical($logicalX, $logicalY)")
        return Pair(logicalX, logicalY)
    }
}


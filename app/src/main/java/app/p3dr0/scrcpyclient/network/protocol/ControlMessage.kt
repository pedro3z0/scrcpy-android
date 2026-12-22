package app.p3dr0.scrcpyclient.network.protocol

import app.p3dr0.scrcpyclient.data.model.Position
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.truncateUtf8
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Control message types matching scrcpy protocol.
 * These are sent from client to server.
 */
object ControlMessageType {
    const val INJECT_KEYCODE = 0
    const val INJECT_TEXT = 1
    const val INJECT_TOUCH_EVENT = 2
    const val INJECT_SCROLL_EVENT = 3
    const val BACK_OR_SCREEN_ON = 4
    const val EXPAND_NOTIFICATION_PANEL = 5
    const val EXPAND_SETTINGS_PANEL = 6
    const val COLLAPSE_PANELS = 7
    const val GET_CLIPBOARD = 8
    const val SET_CLIPBOARD = 9
    const val SET_DISPLAY_POWER = 10
    const val ROTATE_DEVICE = 11
    const val UHID_CREATE = 12
    const val UHID_INPUT = 13
    const val UHID_DESTROY = 14
    const val OPEN_HARD_KEYBOARD_SETTINGS = 15
    const val START_APP = 16
    const val RESET_VIDEO = 17
    const val CAMERA_SET_TORCH = 18
    const val CAMERA_ZOOM_IN = 19
    const val CAMERA_ZOOM_OUT = 20
    const val RESIZE_DISPLAY = 21
    const val SCAN_FILE = 22
}

/**
 * Copy key options for clipboard operations.
 */
object CopyKey {
    const val NONE = 0
    const val COPY = 1
    const val CUT = 2
}

/**
 * Sealed class hierarchy for all control messages.
 * Each type knows how to serialize itself to the wire format.
 */
sealed class ControlMessage {
    abstract fun serialize(): ByteArray
    
    /**
     * Inject a key event (press/release).
     */
    data class InjectKeycode(
        val action: Int,
        val keycode: Int,
        val repeat: Int,
        val metaState: Int,
        val eventTime: Long = android.os.SystemClock.uptimeMillis()
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.INJECT_KEYCODE.toByte())
            buffer.put(action.toByte())
            buffer.putInt(keycode)
            buffer.putInt(repeat)
            buffer.putInt(metaState)
            return buffer.array()
        }
    }
    
    /**
     * Inject text (for complex characters not available as keycodes).
     */
    data class InjectText(val text: String) : ControlMessage() {
        override fun serialize(): ByteArray {
            // The server accepts at most 300 bytes per message. Long text must
            // be split by the caller; truncating here guarantees that we never
            // send a malformed (oversized) message.
            val textBytes = text.truncateUtf8(Constants.INJECT_TEXT_MAX_LENGTH)
                .toByteArray(StandardCharsets.UTF_8)
            val buffer = ByteBuffer.allocate(5 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.INJECT_TEXT.toByte())
            buffer.putInt(textBytes.size)
            buffer.put(textBytes)
            return buffer.array()
        }
    }
    
    /**
     * Inject a touch event (down/move/up).
     */
    data class InjectTouchEvent(
        val action: Int,
        val pointerId: Long,
        val position: Position,
        val pressure: Float,
        val actionButton: Int,
        val buttons: Int,
        val eventTime: Long = android.os.SystemClock.uptimeMillis()
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.INJECT_TOUCH_EVENT.toByte())
            buffer.put(action.toByte())
            buffer.putLong(pointerId)
            buffer.putInt(position.x)
            buffer.putInt(position.y)
            buffer.putShort(position.screenWidth.toShort())
            buffer.putShort(position.screenHeight.toShort())
            buffer.putShort((pressure * 0xFFFF).toInt().toShort())
            buffer.putInt(actionButton)
            buffer.putInt(buttons)
            return buffer.array()
        }
    }
    
    /**
     * Inject a scroll event.
     */
    data class InjectScrollEvent(
        val position: Position,
        val hScroll: Float,
        val vScroll: Float,
        val buttons: Int
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(21).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.INJECT_SCROLL_EVENT.toByte())
            buffer.putInt(position.x)
            buffer.putInt(position.y)
            buffer.putShort(position.screenWidth.toShort())
            buffer.putShort(position.screenHeight.toShort())
            // Scroll values from Android are [-1, 1]. Server accepts values in [-16, 16] range.
            // We must divide by 16 before encoding to match server's sc_float_to_i16fp offset expectations.
            val normalizedHScroll = hScroll / 16f
            val normalizedVScroll = vScroll / 16f
            
            buffer.putShort((normalizedHScroll * 0x8000).toInt().coerceIn(-0x8000, 0x7FFF).toShort())
            buffer.putShort((normalizedVScroll * 0x8000).toInt().coerceIn(-0x8000, 0x7FFF).toShort())
            buffer.putInt(buttons)
            return buffer.array()
        }
    }
    
    /**
     * Back button or turn screen on.
     */
    data class BackOrScreenOn(val action: Int) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.BACK_OR_SCREEN_ON.toByte())
            buffer.put(action.toByte())
            return buffer.array()
        }
    }
    
    /**
     * Expand notification panel.
     */
    data object ExpandNotificationPanel : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.EXPAND_NOTIFICATION_PANEL.toByte())
    }
    
    /**
     * Expand settings panel (quick settings).
     */
    data object ExpandSettingsPanel : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.EXPAND_SETTINGS_PANEL.toByte())
    }
    
    /**
     * Collapse all panels.
     */
    data object CollapsePanels : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.COLLAPSE_PANELS.toByte())
    }
    
    /**
     * Request clipboard content from device.
     */
    data class GetClipboard(val copyKey: Int) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.GET_CLIPBOARD.toByte())
            buffer.put(copyKey.toByte())
            return buffer.array()
        }
    }
    
    /**
     * Set clipboard content on device.
     */
    data class SetClipboard(
        val sequence: Long,
        val text: String,
        val paste: Boolean
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            val textBytes = text.truncateUtf8(Constants.CLIPBOARD_TEXT_MAX_LENGTH)
                .toByteArray(StandardCharsets.UTF_8)
            val buffer = ByteBuffer.allocate(14 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.SET_CLIPBOARD.toByte())
            buffer.putLong(sequence)
            buffer.put(if (paste) 1 else 0)
            buffer.putInt(textBytes.size)
            buffer.put(textBytes)
            return buffer.array()
        }
    }
    
    /**
     * Turn display on or off.
     */
    data class SetDisplayPower(val on: Boolean) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.SET_DISPLAY_POWER.toByte())
            buffer.put(if (on) 1 else 0)
            return buffer.array()
        }
    }
    
    /**
     * Rotate the device display.
     */
    data object RotateDevice : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.ROTATE_DEVICE.toByte())
    }
    
    /**
     * Create a UHID device.
     */
    data class UhidCreate(
        val id: Int,
        val vendorId: Int,
        val productId: Int,
        val name: String,
        val reportDesc: ByteArray
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            // Name length is a single byte on the wire.
            val nameBytes = name.truncateUtf8(127).toByteArray(StandardCharsets.UTF_8)
            val buffer = ByteBuffer.allocate(10 + nameBytes.size + reportDesc.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.UHID_CREATE.toByte())
            buffer.putShort(id.toShort())
            buffer.putShort(vendorId.toShort())
            buffer.putShort(productId.toShort())
            buffer.put(nameBytes.size.toByte())
            buffer.put(nameBytes)
            buffer.putShort(reportDesc.size.toShort())
            buffer.put(reportDesc)
            return buffer.array()
        }
        
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is UhidCreate) return false
            return id == other.id && vendorId == other.vendorId && productId == other.productId &&
                   name == other.name && reportDesc.contentEquals(other.reportDesc)
        }
        
        override fun hashCode(): Int = 31 * (31 * (31 * (31 * id + vendorId) + productId) + name.hashCode()) + reportDesc.contentHashCode()
    }
    
    /**
     * Send UHID input data.
     */
    data class UhidInput(
        val id: Int,
        val data: ByteArray
    ) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(5 + data.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.UHID_INPUT.toByte())
            buffer.putShort(id.toShort())
            buffer.putShort(data.size.toShort())
            buffer.put(data)
            return buffer.array()
        }
        
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is UhidInput) return false
            return id == other.id && data.contentEquals(other.data)
        }
        
        override fun hashCode(): Int = 31 * id + data.contentHashCode()
    }
    
    /**
     * Destroy a UHID device.
     */
    data class UhidDestroy(val id: Int) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(3).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.UHID_DESTROY.toByte())
            buffer.putShort(id.toShort())
            return buffer.array()
        }
    }
    
    /**
     * Open hard keyboard settings.
     */
    data object OpenHardKeyboardSettings : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.OPEN_HARD_KEYBOARD_SETTINGS.toByte())
    }
    
    /**
     * Start an app by package name.
     */
    data class StartApp(val name: String) : ControlMessage() {
        override fun serialize(): ByteArray {
            // Server uses write_string_tiny (1 byte length).
            val nameBytes = name.truncateUtf8(255).toByteArray(StandardCharsets.UTF_8)
            val buffer = ByteBuffer.allocate(2 + nameBytes.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.START_APP.toByte())
            buffer.put(nameBytes.size.toByte())
            buffer.put(nameBytes)
            return buffer.array()
        }
    }
    
    /**
     * Reset video stream (request keyframe).
     */
    data object ResetVideo : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.RESET_VIDEO.toByte())
    }

    /**
     * Turn the camera torch on or off.
     */
    data class CameraSetTorch(val on: Boolean) : ControlMessage() {
        override fun serialize(): ByteArray =
            byteArrayOf(ControlMessageType.CAMERA_SET_TORCH.toByte(), if (on) 1 else 0)
    }

    /**
     * Zoom the camera in (scrcpy 5.0+).
     */
    data object CameraZoomIn : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.CAMERA_ZOOM_IN.toByte())
    }

    /**
     * Zoom the camera out (scrcpy 5.0+).
     */
    data object CameraZoomOut : ControlMessage() {
        override fun serialize(): ByteArray = byteArrayOf(ControlMessageType.CAMERA_ZOOM_OUT.toByte())
    }

    /**
     * Request a new display size (flex displays, scrcpy 5.0+).
     */
    data class ResizeDisplay(val width: Int, val height: Int) : ControlMessage() {
        override fun serialize(): ByteArray {
            val buffer = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.RESIZE_DISPLAY.toByte())
            buffer.putShort(width.toShort())
            buffer.putShort(height.toShort())
            return buffer.array()
        }
    }

    /**
     * Ask the device to scan a file so it appears in the media store (scrcpy 5.0+).
     */
    data class ScanFile(val path: String) : ControlMessage() {
        override fun serialize(): ByteArray {
            val pathBytes = path.truncateUtf8(Constants.CONTROL_MSG_MAX_SIZE - 5)
                .toByteArray(StandardCharsets.UTF_8)
            val buffer = ByteBuffer.allocate(5 + pathBytes.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(ControlMessageType.SCAN_FILE.toByte())
            buffer.putInt(pathBytes.size)
            buffer.put(pathBytes)
            return buffer.array()
        }
    }
}


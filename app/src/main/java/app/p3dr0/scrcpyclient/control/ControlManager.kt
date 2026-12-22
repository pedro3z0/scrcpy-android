package app.p3dr0.scrcpyclient.control

import app.p3dr0.scrcpyclient.util.DebugLog
import android.view.KeyEvent
import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import app.p3dr0.scrcpyclient.network.protocol.DeviceMessage
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.chunkByUtf8Bytes
import app.p3dr0.scrcpyclient.util.readFully
import app.p3dr0.scrcpyclient.util.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Manages control message sending and device message receiving.
 * Handles bidirectional communication over the control socket.
 */
class ControlManager @Inject constructor() {
    companion object {
        private const val TAG = "ControlManager"
    }
    
    private var controlOutput: OutputStream? = null
    private var controlInput: InputStream? = null
    
    private val isRunning = AtomicBoolean(false)
    private val clipboardSequence = AtomicLong(0)
    
    // Several independent consumers (macro recorder, HID health check) may
    // observe outgoing messages at the same time.
    private val messageListeners = java.util.concurrent.CopyOnWriteArrayList<(ControlMessage) -> Unit>()

    /**
     * Adds a listener to observe all outgoing control messages.
     */
    fun addOnMessageSentListener(listener: (ControlMessage) -> Unit) {
        messageListeners.addIfAbsent(listener)
    }

    /**
     * Removes a previously added listener.
     */
    fun removeOnMessageSentListener(listener: (ControlMessage) -> Unit) {
        messageListeners.remove(listener)
    }
    
    private var _clipboardUpdates = Channel<String>(Channel.CONFLATED)
    
    /**
     * Flow of clipboard content received from the device.
     * Uses a getter to always reflect the current channel instance (recreated on [init]).
     */
    val clipboardUpdates: Flow<String> get() = _clipboardUpdates.receiveAsFlow()
    
    private var _uhidOutput = Channel<DeviceMessage.UhidOutput>(Channel.BUFFERED)
    
    /**
     * Flow of UHID output messages (e.g. rumble/LED) received from the device.
     * Uses a getter to always reflect the current channel instance (recreated on [init]).
     */
    val uhidOutput: Flow<DeviceMessage.UhidOutput> get() = _uhidOutput.receiveAsFlow()
    
    /**
     * Initializes the control manager with streams.
     * Uses a BufferedOutputStream to reduce small TCP write latency for high-frequency touch events.
     */
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun init(input: InputStream, output: OutputStream) {
        // Recreate channels if they were closed by a previous disconnect.
        // Channel.close() is permanent, so a fresh instance is required.
        if (_clipboardUpdates.isClosedForSend) {
            _clipboardUpdates = Channel(Channel.CONFLATED)
        }
        if (_uhidOutput.isClosedForSend) {
            _uhidOutput = Channel(Channel.BUFFERED)
        }
        controlInput = input
        controlOutput = output.buffered(8192)
        isRunning.set(true)
    }
    
    /**
     * Sends a control message to the device.
     */
    suspend fun send(message: ControlMessage) = withContext(Dispatchers.IO) {
        val output = controlOutput ?: return@withContext
        if (!isRunning.get()) return@withContext
        
        try {
            val data = message.serialize()
            synchronized(output) {
                output.write(data)
                output.flush()
            }
            DebugLog.d(TAG, "Successfully sent control message: ${message::class.simpleName} (size: ${data.size})")
            messageListeners.forEach { it(message) }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error sending control message", e)
        }
    }
    
    /**
     * Sends multiple control messages in a single batch, flushing only once at the end.
     */
    suspend fun sendBatch(messages: List<ControlMessage>) = withContext(Dispatchers.IO) {
        if (messages.isEmpty()) return@withContext
        val output = controlOutput ?: return@withContext
        if (!isRunning.get()) return@withContext
        
        try {
            synchronized(output) {
                for (message in messages) {
                    output.write(message.serialize())
                    messageListeners.forEach { it(message) }
                }
                output.flush()
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error sending batched control messages", e)
        }
    }
    
    /**
     * Returns a Flow of device messages from the control socket.
     */
    fun deviceMessages(): Flow<DeviceMessage> = flow {
        val input = controlInput ?: return@flow
        // Growable buffer: device messages (e.g. clipboard content) may be much
        // larger than a single TCP read, up to DEVICE_MSG_MAX_SIZE.
        var buffer = ByteArray(4096)
        var bufferOffset = 0

        while (isRunning.get()) {
            if (bufferOffset == buffer.size) {
                if (buffer.size >= Constants.DEVICE_MSG_MAX_SIZE) {
                    throw IllegalStateException(
                        "Device message exceeds max size (${Constants.DEVICE_MSG_MAX_SIZE} bytes)"
                    )
                }
                buffer = buffer.copyOf(minOf(buffer.size * 2, Constants.DEVICE_MSG_MAX_SIZE))
            }

            // Read more data
            val bytesRead = input.read(buffer, bufferOffset, buffer.size - bufferOffset)
            if (bytesRead == -1) break
            if (bytesRead == 0) continue

            bufferOffset += bytesRead

            // Try to parse messages in-place, without copying the remaining bytes
            var consumed = 0
            while (consumed < bufferOffset) {
                val result = DeviceMessage.deserialize(buffer, consumed, bufferOffset - consumed)

                if (result == null) {
                    // Not enough data
                    break
                }

                val (message, messageSize) = result
                emit(message)
                consumed += messageSize

                // Handle clipboard updates
                if (message is DeviceMessage.Clipboard) {
                    _clipboardUpdates.trySend(message.text)
                }

                // Handle UHID output (Rumble, LEDs)
                if (message is DeviceMessage.UhidOutput) {
                    _uhidOutput.trySend(message)
                }
            }

            // Compact buffer
            if (consumed > 0) {
                System.arraycopy(buffer, consumed, buffer, 0, bufferOffset - consumed)
                bufferOffset -= consumed
            }
        }
    }.flowOn(Dispatchers.IO)
    
    /**
     * Sends a back button press.
     */
    suspend fun pressBack() {
        send(ControlMessage.BackOrScreenOn(action = 0)) // ACTION_DOWN
        send(ControlMessage.BackOrScreenOn(action = 1)) // ACTION_UP
    }
    
    /**
     * Sends a home button press.
     */
    suspend fun pressHome() {
        send(ControlMessage.InjectKeycode(action = 0, keycode = 3, repeat = 0, metaState = 0)) // KEYCODE_HOME DOWN
        send(ControlMessage.InjectKeycode(action = 1, keycode = 3, repeat = 0, metaState = 0)) // KEYCODE_HOME UP
    }
    
    /**
     * Sends a recents button press.
     */
    suspend fun pressRecents() {
        send(ControlMessage.InjectKeycode(action = 0, keycode = 187, repeat = 0, metaState = 0)) // KEYCODE_APP_SWITCH DOWN
        send(ControlMessage.InjectKeycode(action = 1, keycode = 187, repeat = 0, metaState = 0)) // KEYCODE_APP_SWITCH UP
    }
    
    /**
     * Sends a power button press.
     */
    suspend fun pressPower() {
        send(ControlMessage.InjectKeycode(action = 0, keycode = 26, repeat = 0, metaState = 0)) // KEYCODE_POWER DOWN
        send(ControlMessage.InjectKeycode(action = 1, keycode = 26, repeat = 0, metaState = 0)) // KEYCODE_POWER UP
    }
    
    /**
     * Sends a volume up button press.
     */
    suspend fun pressVolumeUp() {
        send(ControlMessage.InjectKeycode(action = 0, keycode = 24, repeat = 0, metaState = 0)) // KEYCODE_VOLUME_UP DOWN
        send(ControlMessage.InjectKeycode(action = 1, keycode = 24, repeat = 0, metaState = 0)) // KEYCODE_VOLUME_UP UP
    }
    
    /**
     * Sends a volume down button press.
     */
    suspend fun pressVolumeDown() {
        send(ControlMessage.InjectKeycode(action = 0, keycode = 25, repeat = 0, metaState = 0)) // KEYCODE_VOLUME_DOWN DOWN
        send(ControlMessage.InjectKeycode(action = 1, keycode = 25, repeat = 0, metaState = 0)) // KEYCODE_VOLUME_DOWN UP
    }
    
    /**
     * Expands the notification panel.
     */
    suspend fun expandNotifications() {
        send(ControlMessage.ExpandNotificationPanel)
    }
    
    /**
     * Expands the quick settings panel.
     */
    suspend fun expandSettings() {
        send(ControlMessage.ExpandSettingsPanel)
    }
    
    /**
     * Collapses all system panels.
     */
    /**
     * Injects a key event (hardware keyboard).
     */
    suspend fun injectKeyEvent(event: KeyEvent) {
        val action = when (event.action) {
            KeyEvent.ACTION_DOWN -> 0
            KeyEvent.ACTION_UP -> 1
            else -> return
        }
        
        send(ControlMessage.InjectKeycode(
            action = action,
            keycode = event.keyCode,
            repeat = event.repeatCount,
            metaState = event.metaState
        ))
    }
    
    /**
     * Injects text (software keyboard).
     */
    suspend fun injectText(text: String) {
        // The server limits each text message to 300 bytes: split long text
        // on code point boundaries so nothing is lost.
        for (chunk in text.chunkByUtf8Bytes(Constants.INJECT_TEXT_MAX_LENGTH)) {
            send(ControlMessage.InjectText(chunk))
        }
    }
    
    suspend fun collapsePanels() {
        send(ControlMessage.CollapsePanels)
    }
    
    /**
     * Sets the device clipboard.
     */
    suspend fun setClipboard(text: String, paste: Boolean = false) {
        val sequence = clipboardSequence.incrementAndGet()
        send(ControlMessage.SetClipboard(sequence, text, paste))
    }
    
    /**
     * Requests clipboard content from the device.
     */
    suspend fun getClipboard(copy: Boolean = false) {
        val copyKey = if (copy) 1 else 0 // COPY_KEY_COPY or COPY_KEY_NONE
        send(ControlMessage.GetClipboard(copyKey))
    }
    
    /**
     * Turns the display on or off.
     */
    suspend fun setDisplayPower(on: Boolean) {
        send(ControlMessage.SetDisplayPower(on))
    }
    
    /**
     * Rotates the device.
     */
    suspend fun rotateDevice() {
        send(ControlMessage.RotateDevice)
    }
    
    /**
     * Requests a video stream reset (forces keyframe).
     */
    suspend fun resetVideo() {
        send(ControlMessage.ResetVideo)
    }
    
    /**
     * Stops the control manager.
     */
    fun close() {
        isRunning.set(false)
        _clipboardUpdates.close()
        controlInput = null
        controlOutput = null
    }
}


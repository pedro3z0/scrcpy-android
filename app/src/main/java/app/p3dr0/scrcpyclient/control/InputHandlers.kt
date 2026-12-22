package app.p3dr0.scrcpyclient.control

import android.view.KeyEvent
import android.view.MotionEvent
import app.p3dr0.scrcpyclient.data.model.Position
import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.chunkByUtf8Bytes
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.channels.Channel
import app.p3dr0.scrcpyclient.decoder.RotationHandler
import app.p3dr0.scrcpyclient.util.DebugLog

/**
 * Handles touch events and translates them to scrcpy control messages.
 * Maps local screen coordinates to remote device coordinates.
 */
class TouchHandler(
    private val rotationHandler: RotationHandler
) {
    private var localWidth: Int = 1
    private var localHeight: Int = 1
    private val _controlMessages = Channel<List<ControlMessage>>(capacity = Channel.UNLIMITED)
    
    val controlMessages: Flow<List<ControlMessage>> = _controlMessages.receiveAsFlow()
    
    fun updateLocalSize(width: Int, height: Int) {
        localWidth = width
        localHeight = height
    }

    fun onTouchEvent(event: MotionEvent): Boolean {
        val dims = rotationHandler.dimensions.value
        if (dims.width <= 0 || dims.height <= 0) return false
        
        val actionMasked = event.actionMasked
        val actionIndex = event.actionIndex
        val messages = mutableListOf<ControlMessage>()
        
        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> createTouchEvent(event, actionIndex, 0)?.let { messages.add(it) }
            MotionEvent.ACTION_UP -> createTouchEvent(event, actionIndex, 1)?.let { messages.add(it) }
            MotionEvent.ACTION_POINTER_DOWN -> createTouchEvent(event, actionIndex, 5)?.let { messages.add(it) }
            MotionEvent.ACTION_POINTER_UP -> createTouchEvent(event, actionIndex, 6)?.let { messages.add(it) }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    createTouchEvent(event, i, 2)?.let { messages.add(it) }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until event.pointerCount) {
                    createTouchEvent(event, i, 3)?.let { messages.add(it) }
                }
            }
            MotionEvent.ACTION_BUTTON_PRESS -> createTouchEvent(event, actionIndex, 11)?.let { messages.add(it) }
            MotionEvent.ACTION_BUTTON_RELEASE -> createTouchEvent(event, actionIndex, 12)?.let { messages.add(it) }
            MotionEvent.ACTION_HOVER_ENTER -> createTouchEvent(event, actionIndex, 9)?.let { messages.add(it) }
            MotionEvent.ACTION_HOVER_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    createTouchEvent(event, i, 7)?.let { messages.add(it) }
                }
            }
            MotionEvent.ACTION_HOVER_EXIT -> createTouchEvent(event, actionIndex, 10)?.let { messages.add(it) }
            MotionEvent.ACTION_SCROLL -> createScrollEvent(event)?.let { messages.add(it) }
        }
        
        if (messages.isNotEmpty()) {
            _controlMessages.trySend(messages)
        }
        return true
    }
    
    private fun createScrollEvent(event: MotionEvent): ControlMessage.InjectScrollEvent? {
        val pointerIndex = event.actionIndex
        val mapped = rotationHandler.mapToRemoteCoordinates(event.getX(pointerIndex), event.getY(pointerIndex), localWidth, localHeight) ?: return null
        val logicalDims = rotationHandler.logicalDimensions
        return ControlMessage.InjectScrollEvent(
            position = Position(mapped.first, mapped.second, logicalDims.width, logicalDims.height),
            hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL),
            vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL),
            buttons = event.buttonState
        )
    }
    
    private fun createTouchEvent(event: MotionEvent, pointerIndex: Int, action: Int): ControlMessage.InjectTouchEvent? {
        val mapped = rotationHandler.mapToRemoteCoordinates(event.getX(pointerIndex), event.getY(pointerIndex), localWidth, localHeight) ?: return null
        val logicalDims = rotationHandler.logicalDimensions
        return ControlMessage.InjectTouchEvent(
            action = action,
            pointerId = event.getPointerId(pointerIndex).toLong(),
            position = Position(mapped.first, mapped.second, logicalDims.width, logicalDims.height),
            pressure = event.getPressure(pointerIndex).coerceIn(0f, 1f),
            actionButton = if (action == 11 || action == 12) event.actionButton else 0,
            buttons = event.buttonState,
            eventTime = event.eventTime
        )
    }
    
    fun close() {}
}

class KeyboardHandler {
    private val _controlMessages = Channel<List<ControlMessage>>(capacity = Channel.UNLIMITED)
    val controlMessages: Flow<List<ControlMessage>> = _controlMessages.receiveAsFlow()
    
    fun onKeyEvent(event: KeyEvent): Boolean {
        val action = when (event.action) {
            KeyEvent.ACTION_DOWN -> 0
            KeyEvent.ACTION_UP -> 1
            else -> return false
        }
        val msg = ControlMessage.InjectKeycode(
            action = action,
            keycode = event.keyCode,
            repeat = event.repeatCount,
            metaState = event.metaState,
            eventTime = event.eventTime
        )
        _controlMessages.trySend(listOf(msg))
        return true
    }
    
    fun injectText(text: String) {
        // Chunk by UTF-8 byte length (the server limit), never by character
        // count, and never split a multi-byte code point.
        val messages = text.chunkByUtf8Bytes(Constants.INJECT_TEXT_MAX_LENGTH)
            .map { chunk -> ControlMessage.InjectText(chunk) }
        if (messages.isNotEmpty()) {
            _controlMessages.trySend(messages)
        }
    }
    
    fun close() {}
}

/**
 * Handles Gamepad events and translates them to scrcpy UHID control messages.
 */
class GamepadHandler {
    private val _controlMessages = Channel<List<ControlMessage>>(capacity = Channel.UNLIMITED)
    val controlMessages: Flow<List<ControlMessage>> = _controlMessages.receiveAsFlow()
    
    private val state = GamepadState()
    private var uhidCreated = false
    private val gamepadId = 1 // UHID device ID 1 for gamepad
    
    // Vibrator for rumble support
    private var vibrator: android.os.Vibrator? = null

    fun setVibrator(v: android.os.Vibrator) {
        vibrator = v
    }

    /**
     * Handles UHID output data (Rumble) from the device.
     */
    fun handleUhidOutput(id: Int, data: ByteArray) {
        if (id == gamepadId && data.size >= 2) {
            // Xbox 360 rumble report is typically 2 bytes for motors
            // Byte 0: Left heavy motor, Byte 1: Right light motor
            val heavy = data[0].toInt() and 0xFF
            val light = data[1].toInt() and 0xFF
            
            if (heavy > 0 || light > 0) {
                val intensity = (Math.max(heavy, light) / 255f * 100).toInt().coerceIn(10, 100)
                vibrator?.let {
                    it.vibrate(android.os.VibrationEffect.createOneShot(100, intensity))
                }
            }
        }
    }

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
            (event.source and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK) {
            
            ensureUhidCreated()
            
            state.leftX = event.getAxisValue(MotionEvent.AXIS_X)
            state.leftY = event.getAxisValue(MotionEvent.AXIS_Y)
            state.rightX = event.getAxisValue(MotionEvent.AXIS_Z)
            state.rightY = event.getAxisValue(MotionEvent.AXIS_RZ)
            state.l2 = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
            state.r2 = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
            
            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            state.hat = mapHat(hatX, hatY)
            
            sendUpdate()
            return true
        }
        return false
    }
    
    fun onKeyEvent(event: KeyEvent): Boolean {
        if ((event.source and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
            (event.source and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK) {
            
            ensureUhidCreated()
            
            val bit = mapKeyCodeToButton(event.keyCode)
            if (bit != 0) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    state.buttons = state.buttons or bit
                } else if (event.action == KeyEvent.ACTION_UP) {
                    state.buttons = state.buttons and bit.inv()
                }
                sendUpdate()
                return true
            }
        }
        return false
    }
    
    fun onVirtualButton(buttonMask: Int, isDown: Boolean) {
        ensureUhidCreated()
        if (isDown) {
            state.buttons = state.buttons or buttonMask
        } else {
            state.buttons = state.buttons and buttonMask.inv()
        }
        sendUpdate()
    }
    
    fun onVirtualLeftStick(x: Float, y: Float) {
        ensureUhidCreated()
        state.leftX = x
        state.leftY = y
        sendUpdate()
    }
    
    fun onVirtualRightStick(x: Float, y: Float) {
        ensureUhidCreated()
        state.rightX = x
        state.rightY = y
        sendUpdate()
    }
    
    fun onVirtualDpad(x: Float, y: Float) {
        ensureUhidCreated()
        state.hat = mapHat(x, y)
        sendUpdate()
    }

    fun resetVirtualInputs() {
        if (gamepadId == -1) return
        ensureUhidCreated()
        state.apply {
            buttons = 0
            leftX = 0f
            leftY = 0f
            rightX = 0f
            rightY = 0f
            hat = 8 // Center/Neutral
        }
        sendUpdate()
    }
    
    private fun ensureUhidCreated() {
        if (!uhidCreated) {
            DebugLog.i("GamepadHandler", "Creating virtual UHID Gamepad (Xbox 360)")
            uhidCreated = true
            _controlMessages.trySend(listOf(ControlMessage.UhidCreate(
                id = gamepadId,
                vendorId = 0x045E, // Microsoft Corp.
                productId = 0x028E, // Xbox 360 Controller
                name = "Virtual Xbox 360 Controller",
                reportDesc = GAMEPAD_REPORT_DESC
            )))
        }
    }
    
    private fun sendUpdate() {
        _controlMessages.trySend(listOf(ControlMessage.UhidInput(
            id = gamepadId,
            data = state.toByteArray()
        )))
    }
    
    private fun mapHat(x: Float, y: Float): Int {
        if (x == 0f && y == -1f) return 0 // Up
        if (x == 1f && y == -1f) return 1 // UpRight
        if (x == 1f && y == 0f) return 2 // Right
        if (x == 1f && y == 1f) return 3 // DownRight
        if (x == 0f && y == 1f) return 4 // Down
        if (x == -1f && y == 1f) return 5 // DownLeft
        if (x == -1f && y == 0f) return 6 // Left
        if (x == -1f && y == -1f) return 7 // UpLeft
        return 8 // Null/Center
    }
    
    private fun mapKeyCodeToButton(keyCode: Int): Int {
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> GamepadButton.A
            KeyEvent.KEYCODE_BUTTON_B -> GamepadButton.B
            KeyEvent.KEYCODE_BUTTON_X -> GamepadButton.X
            KeyEvent.KEYCODE_BUTTON_Y -> GamepadButton.Y
            KeyEvent.KEYCODE_BUTTON_L1 -> GamepadButton.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> GamepadButton.R1
            KeyEvent.KEYCODE_BUTTON_L2 -> GamepadButton.L2
            KeyEvent.KEYCODE_BUTTON_R2 -> GamepadButton.R2
            KeyEvent.KEYCODE_BUTTON_SELECT -> GamepadButton.SELECT
            KeyEvent.KEYCODE_BUTTON_START -> GamepadButton.START
            KeyEvent.KEYCODE_BUTTON_MODE -> GamepadButton.MODE
            KeyEvent.KEYCODE_BUTTON_THUMBL -> GamepadButton.THUMBL
            KeyEvent.KEYCODE_BUTTON_THUMBR -> GamepadButton.THUMBR
            KeyEvent.KEYCODE_BUTTON_C -> GamepadButton.C
            KeyEvent.KEYCODE_BUTTON_Z -> GamepadButton.Z
            else -> 0
        }
    }
    
    fun reset() {
        uhidCreated = false
        state.apply {
            buttons = 0
            leftX = 0f
            leftY = 0f
            rightX = 0f
            rightY = 0f
            hat = 8
        }
    }

    /**
     * Forces a re-creation of the virtual UHID device on the next interaction.
     */
    fun recreateUhid() {
        DebugLog.i("GamepadHandler", "Forcing HID recreation for gamepad $gamepadId")
        uhidCreated = false
    }

    fun close() {
        if (uhidCreated) {
            DebugLog.i("GamepadHandler", "Destroying UHID Gamepad")
            _controlMessages.trySend(listOf(ControlMessage.UhidDestroy(id = gamepadId)))
            uhidCreated = false
        }
        reset()
    }
}


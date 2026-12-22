package app.p3dr0.scrcpyclient.control

import android.view.KeyEvent
import android.view.MotionEvent
import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow

/**
 * Handles HID Keyboard injection (OTG mode)
 */
class HIDKeyboardHandler {
    private val _controlMessages = MutableSharedFlow<List<ControlMessage>>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val controlMessages: Flow<List<ControlMessage>> = _controlMessages.asSharedFlow()
    
    private var uhidCreated = false
    private val deviceId = 2 // UHID device ID 2 for keyboard
    
    // modifiers, reserved, 6 keycodes
    private val report = ByteArray(8)
    private val activeKeys = mutableSetOf<Int>()

    fun onKeyEvent(event: KeyEvent): Boolean {
        ensureUhidCreated()
        
        val hidCode = mapAndroidToHid(event.keyCode)
        if (hidCode == 0) return false
        
        if (event.action == KeyEvent.ACTION_DOWN) {
            activeKeys.add(hidCode)
        } else if (event.action == KeyEvent.ACTION_UP) {
            activeKeys.remove(hidCode)
        }
        
        updateReport(event.metaState)
        sendUpdate()
        return true
    }

    private fun ensureUhidCreated() {
        if (!uhidCreated) {
            uhidCreated = true
            _controlMessages.tryEmit(listOf(ControlMessage.UhidCreate(
                id = deviceId,
                vendorId = 0x046D, // Logitech
                productId = 0xC31C, // Keyboard
                name = "Virtual HID Keyboard",
                reportDesc = KEYBOARD_REPORT_DESC
            )))
        }
    }

    private fun updateReport(metaState: Int) {
        // Modifiers (Byte 0)
        var modifiers = 0
        if (metaState and KeyEvent.META_CTRL_LEFT_ON != 0) modifiers = modifiers or 0x01
        if (metaState and KeyEvent.META_SHIFT_LEFT_ON != 0) modifiers = modifiers or 0x02
        if (metaState and KeyEvent.META_ALT_LEFT_ON != 0) modifiers = modifiers or 0x04
        if (metaState and KeyEvent.META_META_LEFT_ON != 0) modifiers = modifiers or 0x08
        if (metaState and KeyEvent.META_CTRL_RIGHT_ON != 0) modifiers = modifiers or 0x10
        if (metaState and KeyEvent.META_SHIFT_RIGHT_ON != 0) modifiers = modifiers or 0x20
        if (metaState and KeyEvent.META_ALT_RIGHT_ON != 0) modifiers = modifiers or 0x40
        if (metaState and KeyEvent.META_META_RIGHT_ON != 0) modifiers = modifiers or 0x80
        
        report[0] = modifiers.toByte()
        
        // Keycodes (Bytes 2-7)
        val keys = activeKeys.toList().take(6)
        for (i in 0 until 6) {
            report[i + 2] = if (i < keys.size) keys[i].toByte() else 0
        }
    }

    private fun sendUpdate() {
        _controlMessages.tryEmit(listOf(ControlMessage.UhidInput(
            id = deviceId,
            data = report.copyOf()
        )))
    }

    private fun mapAndroidToHid(keyCode: Int): Int {
        return when (keyCode) {
            KeyEvent.KEYCODE_A -> 0x04
            KeyEvent.KEYCODE_B -> 0x05
            KeyEvent.KEYCODE_C -> 0x06
            KeyEvent.KEYCODE_D -> 0x07
            KeyEvent.KEYCODE_E -> 0x08
            KeyEvent.KEYCODE_F -> 0x09
            KeyEvent.KEYCODE_G -> 0x0A
            KeyEvent.KEYCODE_H -> 0x0B
            KeyEvent.KEYCODE_I -> 0x0C
            KeyEvent.KEYCODE_J -> 0x0D
            KeyEvent.KEYCODE_K -> 0x0E
            KeyEvent.KEYCODE_L -> 0x0F
            KeyEvent.KEYCODE_M -> 0x10
            KeyEvent.KEYCODE_N -> 0x11
            KeyEvent.KEYCODE_O -> 0x12
            KeyEvent.KEYCODE_P -> 0x13
            KeyEvent.KEYCODE_Q -> 0x14
            KeyEvent.KEYCODE_R -> 0x15
            KeyEvent.KEYCODE_S -> 0x16
            KeyEvent.KEYCODE_T -> 0x17
            KeyEvent.KEYCODE_U -> 0x18
            KeyEvent.KEYCODE_V -> 0x19
            KeyEvent.KEYCODE_W -> 0x1A
            KeyEvent.KEYCODE_X -> 0x1B
            KeyEvent.KEYCODE_Y -> 0x1C
            KeyEvent.KEYCODE_Z -> 0x1D
            KeyEvent.KEYCODE_1 -> 0x1E
            KeyEvent.KEYCODE_2 -> 0x1F
            KeyEvent.KEYCODE_3 -> 0x20
            KeyEvent.KEYCODE_4 -> 0x21
            KeyEvent.KEYCODE_5 -> 0x22
            KeyEvent.KEYCODE_6 -> 0x23
            KeyEvent.KEYCODE_7 -> 0x24
            KeyEvent.KEYCODE_8 -> 0x25
            KeyEvent.KEYCODE_9 -> 0x26
            KeyEvent.KEYCODE_0 -> 0x27
            KeyEvent.KEYCODE_ENTER -> 0x28
            KeyEvent.KEYCODE_ESCAPE -> 0x29
            KeyEvent.KEYCODE_DEL -> 0x2A
            KeyEvent.KEYCODE_TAB -> 0x2B
            KeyEvent.KEYCODE_SPACE -> 0x2C
            KeyEvent.KEYCODE_MINUS -> 0x2D
            KeyEvent.KEYCODE_EQUALS -> 0x2E
            KeyEvent.KEYCODE_LEFT_BRACKET -> 0x2F
            KeyEvent.KEYCODE_RIGHT_BRACKET -> 0x30
            KeyEvent.KEYCODE_BACKSLASH -> 0x31
            KeyEvent.KEYCODE_SEMICOLON -> 0x33
            KeyEvent.KEYCODE_APOSTROPHE -> 0x34
            KeyEvent.KEYCODE_GRAVE -> 0x35
            KeyEvent.KEYCODE_COMMA -> 0x36
            KeyEvent.KEYCODE_PERIOD -> 0x37
            KeyEvent.KEYCODE_SLASH -> 0x38
            KeyEvent.KEYCODE_CAPS_LOCK -> 0x39
            KeyEvent.KEYCODE_F1 -> 0x3A
            KeyEvent.KEYCODE_F2 -> 0x3B
            KeyEvent.KEYCODE_F3 -> 0x3C
            KeyEvent.KEYCODE_F4 -> 0x3D
            KeyEvent.KEYCODE_F5 -> 0x3E
            KeyEvent.KEYCODE_F6 -> 0x3F
            KeyEvent.KEYCODE_F7 -> 0x40
            KeyEvent.KEYCODE_F8 -> 0x41
            KeyEvent.KEYCODE_F9 -> 0x42
            KeyEvent.KEYCODE_F10 -> 0x43
            KeyEvent.KEYCODE_F11 -> 0x44
            KeyEvent.KEYCODE_F12 -> 0x45
            KeyEvent.KEYCODE_SYSRQ -> 0x46
            KeyEvent.KEYCODE_SCROLL_LOCK -> 0x47
            KeyEvent.KEYCODE_BREAK -> 0x48
            KeyEvent.KEYCODE_INSERT -> 0x49
            KeyEvent.KEYCODE_MOVE_HOME -> 0x4A
            KeyEvent.KEYCODE_PAGE_UP -> 0x4B
            KeyEvent.KEYCODE_FORWARD_DEL -> 0x4C
            KeyEvent.KEYCODE_MOVE_END -> 0x4D
            KeyEvent.KEYCODE_PAGE_DOWN -> 0x4E
            KeyEvent.KEYCODE_DPAD_RIGHT -> 0x4F
            KeyEvent.KEYCODE_DPAD_LEFT -> 0x50
            KeyEvent.KEYCODE_DPAD_DOWN -> 0x51
            KeyEvent.KEYCODE_DPAD_UP -> 0x52
            KeyEvent.KEYCODE_NUM_LOCK -> 0x53
            KeyEvent.KEYCODE_NUMPAD_DIVIDE -> 0x54
            KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> 0x55
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> 0x56
            KeyEvent.KEYCODE_NUMPAD_ADD -> 0x57
            KeyEvent.KEYCODE_NUMPAD_ENTER -> 0x58
            KeyEvent.KEYCODE_NUMPAD_1 -> 0x59
            KeyEvent.KEYCODE_NUMPAD_2 -> 0x5A
            KeyEvent.KEYCODE_NUMPAD_3 -> 0x5B
            KeyEvent.KEYCODE_NUMPAD_4 -> 0x5C
            KeyEvent.KEYCODE_NUMPAD_5 -> 0x5D
            KeyEvent.KEYCODE_NUMPAD_6 -> 0x5E
            KeyEvent.KEYCODE_NUMPAD_7 -> 0x5F
            KeyEvent.KEYCODE_NUMPAD_8 -> 0x60
            KeyEvent.KEYCODE_NUMPAD_9 -> 0x61
            KeyEvent.KEYCODE_NUMPAD_0 -> 0x62
            KeyEvent.KEYCODE_NUMPAD_DOT -> 0x63
            KeyEvent.KEYCODE_MENU -> 0x65
            KeyEvent.KEYCODE_F13 -> 0x68
            KeyEvent.KEYCODE_F14 -> 0x69
            KeyEvent.KEYCODE_F15 -> 0x6A
            KeyEvent.KEYCODE_F16 -> 0x6B
            KeyEvent.KEYCODE_F17 -> 0x6C
            KeyEvent.KEYCODE_F18 -> 0x6D
            KeyEvent.KEYCODE_F19 -> 0x6E
            KeyEvent.KEYCODE_F20 -> 0x6F
            KeyEvent.KEYCODE_F21 -> 0x70
            KeyEvent.KEYCODE_F22 -> 0x71
            KeyEvent.KEYCODE_F23 -> 0x72
            KeyEvent.KEYCODE_F24 -> 0x73
            KeyEvent.KEYCODE_MUTE -> 0x7F
            KeyEvent.KEYCODE_VOLUME_UP -> 0x80
            KeyEvent.KEYCODE_VOLUME_DOWN -> 0x81
            else -> 0
        }
    }

    fun reset() {
        uhidCreated = false
        activeKeys.clear()
        for (i in report.indices) report[i] = 0
    }

    fun close() {
        if (uhidCreated) {
            _controlMessages.tryEmit(listOf(ControlMessage.UhidDestroy(id = deviceId)))
            uhidCreated = false
        }
        reset()
    }
}

/**
 * Handles HID Mouse injection (OTG mode)
 */
class HIDMouseHandler {
    private val _controlMessages = MutableSharedFlow<List<ControlMessage>>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val controlMessages: Flow<List<ControlMessage>> = _controlMessages.asSharedFlow()
    
    private var uhidCreated = false
    private val deviceId = 3 // UHID device ID 3 for mouse
    
    // buttons, x, y, wheel
    private val report = ByteArray(4)
    private var lastX: Float? = null
    private var lastY: Float? = null

    fun onMouseEvent(event: MotionEvent): Boolean {
        ensureUhidCreated()
        
        // Button state (HID standard for 3-button mouse: Byte 0 bits 0-2 (L, R, M))
        var buttons = 0
        if (event.buttonState and MotionEvent.BUTTON_PRIMARY != 0) buttons = buttons or 0x01
        if (event.buttonState and MotionEvent.BUTTON_SECONDARY != 0) buttons = buttons or 0x02
        if (event.buttonState and MotionEvent.BUTTON_TERTIARY != 0) buttons = buttons or 0x04
        report[0] = buttons.toByte()
        
        var dx = 0
        var dy = 0

        // Use relative axes if pointer capture is active (Android 8.0+)
        if (event.source and android.view.InputDevice.SOURCE_MOUSE != 0) {
            val relX = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X)
            val relY = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y)
            
            if (relX != 0f || relY != 0f) {
                dx = relX.toInt().coerceIn(-127, 127)
                dy = relY.toInt().coerceIn(-127, 127)
            } else {
                // Calculation of deltas manually if relative axes are not available
                val currentX = event.x
                val currentY = event.y
                
                if (lastX != null && lastY != null) {
                    dx = (currentX - lastX!!).toInt().coerceIn(-127, 127)
                    dy = (currentY - lastY!!).toInt().coerceIn(-127, 127)
                }
                
                lastX = currentX
                lastY = currentY
            }
        }
        
        report[1] = dx.toByte()
        report[2] = dy.toByte()
        
        if (event.action == MotionEvent.ACTION_SCROLL) {
            report[3] = event.getAxisValue(MotionEvent.AXIS_VSCROLL).toInt().coerceIn(-127, 127).toByte()
        } else {
            report[3] = 0
        }
        
        sendUpdate()
        return true
    }


    private fun ensureUhidCreated() {
        if (!uhidCreated) {
            uhidCreated = true
            _controlMessages.tryEmit(listOf(ControlMessage.UhidCreate(
                id = deviceId,
                vendorId = 0x046D, // Logitech
                productId = 0xC077, // Mouse
                name = "Virtual HID Mouse",
                reportDesc = MOUSE_REPORT_DESC
            )))
        }
    }

    private fun sendUpdate() {
        _controlMessages.tryEmit(listOf(ControlMessage.UhidInput(
            id = deviceId,
            data = report.copyOf()
        )))
    }

    fun reset() {
        uhidCreated = false
        for (i in report.indices) report[i] = 0
        lastX = null
        lastY = null
    }

    fun close() {
        if (uhidCreated) {
            _controlMessages.tryEmit(listOf(ControlMessage.UhidDestroy(id = deviceId)))
            uhidCreated = false
        }
        reset()
    }
}

private val KEYBOARD_REPORT_DESC = byteArrayOf(
    0x05, 0x01,        // Usage Page (Generic Desktop)
    0x09, 0x06,        // Usage (Keyboard)
    0xA1.toByte(), 0x01,        // Collection (Application)
    0x05, 0x07,        //   Usage Page (Keyboard)
    0x19, 0xE0.toByte(),        //   Usage Minimum (Keyboard LeftControl)
    0x29, 0xE7.toByte(),        //   Usage Maximum (Keyboard Right GUI)
    0x15, 0x00,        //   Logical Minimum (0)
    0x25, 0x01,        //   Logical Maximum (1)
    0x75, 0x01,        //   Report Size (1)
    0x95.toByte(), 0x08,        //   Report Count (8)
    0x81.toByte(), 0x02,        //   Input (Data, Var, Abs)
    0x95.toByte(), 0x01,        //   Report Count (1)
    0x75.toByte(), 0x08,        //   Report Size (8)
    0x81.toByte(), 0x01,        //   Input (Cnst, Var, Abs)
    0x95.toByte(), 0x05,        //   Report Count (5)
    0x75, 0x01,        //   Report Size (1)
    0x05, 0x08,        //   Usage Page (LEDs)
    0x19, 0x01,        //   Usage Minimum (Num Lock)
    0x29, 0x05,        //   Usage Maximum (Kana)
    0x91.toByte(), 0x02,        //   Output (Data, Var, Abs)
    0x95.toByte(), 0x01,        //   Report Count (1)
    0x75, 0x03,        //   Report Size (3)
    0x91.toByte(), 0x01,        //   Output (Cnst, Var, Abs)
    0x95.toByte(), 0x06,        //   Report Count (6)
    0x75, 0x08,        //   Report Size (8)
    0x15, 0x00,        //   Logical Minimum (0)
    0x25, 0x65,        //   Logical Maximum (101)
    0x05, 0x07,        //   Usage Page (Keyboard)
    0x19, 0x00,        //   Usage Minimum (Reserved (no event indicated))
    0x29, 0x65,        //   Usage Maximum (Keyboard Application)
    0x81.toByte(), 0x00,        //   Input (Data, Ary, Abs)
    0xC0.toByte()             // End Collection
)

private val MOUSE_REPORT_DESC = byteArrayOf(
    0x05, 0x01,        // Usage Page (Generic Desktop)
    0x09, 0x02,        // Usage (Mouse)
    0xA1.toByte(), 0x01,        // Collection (Application)
    0x09, 0x01,        //   Usage (Pointer)
    0xA1.toByte(), 0x00,        //   Collection (Physical)
    0x05, 0x09,        //     Usage Page (Button)
    0x19, 0x01,        //     Usage Minimum (1)
    0x29, 0x03,        //     Usage Maximum (3)
    0x15, 0x00,        //     Logical Minimum (0)
    0x25, 0x01,        //     Logical Maximum (1)
    0x95.toByte(), 0x03,        //     Report Count (3)
    0x75, 0x01,        //     Report Size (1)
    0x81.toByte(), 0x02,        //     Input (Data,Var,Abs)
    0x95.toByte(), 0x01,        //     Report Count (1)
    0x75, 0x05,        //     Report Size (5)
    0x81.toByte(), 0x03,        //     Input (Cnst,Var,Abs)
    0x05, 0x01,        //     Usage Page (Generic Desktop)
    0x09, 0x30,        //     Usage (X)
    0x09, 0x31,        //     Usage (Y)
    0x15, 0x81.toByte(),        //     Logical Minimum (-127)
    0x25, 0x7F,        //     Logical Maximum (127)
    0x75, 0x08,        //     Report Size (8)
    0x95.toByte(), 0x02,        //     Report Count (2)
    0x81.toByte(), 0x06,        //     Input (Data,Var,Rel)
    0x05, 0x01,        //     Usage Page (Generic Desktop)
    0x09, 0x38,        //     Usage (Wheel)
    0x15, 0x81.toByte(),        //     Logical Minimum (-127)
    0x25, 0x7F,        //     Logical Maximum (127)
    0x75, 0x08,        //     Report Size (8)
    0x95.toByte(), 0x01,        //     Report Count (1)
    0x81.toByte(), 0x06,        //     Input (Data,Var,Rel)
    0xC0.toByte(),             //   End Collection
    0xC0.toByte()              // End Collection

)


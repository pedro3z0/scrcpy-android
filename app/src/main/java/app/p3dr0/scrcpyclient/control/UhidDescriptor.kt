package app.p3dr0.scrcpyclient.control

/**
 * Standard Gamepad HID Report Descriptor representing an Xbox-like controller.
 * Matches a 9-byte input report:
 * Byte 0: Left Stick X  (0-255)
 * Byte 1: Left Stick Y  (0-255)
 * Byte 2: Right Stick X (0-255)
 * Byte 3: Right Stick Y (0-255)
 * Byte 4: L2 Trigger    (0-255)
 * Byte 5: R2 Trigger    (0-255)
 * Byte 6: D-Pad (Hat)   (0-7, 8=null)
 * Byte 7-8: 16 buttons as bits
 */
val GAMEPAD_REPORT_DESC = byteArrayOf(
    0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop Ctrls)
    0x09.toByte(), 0x05.toByte(), // Usage (Game Pad)
    0xA1.toByte(), 0x01.toByte(), // Collection (Application)
    
    // 6 Axes: X, Y, Z, Rz, Rx, Ry
    0x05.toByte(), 0x01.toByte(), //   Usage Page (Generic Desktop Ctrls)
    0x09.toByte(), 0x30.toByte(), //   Usage (X)
    0x09.toByte(), 0x31.toByte(), //   Usage (Y)
    0x09.toByte(), 0x32.toByte(), //   Usage (Z)
    0x09.toByte(), 0x35.toByte(), //   Usage (Rz)
    0x09.toByte(), 0x33.toByte(), //   Usage (Rx)
    0x09.toByte(), 0x34.toByte(), //   Usage (Ry)
    0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
    0x26.toByte(), 0xFF.toByte(), 0x00.toByte(), //   Logical Maximum (255)
    0x75.toByte(), 0x08.toByte(), //   Report Size (8)
    0x95.toByte(), 0x06.toByte(), //   Report Count (6)
    0x81.toByte(), 0x02.toByte(), //   Input (Data,Var,Abs)
    
    // 1 Hat switch (D-Pad)
    0x09.toByte(), 0x39.toByte(), //   Usage (Hat switch)
    0x15.toByte(), 0x01.toByte(), //   Logical Minimum (1)
    0x25.toByte(), 0x08.toByte(), //   Logical Maximum (8)
    0x35.toByte(), 0x00.toByte(), //   Physical Minimum (0)
    0x46.toByte(), 0x3B.toByte(), 0x01.toByte(), // Physical Maximum (315)
    0x65.toByte(), 0x14.toByte(), //   Unit (System: English Rotation, Length: Centimeter)
    0x75.toByte(), 0x04.toByte(), //   Report Size (4)
    0x95.toByte(), 0x01.toByte(), //   Report Count (1)
    0x81.toByte(), 0x42.toByte(), //   Input (Data,Var,Abs,Null)
    
    // Padding for Hat switch to make it a full byte
    0x75.toByte(), 0x04.toByte(), //   Report Size (4)
    0x95.toByte(), 0x01.toByte(), //   Report Count (1)
    0x81.toByte(), 0x03.toByte(), //   Input (Cnst,Var,Abs)
    
    // 16 Buttons
    0x05.toByte(), 0x09.toByte(), //   Usage Page (Button)
    0x19.toByte(), 0x01.toByte(), //   Usage Minimum (1)
    0x29.toByte(), 0x10.toByte(), //   Usage Maximum (16)
    0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
    0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
    0x75.toByte(), 0x01.toByte(), //   Report Size (1)
    0x95.toByte(), 0x10.toByte(), //   Report Count (16)
    0x81.toByte(), 0x02.toByte(), //   Input (Data,Var,Abs)
    
    0xC0.toByte() // End Collection
)

/**
 * Controller Button bitmasks.
 */
object GamepadButton {
    const val A = 1 shl 0
    const val B = 1 shl 1
    const val C = 1 shl 2
    const val X = 1 shl 3
    const val Y = 1 shl 4
    const val Z = 1 shl 5
    const val L1 = 1 shl 6
    const val R1 = 1 shl 7
    const val L2 = 1 shl 8
    const val R2 = 1 shl 9
    const val SELECT = 1 shl 10
    const val START = 1 shl 11
    const val MODE = 1 shl 12
    const val THUMBL = 1 shl 13
    const val THUMBR = 1 shl 14
}

/**
 * Helper to construct the 9-byte input report for the gamepad.
 */
data class GamepadState(
    var leftX: Float = 0f,   // -1.0 to 1.0 -> maps to 0-255
    var leftY: Float = 0f,   
    var rightX: Float = 0f,  
    var rightY: Float = 0f,  
    var l2: Float = 0f,      // 0.0 to 1.0
    var r2: Float = 0f,      // 0.0 to 1.0
    var hat: Int = 8,        // 0=Up, 1=UpRight, 2=Right, ... 8=Null (neutral)
    var buttons: Int = 0     // Bitmask for 16 buttons
) {
    fun toByteArray(): ByteArray {
        val payload = ByteArray(9)
        payload[0] = mapAxis(leftX)
        payload[1] = mapAxis(leftY)
        payload[2] = mapAxis(rightX)
        payload[3] = mapAxis(rightY)
        payload[4] = mapTrigger(l2)
        payload[5] = mapTrigger(r2)
        payload[6] = hat.toByte()
        payload[7] = (buttons and 0xFF).toByte()
        payload[8] = ((buttons shr 8) and 0xFF).toByte()
        return payload
    }
    
    private fun mapAxis(value: Float): Byte {
        val clamped = value.coerceIn(-1f, 1f)
        val mapped = ((clamped + 1f) / 2f * 255f).toInt()
        return mapped.toByte()
    }
    
    private fun mapTrigger(value: Float): Byte {
        val clamped = value.coerceIn(0f, 1f)
        val mapped = (clamped * 255f).toInt()
        return mapped.toByte()
    }
}


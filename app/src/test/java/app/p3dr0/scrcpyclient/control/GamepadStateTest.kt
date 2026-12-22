package app.p3dr0.scrcpyclient.control

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class GamepadStateTest {

    @Test
    fun `test default state maps to neutral report`() {
        val state = GamepadState()
        val report = state.toByteArray()
        
        assertEquals(9, report.size)
        // Neutral sticks (0f) -> 127/128 (0x7F/0x80 unsigned)
        // 0f -> (0+1)/2 * 255 = 127.5 -> 127 -> 0x7F
        assertEquals(0x7F.toByte(), report[0]) // Left X
        assertEquals(0x7F.toByte(), report[1]) // Left Y
        assertEquals(0x7F.toByte(), report[2]) // Right X
        assertEquals(0x7F.toByte(), report[3]) // Right Y
        
        assertEquals(0x00.toByte(), report[4]) // L2
        assertEquals(0x00.toByte(), report[5]) // R2
        assertEquals(8.toByte(), report[6])    // Hat (Null)
        assertEquals(0x00.toByte(), report[7]) // Buttons Low
        assertEquals(0x00.toByte(), report[8]) // Buttons High
    }

    @Test
    fun `test stick mapping extremes`() {
        val state = GamepadState(
            leftX = -1.0f,
            leftY = 1.0f,
            rightX = 1.0f,
            rightY = -1.0f
        )
        val report = state.toByteArray()
        
        assertEquals(0x00.toByte(), report[0]) // Left X -1 -> 0
        assertEquals(0xFF.toByte(), report[1]) // Left Y 1 -> 255
        assertEquals(0xFF.toByte(), report[2]) // Right X 1 -> 255
        assertEquals(0x00.toByte(), report[3]) // Right Y -1 -> 0
    }

    @Test
    fun `test trigger mapping`() {
        val state = GamepadState(
            l2 = 0.5f,
            r2 = 1.0f
        )
        val report = state.toByteArray()
        
        // 0.5 * 255 = 127.5 -> 127 (0x7F)
        assertEquals(0x7F.toByte(), report[4]) 
        assertEquals(0xFF.toByte(), report[5])
    }

    @Test
    fun `test button bitmask serialization`() {
        val state = GamepadState(
            buttons = GamepadButton.A or GamepadButton.START or GamepadButton.THUMBR
        )
        // A = 1 shl 0 = 0x0001
        // START = 1 shl 11 = 0x0800
        // THUMBR = 1 shl 14 = 0x4000
        // Total = 0x4801
        
        val report = state.toByteArray()
        assertEquals(0x01.toByte(), report[7]) // Low byte
        assertEquals(0x48.toByte(), report[8]) // High byte
    }
    
    @Test
    fun `test hat mapping`() {
        val state = GamepadState(hat = 2) // Right
        val report = state.toByteArray()
        assertEquals(2.toByte(), report[6])
    }
}


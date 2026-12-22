package app.p3dr0.scrcpyclient.network.protocol

import app.p3dr0.scrcpyclient.data.model.Position
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ControlMessageSerializationTest {

    @Test
    fun `test InjectKeycode serialization`() {
        val msg = ControlMessage.InjectKeycode(
            action = 0, // DOWN
            keycode = 66, // ENTER
            repeat = 0,
            metaState = 0
        )
        val bytes = msg.serialize()
        
        assertEquals(14, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.INJECT_KEYCODE.toByte(), buffer.get())
        assertEquals(0.toByte(), buffer.get()) // action
        assertEquals(66, buffer.getInt()) // keycode
        assertEquals(0, buffer.getInt()) // repeat
        assertEquals(0, buffer.getInt()) // metaState
    }

    @Test
    fun `test InjectText serialization`() {
        val text = "hello scrcpy"
        val msg = ControlMessage.InjectText(text)
        val bytes = msg.serialize()
        
        val textBytes = text.toByteArray(Charsets.UTF_8)
        assertEquals(5 + textBytes.size, bytes.size)
        
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.INJECT_TEXT.toByte(), buffer.get())
        assertEquals(textBytes.size, buffer.getInt())
        val actualTextBytes = ByteArray(textBytes.size)
        buffer.get(actualTextBytes)
        assertArrayEquals(textBytes, actualTextBytes)
    }

    @Test
    fun `test InjectTouchEvent serialization`() {
        val pos = Position(x = 100, y = 200, screenWidth = 1080, screenHeight = 1920)
        val msg = ControlMessage.InjectTouchEvent(
            action = 0, // DOWN
            pointerId = 1L,
            position = pos,
            pressure = 1.0f,
            actionButton = 0,
            buttons = 0
        )
        val bytes = msg.serialize()
        
        assertEquals(32, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.INJECT_TOUCH_EVENT.toByte(), buffer.get())
        assertEquals(0.toByte(), buffer.get())
        assertEquals(1L, buffer.getLong())
        assertEquals(100, buffer.getInt())
        assertEquals(200, buffer.getInt())
        assertEquals(1080.toShort(), buffer.getShort())
        assertEquals(1920.toShort(), buffer.getShort())
        assertEquals(0xFFFF.toShort(), buffer.getShort()) // pressure 1.0f -> 0xFFFF
        assertEquals(0, buffer.getInt()) // actionButton
        assertEquals(0, buffer.getInt()) // buttons
    }

    @Test
    fun `test InjectScrollEvent serialization`() {
        val pos = Position(x = 50, y = 50, screenWidth = 100, screenHeight = 100)
        val msg = ControlMessage.InjectScrollEvent(
            position = pos,
            hScroll = 16f,
            vScroll = -16f,
            buttons = 0
        )
        val bytes = msg.serialize()
        
        assertEquals(21, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.INJECT_SCROLL_EVENT.toByte(), buffer.get())
        assertEquals(50, buffer.getInt())
        assertEquals(50, buffer.getInt())
        assertEquals(100.toShort(), buffer.getShort())
        assertEquals(100.toShort(), buffer.getShort())
        
        // normalized = value / 16f. 16f -> 1f, -16f -> -1f
        // 1f * 0x8000 = 0x8000 -> 32768 (clamped to 32767 = 0x7FFF)
        // -1f * 0x8000 = -0x8000 -> -32768
        assertEquals(0x7FFF.toShort(), buffer.getShort())
        assertEquals((-0x8000).toShort(), buffer.getShort())
        assertEquals(0, buffer.getInt())
    }

    @Test
    fun `test UhidCreate serialization`() {
        val reportDesc = byteArrayOf(0x01, 0x02, 0x03)
        val msg = ControlMessage.UhidCreate(
            id = 1,
            vendorId = 0x1234,
            productId = 0x5678,
            name = "Test HID",
            reportDesc = reportDesc
        )
        val bytes = msg.serialize()
        
        val nameBytes = "Test HID".toByteArray(Charsets.UTF_8)
        assertEquals(10 + nameBytes.size + reportDesc.size, bytes.size)
        
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.UHID_CREATE.toByte(), buffer.get())
        assertEquals(1.toShort(), buffer.getShort())
        assertEquals(0x1234.toShort(), buffer.getShort())
        assertEquals(0x5678.toShort(), buffer.getShort())
        assertEquals(nameBytes.size.toByte(), buffer.get())
        val actualNameBytes = ByteArray(nameBytes.size)
        buffer.get(actualNameBytes)
        assertArrayEquals(nameBytes, actualNameBytes)
        assertEquals(reportDesc.size.toShort(), buffer.getShort())
        val actualDescBytes = ByteArray(reportDesc.size)
        buffer.get(actualDescBytes)
        assertArrayEquals(reportDesc, actualDescBytes)
    }

    @Test
    fun `test ResizeDisplay serialization`() {
        val bytes = ControlMessage.ResizeDisplay(width = 1080, height = 2400).serialize()

        assertEquals(5, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.RESIZE_DISPLAY.toByte(), buffer.get())
        assertEquals(1080.toShort(), buffer.getShort())
        assertEquals(2400.toShort(), buffer.getShort())
    }

    @Test
    fun `test ScanFile serialization`() {
        val path = "/sdcard/Download/file.txt"
        val bytes = ControlMessage.ScanFile(path).serialize()
        val pathBytes = path.toByteArray(Charsets.UTF_8)

        assertEquals(1 + 4 + pathBytes.size, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.SCAN_FILE.toByte(), buffer.get())
        assertEquals(pathBytes.size, buffer.getInt())
        val actual = ByteArray(pathBytes.size)
        buffer.get(actual)
        assertArrayEquals(pathBytes, actual)
    }

    @Test
    fun `test CameraSetTorch serialization`() {
        assertArrayEquals(
            byteArrayOf(ControlMessageType.CAMERA_SET_TORCH.toByte(), 1),
            ControlMessage.CameraSetTorch(true).serialize()
        )
        assertArrayEquals(
            byteArrayOf(ControlMessageType.CAMERA_SET_TORCH.toByte(), 0),
            ControlMessage.CameraSetTorch(false).serialize()
        )
    }

    @Test
    fun `test InjectText is truncated to 300 bytes on a code point boundary`() {
        val text = "é".repeat(200) // 400 UTF-8 bytes
        val bytes = ControlMessage.InjectText(text).serialize()

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.INJECT_TEXT.toByte(), buffer.get())
        val length = buffer.int
        assertEquals(300, length)
        val payload = ByteArray(length)
        buffer.get(payload)
        assertEquals("é".repeat(150), String(payload, Charsets.UTF_8))
    }

    @Test
    fun `test UhidInput serialization`() {
        val data = byteArrayOf(0xAA.toByte(), 0xBB.toByte())
        val msg = ControlMessage.UhidInput(id = 2, data = data)
        val bytes = msg.serialize()
        
        assertEquals(5 + data.size, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals(ControlMessageType.UHID_INPUT.toByte(), buffer.get())
        assertEquals(2.toShort(), buffer.getShort())
        assertEquals(data.size.toShort(), buffer.getShort())
        val actualData = ByteArray(data.size)
        buffer.get(actualData)
        assertArrayEquals(data, actualData)
    }
}


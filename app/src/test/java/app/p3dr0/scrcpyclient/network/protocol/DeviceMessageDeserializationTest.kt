package app.p3dr0.scrcpyclient.network.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DeviceMessageDeserializationTest {

    @Test
    fun `test Clipboard deserialization`() {
        val text = "hello scrcpy device"
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(1 + 4 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(textBytes.size)
        buffer.put(textBytes)
        
        val result = DeviceMessage.deserialize(buffer.array())
        assertTrue(result?.first is DeviceMessage.Clipboard)
        val msg = result?.first as DeviceMessage.Clipboard
        assertEquals(text, msg.text)
        assertEquals(1 + 4 + textBytes.size, result.second)
    }

    @Test
    fun `test AckClipboard deserialization`() {
        val sequence = 123456L
        val buffer = ByteBuffer.allocate(1 + 8).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.ACK_CLIPBOARD.toByte())
        buffer.putLong(sequence)
        
        val result = DeviceMessage.deserialize(buffer.array())
        assertTrue(result?.first is DeviceMessage.AckClipboard)
        val msg = result?.first as DeviceMessage.AckClipboard
        assertEquals(sequence, msg.sequence)
        assertEquals(9, result.second)
    }

    @Test
    fun `test UhidOutput deserialization`() {
        val data = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val buffer = ByteBuffer.allocate(1 + 2 + 2 + data.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.UHID_OUTPUT.toByte())
        buffer.putShort(10.toShort()) // id
        buffer.putShort(data.size.toShort()) // size
        buffer.put(data)
        
        val result = DeviceMessage.deserialize(buffer.array())
        assertTrue(result?.first is DeviceMessage.UhidOutput)
        val msg = result?.first as DeviceMessage.UhidOutput
        assertEquals(10, msg.id)
        assertArrayEquals(data, msg.data)
        assertEquals(5 + data.size, result.second)
    }

    @Test
    fun `test deserialize from a slice with offset`() {
        val text = "slice"
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val message = ByteBuffer.allocate(1 + 4 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
            .put(DeviceMessageType.CLIPBOARD.toByte())
            .putInt(textBytes.size)
            .put(textBytes)
            .array()

        // Surround the message with unrelated bytes and parse only the slice.
        val padded = ByteArray(message.size + 4) { 0x7F }
        System.arraycopy(message, 0, padded, 2, message.size)

        val result = DeviceMessage.deserialize(padded, 2, message.size)
        val msg = result?.first as DeviceMessage.Clipboard
        assertEquals(text, msg.text)
        assertEquals(message.size, result.second)
    }

    @Test
    fun `test negative clipboard length is rejected`() {
        val buffer = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(-1)

        try {
            DeviceMessage.deserialize(buffer.array())
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `test incomplete message returns null`() {
        val buffer = ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(100) // Claims 100 bytes follow, but none do
        
        val result = DeviceMessage.deserialize(buffer.array())
        assertNull(result)
    }
    
    @Test
    fun `test empty data returns null`() {
        assertNull(DeviceMessage.deserialize(byteArrayOf()))
    }
}


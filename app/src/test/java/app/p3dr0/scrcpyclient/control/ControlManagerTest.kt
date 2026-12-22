package app.p3dr0.scrcpyclient.control

import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import app.p3dr0.scrcpyclient.network.protocol.DeviceMessage
import app.p3dr0.scrcpyclient.network.protocol.DeviceMessageType
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ControlManagerTest {

    private lateinit var controlManager: ControlManager
    private lateinit var outputStream: ByteArrayOutputStream

    @Before
    fun setup() {
        controlManager = ControlManager()
        outputStream = ByteArrayOutputStream()
    }

    @Test
    fun `test send writes to output stream`() = runTest {
        val inputStream = ByteArrayInputStream(byteArrayOf())
        controlManager.init(inputStream, outputStream)
        
        val msg = ControlMessage.BackOrScreenOn(action = 0)
        controlManager.send(msg)
        
        assertArrayEquals(msg.serialize(), outputStream.toByteArray())
    }

    @Test
    fun `test sendBatch writes all messages`() = runTest {
        val inputStream = ByteArrayInputStream(byteArrayOf())
        controlManager.init(inputStream, outputStream)
        
        val msg1 = ControlMessage.BackOrScreenOn(action = 0)
        val msg2 = ControlMessage.BackOrScreenOn(action = 1)
        controlManager.sendBatch(listOf(msg1, msg2))
        
        val expected = msg1.serialize() + msg2.serialize()
        assertArrayEquals(expected, outputStream.toByteArray())
    }

    @Test
    fun `test deviceMessages flow parses clipboard`() = runTest {
        val text = "copied text"
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(1 + 4 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(textBytes.size)
        buffer.put(textBytes)
        val data = buffer.array()
        
        val inputStream = ByteArrayInputStream(data)
        controlManager.init(inputStream, outputStream)
        
        val messages = controlManager.deviceMessages().take(1).toList()
        assertEquals(1, messages.size)
        assertTrue(messages[0] is DeviceMessage.Clipboard)
        assertEquals(text, (messages[0] as DeviceMessage.Clipboard).text)
    }

    @Test
    fun `test clipboardUpdates flow receives text`() = runTest {
        val text = "update"
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(1 + 4 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(textBytes.size)
        buffer.put(textBytes)
        
        val inputStream = ByteArrayInputStream(buffer.array())
        controlManager.init(inputStream, outputStream)
        
        // Start collecting updates in background
        val result = mutableListOf<String>()
        val job = launch {
            controlManager.clipboardUpdates.take(1).toList(result)
        }
        
        // Trigger device messages parsing
        controlManager.deviceMessages().take(1).toList()
        
        job.join()
        assertEquals(1, result.size)
        assertEquals(text, result[0])
    }

    @Test
    fun `test uhidOutput flow receives data`() = runTest {
        val data = byteArrayOf(0x01, 0x02)
        val buffer = ByteBuffer.allocate(5 + data.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.UHID_OUTPUT.toByte())
        buffer.putShort(1.toShort()) // id
        buffer.putShort(data.size.toShort())
        buffer.put(data)
        
        val inputStream = ByteArrayInputStream(buffer.array())
        controlManager.init(inputStream, outputStream)
        
        val result = mutableListOf<DeviceMessage.UhidOutput>()
        val job = launch {
            controlManager.uhidOutput.take(1).toList(result)
        }
        
        controlManager.deviceMessages().take(1).toList()
        
        job.join()
        assertEquals(1, result.size)
        assertEquals(1, result[0].id)
        assertArrayEquals(data, result[0].data)
    }
    
    @Test
    fun `test deviceMessages handles clipboard larger than the read buffer`() = runTest {
        // Larger than the 4 KB initial buffer: the buffer must grow instead of
        // stalling forever.
        val text = "x".repeat(10_000)
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(1 + 4 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(DeviceMessageType.CLIPBOARD.toByte())
        buffer.putInt(textBytes.size)
        buffer.put(textBytes)

        controlManager.init(ByteArrayInputStream(buffer.array()), outputStream)

        val messages = controlManager.deviceMessages().take(1).toList()
        assertEquals(1, messages.size)
        assertEquals(text, (messages[0] as DeviceMessage.Clipboard).text)
    }

    // Helper to allow assertTrue in test
    private fun assertTrue(value: Boolean) = org.junit.Assert.assertTrue(value)
}


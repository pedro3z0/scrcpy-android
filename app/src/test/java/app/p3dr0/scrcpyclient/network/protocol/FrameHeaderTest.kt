package app.p3dr0.scrcpyclient.network.protocol

import app.p3dr0.scrcpyclient.util.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FrameHeaderTest {

    @Test
    fun `test FrameHeader parse normal frame`() {
        val pts = 123456789L
        val size = 50000
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(pts)
        buffer.putInt(size)
        
        val header = FrameHeader.parse(buffer.array())
        assertEquals(pts, header.pts)
        assertEquals(size, header.size)
        assertFalse(header.isConfig)
        assertFalse(header.isKeyFrame)
        assertFalse(header.isSession)
    }

    @Test
    fun `test FrameHeader parse config frame`() {
        val pts = 0L
        val size = 32
        val ptsAndFlags = pts or Constants.PACKET_FLAG_CONFIG
        
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(ptsAndFlags)
        buffer.putInt(size)
        
        val header = FrameHeader.parse(buffer.array())
        assertEquals(pts, header.pts)
        assertEquals(size, header.size)
        assertTrue(header.isConfig)
        assertFalse(header.isKeyFrame)
        assertFalse(header.isSession)
    }

    @Test
    fun `test FrameHeader parse key frame`() {
        val pts = 987654L
        val size = 100000
        val ptsAndFlags = pts or Constants.PACKET_FLAG_KEY_FRAME
        
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(ptsAndFlags)
        buffer.putInt(size)
        
        val header = FrameHeader.parse(buffer.array())
        assertEquals(pts, header.pts)
        assertEquals(size, header.size)
        assertFalse(header.isConfig)
        assertTrue(header.isKeyFrame)
        assertFalse(header.isSession)
    }

    @Test
    fun `test FrameHeader parse session packet`() {
        val width = 1080
        val height = 1920
        val flags = 0x80000001.toInt() // session flag + client resized

        val buffer = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(flags)
        buffer.putInt(width)
        buffer.putInt(height)

        val header = FrameHeader.parse(buffer.array())
        assertTrue(header.isSession)
        assertEquals(width, header.sessionWidth)
        assertEquals(height, header.sessionHeight)
        assertTrue(header.isClientResize)

        // Session packets must not be mistaken for media packets.
        assertFalse(header.isConfig)
        assertFalse(header.isKeyFrame)
    }

    @Test
    fun `test VideoCodecMeta parse`() {
        val codecId = 0x68323634 // 'h264'
        
        val buffer = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(codecId)
        
        val meta = VideoCodecMeta.parse(buffer.array())
        assertEquals(codecId, meta.codecId)
    }

    @Test
    fun `test AudioCodecMeta parse`() {
        val codecId = 0x6f707573 // 'opus'
        val buffer = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(codecId)
        
        val meta = AudioCodecMeta.parse(buffer.array())
        assertEquals(codecId, meta.codecId)
    }
}

package app.p3dr0.scrcpyclient.decoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DemuxerTest {

    private fun sessionPacket(width: Int, height: Int, clientResize: Boolean = false): ByteArray {
        val flags = 0x80000000.toInt() or if (clientResize) 1 else 0
        return ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
            .putInt(flags)
            .putInt(width)
            .putInt(height)
            .array()
    }

    private fun mediaPacket(pts: Long, payload: ByteArray, keyFrame: Boolean = false, config: Boolean = false): ByteArray {
        var ptsAndFlags = pts
        if (keyFrame) ptsAndFlags = ptsAndFlags or (1L shl 61)
        if (config) ptsAndFlags = 1L shl 62
        return ByteBuffer.allocate(12 + payload.size).order(ByteOrder.BIG_ENDIAN)
            .putLong(ptsAndFlags)
            .putInt(payload.size)
            .put(payload)
            .array()
    }

    @Test
    fun `video demuxer separates session packets from media packets`() {
        val out = ByteArrayOutputStream()
        out.write(sessionPacket(1080, 2400, clientResize = true))
        out.write(mediaPacket(1234L, byteArrayOf(1, 2, 3), keyFrame = true))

        val demuxer = VideoDemuxer(ByteArrayInputStream(out.toByteArray()))

        val session = demuxer.readPacket()
        assertTrue(session.isSession)
        assertEquals(1080, session.sessionWidth)
        assertEquals(2400, session.sessionHeight)
        assertTrue(session.isClientResize)

        val media = demuxer.readPacket()
        assertFalse(media.isSession)
        assertEquals(1234L, media.pts)
        assertTrue(media.isKeyFrame)
        assertEquals(3, media.data.limit())
    }

    @Test
    fun `video demuxer parses config packets with the new flag layout`() {
        val out = ByteArrayOutputStream()
        out.write(sessionPacket(720, 1280))
        out.write(mediaPacket(0L, byteArrayOf(9, 8), config = true))

        val demuxer = VideoDemuxer(ByteArrayInputStream(out.toByteArray()))
        demuxer.readPacket() // session

        val config = demuxer.readPacket()
        assertTrue(config.isConfig)
        assertFalse(config.isKeyFrame)
        assertEquals(0L, config.pts)
        assertEquals(2, config.data.limit())
    }

    @Test
    fun `audio demuxer parses packets`() {
        val out = ByteArrayOutputStream()
        out.write(mediaPacket(42L, byteArrayOf(7, 7, 7)))

        val packet = AudioDemuxer(ByteArrayInputStream(out.toByteArray())).readPacket()

        assertEquals(42L, packet.pts)
        assertEquals(3, packet.data.limit())
    }
}

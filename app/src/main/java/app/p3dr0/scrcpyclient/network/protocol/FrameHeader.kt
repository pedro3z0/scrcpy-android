package app.p3dr0.scrcpyclient.network.protocol

import app.p3dr0.scrcpyclient.util.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Represents a frame header from the video/audio stream.
 *
 * Format (12 bytes total), as of scrcpy 4.0+:
 * - Bytes 0-7: PTS with flags
 *   - Bit 63: session packet flag (video only)
 *   - Bit 62: config packet flag
 *   - Bit 61: key frame flag
 *   - Bits 0-60: PTS value in microseconds
 * - Bytes 8-11: Packet size (u32)
 *
 * A session packet (bit 63 set) has a different payload:
 * - Byte 0: 0x80 | client-resized flag
 * - Bytes 4-7: video width
 * - Bytes 8-11: video height
 */
data class FrameHeader(
    val pts: Long,
    val size: Int,
    val isConfig: Boolean,
    val isKeyFrame: Boolean,
    val isSession: Boolean = false,
    val sessionWidth: Int = 0,
    val sessionHeight: Int = 0,
    val isClientResize: Boolean = false
) {
    companion object {
        const val SIZE = 12

        /** Flag bit set in the first byte of a session packet. */
        const val SESSION_FLAG_BYTE = 0x80

        /**
         * Parses a frame header from 12 bytes of data.
         */
        fun parse(data: ByteArray): FrameHeader {
            require(data.size >= SIZE) { "Frame header requires $SIZE bytes, got ${data.size}" }

            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            return parse(buffer)
        }

        /**
         * Parses a frame header from a ByteBuffer.
         * Advances the buffer position by SIZE bytes.
         */
        fun parse(buffer: ByteBuffer): FrameHeader {
            require(buffer.remaining() >= SIZE) { "Frame header requires $SIZE bytes" }

            val ptsAndFlags = buffer.long
            val packetSize = buffer.int

            if (ptsAndFlags and Constants.PACKET_FLAG_SESSION != 0L) {
                // Session packet: first 4 bytes are flags, then width and height.
                val flags = (ptsAndFlags ushr 32).toInt()
                return FrameHeader(
                    pts = 0L,
                    size = 0,
                    isConfig = false,
                    isKeyFrame = false,
                    isSession = true,
                    sessionWidth = ptsAndFlags.toInt(),
                    sessionHeight = packetSize,
                    isClientResize = (flags and 1) != 0
                )
            }

            val isConfig = (ptsAndFlags and Constants.PACKET_FLAG_CONFIG) != 0L
            val isKeyFrame = (ptsAndFlags and Constants.PACKET_FLAG_KEY_FRAME) != 0L
            val pts = ptsAndFlags and Constants.PTS_MASK

            return FrameHeader(
                pts = pts,
                size = packetSize,
                isConfig = isConfig,
                isKeyFrame = isKeyFrame
            )
        }
    }
}

/**
 * Video codec metadata received at connection start.
 *
 * Format (4 bytes since scrcpy 4.0):
 * - Bytes 0-3: Codec ID (u32)
 *
 * The video size is not part of this header anymore; it is sent in the
 * session packets that precede each capture session (see [FrameHeader]).
 */
data class VideoCodecMeta(
    val codecId: Int
) {
    companion object {
        const val SIZE = 4

        fun parse(data: ByteArray): VideoCodecMeta {
            require(data.size >= SIZE) { "Video codec meta requires $SIZE bytes" }

            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            return VideoCodecMeta(codecId = buffer.int)
        }
    }
}

/**
 * Audio codec metadata received at connection start.
 * 
 * Format (4 bytes):
 * - Bytes 0-3: Codec ID (u32)
 */
data class AudioCodecMeta(
    val codecId: Int
) {
    companion object {
        const val SIZE = 4
        
        fun parse(data: ByteArray): AudioCodecMeta {
            require(data.size >= SIZE) { "Audio codec meta requires $SIZE bytes" }
            
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            return AudioCodecMeta(codecId = buffer.int)
        }
    }
}


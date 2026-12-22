package app.p3dr0.scrcpyclient.decoder

import app.p3dr0.scrcpyclient.network.protocol.FrameHeader
import app.p3dr0.scrcpyclient.util.Constants
import app.p3dr0.scrcpyclient.util.readFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Represents a video packet from the stream.
 *
 * Session packets carry the video size for a new capture session (initial
 * start, rotation or resize). They have no payload and must not be fed to the
 * decoder.
 */
data class VideoPacket(
    val pts: Long,
    val data: ByteBuffer,
    val isConfig: Boolean,
    val isKeyFrame: Boolean,
    val isSession: Boolean = false,
    val sessionWidth: Int = 0,
    val sessionHeight: Int = 0,
    val isClientResize: Boolean = false,
    /** Time when the packet was received from the network (ms). */
    val receptionTime: Long = System.currentTimeMillis()
)

/**
 * Demuxer for the scrcpy video stream.
 * Parses frame headers and extracts video packets.
 */
class VideoDemuxer(private val input: InputStream) {
    
    private val headerBuffer = ByteArray(FrameHeader.SIZE)
    
    /**
     * Returns a Flow of video packets from the stream.
     * The flow completes when the stream ends or an error occurs.
     */
    fun packets(): Flow<VideoPacket> = flow {
        while (true) {
            // Read frame header
            input.readFully(headerBuffer)
            val header = FrameHeader.parse(headerBuffer)
            
            if (header.isSession) {
                // Session packet: no payload, just the new video size.
                emit(
                    VideoPacket(
                        pts = 0L,
                        data = EMPTY_BUFFER,
                        isConfig = false,
                        isKeyFrame = false,
                        isSession = true,
                        sessionWidth = header.sessionWidth,
                        sessionHeight = header.sessionHeight,
                        isClientResize = header.isClientResize
                    )
                )
                continue
            }
            
            // Read packet data
            require(header.size in 0..Constants.MAX_PACKET_SIZE) { "Invalid video packet size: ${header.size}" }
            val packetData = input.readFully(header.size)
            
            emit(
                VideoPacket(
                    pts = header.pts,
                    data = ByteBuffer.wrap(packetData),
                    isConfig = header.isConfig,
                    isKeyFrame = header.isKeyFrame
                )
            )
        }
    }.flowOn(Dispatchers.IO)
    
    /**
     * Reads a single video packet from the stream.
     * Blocking call - use from IO dispatcher.
     */
    fun readPacket(): VideoPacket {
        input.readFully(headerBuffer)
        val header = FrameHeader.parse(headerBuffer)
        
        if (header.isSession) {
            return VideoPacket(
                pts = 0L,
                data = EMPTY_BUFFER,
                isConfig = false,
                isKeyFrame = false,
                isSession = true,
                sessionWidth = header.sessionWidth,
                sessionHeight = header.sessionHeight,
                isClientResize = header.isClientResize
            )
        }
        
        require(header.size in 0..Constants.MAX_PACKET_SIZE) { "Invalid video packet size: ${header.size}" }
        val packetData = input.readFully(header.size)
        
        return VideoPacket(
            pts = header.pts,
            data = ByteBuffer.wrap(packetData),
            isConfig = header.isConfig,
            isKeyFrame = header.isKeyFrame
        )
    }
    
    private companion object {
        val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocate(0)
    }
}

/**
 * Represents an audio packet from the stream.
 */
data class AudioPacket(
    val pts: Long,
    val data: ByteBuffer,
    val isConfig: Boolean
)

/**
 * Demuxer for the scrcpy audio stream.
 * Parses frame headers and extracts audio packets.
 */
class AudioDemuxer(private val input: InputStream) {
    
    private val headerBuffer = ByteArray(FrameHeader.SIZE)
    
    /**
     * Returns a Flow of audio packets from the stream.
     */
    fun packets(): Flow<AudioPacket> = flow {
        while (true) {
            input.readFully(headerBuffer)
            val header = FrameHeader.parse(headerBuffer)
            require(header.size in 0..Constants.MAX_PACKET_SIZE) { "Invalid audio packet size: ${header.size}" }
            val packetData = input.readFully(header.size)
            
            emit(
                AudioPacket(
                    pts = header.pts,
                    data = ByteBuffer.wrap(packetData),
                    isConfig = header.isConfig
                )
            )
        }
    }.flowOn(Dispatchers.IO)
    
    /**
     * Reads a single audio packet from the stream.
     * Blocking call - use from IO dispatcher.
     */
    fun readPacket(): AudioPacket {
        input.readFully(headerBuffer)
        val header = FrameHeader.parse(headerBuffer)
        require(header.size in 0..Constants.MAX_PACKET_SIZE) { "Invalid audio packet size: ${header.size}" }
        val packetData = input.readFully(header.size)
        
        return AudioPacket(
            pts = header.pts,
            data = ByteBuffer.wrap(packetData),
            isConfig = header.isConfig
        )
    }
}


package app.p3dr0.scrcpyclient.decoder

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import app.p3dr0.scrcpyclient.util.DebugLog
import app.p3dr0.scrcpyclient.data.model.AudioCodec
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * MediaCodec-based audio decoder for OPUS/AAC/FLAC streams.
 * Decodes audio packets and plays them via AudioTrack.
 *
 * Uses a dual-queue pattern to avoid losing input buffer indices:
 * - [availableIndices] stores buffer indices from [MediaCodec.Callback.onInputBufferAvailable]
 * - [packetQueue] stores incoming packets from [decode]
 * - [drainQueue] matches them on the handler thread
 */
class AudioDecoder(
    private val codec: AudioCodec,
    private val sampleRate: Int = 48000,
    private val channelCount: Int = 2
) {
    companion object {
        private const val TAG = "AudioDecoder"
    }
    
    private var mediaCodec: MediaCodec? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var currentSampleRate: Int = 0

    @Volatile
    private var currentChannelCount: Int = 0

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    
    private val isRunning = AtomicBoolean(false)
    private val packetQueue = LinkedBlockingQueue<AudioPacket>(100)
    private var lastDropLogTime = 0L
    private val availableIndices = LinkedBlockingQueue<Int>()
    private val _errors = Channel<String>(Channel.BUFFERED)
    
    /** Flow of fatal error messages. */
    val errors: Flow<String> = _errors.receiveAsFlow()
    
    /**
     * Configures the audio decoder with codec-specific data.
     */
    /**
     * Opens (or re-opens) the [AudioTrack] for the given PCM format.
     * The decoder's real output format is only known after it starts, so this
     * may be called again from [DecoderCallback.onOutputFormatChanged].
     */
    private fun openAudioTrack(rate: Int, channels: Int) = synchronized(this) {
        if (rate <= 0 || channels <= 0) return@synchronized

        val channelMask = when (channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> AudioFormat.CHANNEL_OUT_STEREO
        }

        val minBufferSize = AudioTrack.getMinBufferSize(
            rate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        )

        DebugLog.d(TAG, "Opening AudioTrack: ${rate}Hz ${channels}ch, min buffer: $minBufferSize")

        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(channelMask)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(kotlin.math.max(minBufferSize, 1024) * 4)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            track.play()

            val old = audioTrack
            audioTrack = track
            currentSampleRate = rate
            currentChannelCount = channels

            try {
                old?.stop()
                old?.release()
            } catch (e: Exception) {
                DebugLog.w(TAG, "Error releasing previous AudioTrack", e)
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to initialize AudioTrack", e)
        }
    }

    fun configure(csd: ByteBuffer? = null) = synchronized(this) {
        if (isRunning.get() || mediaCodec != null) return@synchronized

        // Optimistic format; corrected when the decoder reports its real one.
        openAudioTrack(sampleRate, channelCount)

        val format = MediaFormat.createAudioFormat(codec.mimeType, sampleRate, channelCount)
        
        csd?.let {
            it.rewind()
            format.setByteBuffer("csd-0", it)
        }
        
        handlerThread = HandlerThread("AudioDecoder", android.os.Process.THREAD_PRIORITY_URGENT_AUDIO).apply { start() }
        handler = Handler(handlerThread!!.looper)
        
        var newCodec: MediaCodec? = null
        try {
            val decoderName = findDecoderName(codec.mimeType)
            newCodec = if (decoderName != null) MediaCodec.createByCodecName(decoderName) else MediaCodec.createDecoderByType(codec.mimeType)
            newCodec.setCallback(DecoderCallback(), handler)
            newCodec.configure(format, null, null, 0)
            newCodec.start()
            mediaCodec = newCodec
            isRunning.set(true)
            DebugLog.d(TAG, "Audio decoder configuration complete (used: ${newCodec.name})")
        } catch (e: Exception) {
            // Do not leak the partially configured codec, the audio track or
            // the handler thread.
            try { newCodec?.setCallback(null) } catch (_: Exception) {}
            try { newCodec?.stop() } catch (_: Exception) {}
            try { newCodec?.release() } catch (_: Exception) {}
            try { audioTrack?.release() } catch (_: Exception) {}
            audioTrack = null
            handlerThread?.quit()
            handlerThread = null
            handler = null
            DebugLog.e(TAG, "Failed to initialize audio MediaCodec", e)
            isRunning.set(false)
            _errors.trySend("Decoder init failed: ${e.message}")
        }
        
        DebugLog.d(TAG, "Audio decoder configured: ${codec.mimeType}, ${sampleRate}Hz, ${channelCount}ch")
    }

    private fun isEmulator(): Boolean {
        return (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
                || Build.FINGERPRINT.contains("generic")
                || Build.FINGERPRINT.contains("vbox")
                || Build.PRODUCT.contains("sdk")
                || Build.PRODUCT.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
    }

    private fun findDecoderName(mimeType: String): String? {
        if (isEmulator() && mimeType == "audio/opus") {
            return "c2.android.opus.decoder"
        }
        return null
    }
    
    /**
     * Queues an audio packet for decoding.
     * Posts a drain operation to the handler thread to match packets with available input buffers.
     */
    fun decode(packet: AudioPacket) {
        if (!isRunning.get()) return
        
        if (!packetQueue.offer(packet)) {
            val now = System.currentTimeMillis()
            if (now - lastDropLogTime > 2000) {
                DebugLog.w(TAG, "Audio packet queue full, dropping sample (spammed)")
                lastDropLogTime = now
            }
        }
        handler?.post { drainQueue() }
    }
    
    /**
     * Releases the decoder and audio resources.
     */
    fun release() {
        if (!isRunning.getAndSet(false) && mediaCodec == null) return

        // Stop/release outside the lock to avoid deadlocking with a callback
        // thread that is blocked in fillInputBuffer().
        val codec: MediaCodec?
        val track: AudioTrack?
        val thread: HandlerThread?
        synchronized(this) {
            codec = mediaCodec
            mediaCodec = null
            track = audioTrack
            audioTrack = null
            thread = handlerThread
            handlerThread = null
            handler = null
            availableIndices.clear()
            packetQueue.clear()
        }
        
        try {
            track?.stop()
            track?.release()
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error releasing AudioTrack", e)
        }

        try {
            codec?.setCallback(null)
            codec?.stop()
        } catch (e: IllegalStateException) {
            // Swallowing IllegalStateException on stop() as it might be in an uninitialized or error state
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error stopping MediaCodec", e)
        }

        try {
            codec?.release()
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error releasing MediaCodec", e)
        }

        thread?.quit()

        _errors.close()
        DebugLog.d(TAG, "Audio decoder released")
    }

    /**
     * Matches available input buffer indices with queued packets and feeds MediaCodec.
     * Must run on the handler thread.
     */
    private fun drainQueue() {
        while (isRunning.get()) {
            val index = availableIndices.poll() ?: return
            val packet = packetQueue.poll()
            if (packet == null) {
                availableIndices.offer(index)
                return
            }
            fillInputBuffer(index, packet)
        }
    }

    /**
     * Fills an input buffer with packet data and submits it to MediaCodec.
     */
    private fun fillInputBuffer(index: Int, packet: AudioPacket) {
        synchronized(this) {
        if (!isRunning.get()) return@synchronized
        try {
            val codec = mediaCodec ?: return@synchronized
            val inputBuffer = try { codec.getInputBuffer(index) } catch (e: IllegalStateException) { null } ?: return
            inputBuffer.clear()
            
            val data = packet.data
            data.rewind()
            val inputSize = data.limit()
            inputBuffer.put(data)
            
            val flags = if (packet.isConfig) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
            try {
                codec.queueInputBuffer(index, 0, inputSize, packet.pts, flags)
                
                if (packet.pts % 1000000 < 50000) {
                    DebugLog.d(TAG, "Queued audio input: size=$inputSize, pts=${packet.pts}")
                }
            } catch (e: IllegalStateException) {
                DebugLog.e(TAG, "Codec transitioned to invalid state during queueInputBuffer", e)
                isRunning.set(false)
                _errors.trySend(e.message ?: "IllegalStateException during queueInputBuffer")
            } catch (e: MediaCodec.CodecException) {
                DebugLog.e(TAG, "Codec error during queueInputBuffer: ${e.message}", e)
                isRunning.set(false)
                _errors.trySend(e.message ?: "CodecException during queueInputBuffer")
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error filling input buffer", e)
            isRunning.set(false)
        }
    }
}
    
    private inner class DecoderCallback : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
            if (!isRunning.get()) return
            availableIndices.offer(index)
            drainQueue()
        }
        
        override fun onOutputBufferAvailable(
            codec: MediaCodec,
            index: Int,
            info: MediaCodec.BufferInfo
        ) {
            if (!isRunning.get()) return
            
            try {
                if (info.presentationTimeUs % 1000000 < 50000) {
                    DebugLog.d(TAG, "Audio output available: size=${info.size}, pts=${info.presentationTimeUs}")
                }
                val outputBuffer = codec.getOutputBuffer(index)
                if (outputBuffer != null && info.size > 0) {
                    val audioData = ByteArray(info.size)
                    outputBuffer.position(info.offset)
                    outputBuffer.get(audioData, 0, info.size)
                    audioTrack?.write(audioData, 0, audioData.size)
                }
                codec.releaseOutputBuffer(index, false)
            } catch (e: Exception) {
                DebugLog.e(TAG, "Error processing output buffer", e)
            }
        }
        
        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            isRunning.set(false)
            DebugLog.e(TAG, "MediaCodec error", e)
            _errors.trySend("Audio decode error: ${e.message}")
        }
        
        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            val newSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val newChannelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            DebugLog.d(TAG, "Audio format changed: ${newSampleRate}Hz, ${newChannelCount}ch")

            // The stream format may differ from the initial guess (e.g. AAC
            // at 44.1 kHz): recreate the AudioTrack so speed and pitch match.
            if (newSampleRate != currentSampleRate || newChannelCount != currentChannelCount) {
                openAudioTrack(newSampleRate, newChannelCount)
            }
        }
    }
}


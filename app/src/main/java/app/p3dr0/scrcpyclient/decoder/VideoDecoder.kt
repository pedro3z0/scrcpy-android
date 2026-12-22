package app.p3dr0.scrcpyclient.decoder

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import app.p3dr0.scrcpyclient.data.model.VideoCodec
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import app.p3dr0.scrcpyclient.util.DebugLog

/**
 * MediaCodec-based video decoder for H.264/H.265/AV1 streams.
 * Decodes video packets and renders them to a Surface.
 *
 * Uses a dual-queue pattern to avoid losing input buffer indices:
 * - [availableIndices] stores buffer indices from [MediaCodec.Callback.onInputBufferAvailable]
 * - [packetQueue] stores incoming packets from [decode]
 * - [drainQueue] matches them on the handler thread
 */
class VideoDecoder(
    private val codec: VideoCodec,
    initialSurface: Surface,
    private val avSyncManager: AvSyncManager? = null,
    private val onResetRequested: (() -> Unit)? = null
) {
    private var activeSurface: Surface? = initialSurface

    fun setSurface(newSurface: Surface?) = synchronized(this) {
        activeSurface = newSurface
        val codec = mediaCodec
        if (codec != null && newSurface != null) {
            try {
                codec.setOutputSurface(newSurface)
                DebugLog.i(TAG, "Video decoder output surface updated")
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to update decoder output surface", e)
            }
        }
    }

    companion object {
        private const val TAG = "VideoDecoder"
    }
    
    private var mediaCodec: MediaCodec? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    
    private val isRunning = AtomicBoolean(false)
    private val packetQueue = LinkedBlockingQueue<VideoPacket>()
    private val availableIndices = LinkedBlockingQueue<Int>()
    private val _sizeChanges = Channel<Pair<Int, Int>>(Channel.CONFLATED)
    private val _videoLatency = Channel<Long>(Channel.CONFLATED)
    private val _errors = Channel<String>(Channel.BUFFERED)
    
    // Track reception time by PTS
    private val ptsToReceptionTime = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    
    /**
     * Flow of video size changes (width, height).
     */
    val sizeChanges: Flow<Pair<Int, Int>> = _sizeChanges.receiveAsFlow()
    /** Flow of video end-to-end latency measurements in milliseconds. */
    val videoLatency: Flow<Long> = _videoLatency.receiveAsFlow()
    /** Flow of fatal error messages. */
    val errors: Flow<String> = _errors.receiveAsFlow()
    
    /**
     * Recorder instance for saving video stream.
     */
    private var recorder: app.p3dr0.scrcpyclient.recorder.ScreenRecorder? = null

    private var activeFormat: MediaFormat? = null
    private var waitingForKeyFrame = true
    private var lastLatency: Long = 0L

    fun reset() {
        waitingForKeyFrame = true
        packetQueue.clear()
        availableIndices.clear()
    }
    
    fun setRecorder(recorder: app.p3dr0.scrcpyclient.recorder.ScreenRecorder?) {
        this.recorder = recorder
        if (activeFormat != null && recorder != null && !recorder.isRecording()) {
             DebugLog.d(TAG, "Starting delayed recording")
             recorder.start(activeFormat!!)
        }
    }

    /**
     * Configures the decoder with initial video dimensions.
     * Must be called before decoding.
     */
    fun configure(width: Int, height: Int, fps: Int = 0, csd: ByteBuffer? = null) = synchronized(this) {
        if (isRunning.get() || mediaCodec != null) return@synchronized
        
        val currentSurface = activeSurface
        if (currentSurface == null || !currentSurface.isValid) {
            DebugLog.e(TAG, "Cannot configure decoder: surface is null or invalid")
            return@synchronized
        }

        val format = MediaFormat.createVideoFormat(codec.mimeType, width, height).apply {
            // Generous max input size (2MB for 1080p, up to 8MB for 4K) so that
            // large keyframes are not rejected by the codec.
            val maxInputSize = (width.toLong() * height).coerceIn(2L * 1024 * 1024, 8L * 1024 * 1024).toInt()
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxInputSize)
            
            // Force low-latency hardware decoding
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            }
            // Set highest priority for real-time decoding thread
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            
            csd?.let { 
                it.rewind()
                setByteBuffer("csd-0", it)
            }
        }
        
        activeFormat = format
        DebugLog.d(TAG, "Configuring decoder with format: $format")
        
        handlerThread = HandlerThread("VideoDecoder", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
        handler = Handler(handlerThread!!.looper)
        
        var newCodec: MediaCodec? = null
        try {
            newCodec = findDecoder(codec.mimeType)
            newCodec.setCallback(DecoderCallback(), handler)
            newCodec.configure(format, currentSurface, null, 0)
            newCodec.start()
            mediaCodec = newCodec
            isRunning.set(true)
            DebugLog.d(TAG, "Decoder configured: ${codec.mimeType}, ${width}x${height}")
        } catch (e: Exception) {
            // Do not leak a partially configured codec or the handler thread.
            try { newCodec?.setCallback(null) } catch (_: Exception) {}
            try { newCodec?.stop() } catch (_: Exception) {}
            try { newCodec?.release() } catch (_: Exception) {}
            handlerThread?.quit()
            handlerThread = null
            handler = null
            DebugLog.e(TAG, "Failed to initialize video MediaCodec", e)
            throw e
        }

        // Start recorder if set
        recorder?.start(format)
    }
    
    /**
     * Queues a video packet for decoding.
     * Posts a drain operation to the handler thread to match packets with available input buffers.
     *
     * @param packet The video packet to decode
     */
    fun decode(packet: VideoPacket) {
        if (!isRunning.get()) return
        
        // Overflow protection to prevent infinite queue growth and desync
        if (packetQueue.size > 60) {
            DebugLog.w(TAG, "Video packet queue overflow (${packetQueue.size} packets). Dropping packets and requesting keyframe.")
            packetQueue.clear()
            waitingForKeyFrame = true
            onResetRequested?.invoke()
            return
        }
        
        if (waitingForKeyFrame) {
            if (packet.isKeyFrame) {
                DebugLog.i(TAG, "Keyframe received, starting decoding")
                waitingForKeyFrame = false
            } else if (packet.isConfig) {
                // Allow config packets through while waiting for the first keyframe
                // to ensure the decoder is properly initialized with SPS/PPS.
                DebugLog.d(TAG, "Config packet allowed while waiting for keyframe")
            } else {
                // Skip P-frames until we get an I-frame to prevent datamoshing
                return
            }
        }
        
        if (packet.pts > 0) {
            // Bound the map: frames dropped by the codec never reach
            // onOutputBufferAvailable, so their entries would leak.
            if (ptsToReceptionTime.size > 120) {
                ptsToReceptionTime.clear()
            }
            ptsToReceptionTime[packet.pts] = packet.receptionTime
        }
        packetQueue.offer(packet)
        // Post drain to handler thread for MediaCodec thread-safety
        handler?.post { drainQueue() }
    }
    
    /**
     * Releases the decoder and associated resources.
     */
    fun release() {
        if (!isRunning.getAndSet(false) && mediaCodec == null) return

        // Take ownership of the resources under the lock, but stop/release the
        // codec outside of it: stop() waits for pending callbacks and a
        // callback may be blocked in fillInputBuffer() on this same lock.
        val codec: MediaCodec?
        val thread: HandlerThread?
        synchronized(this) {
            codec = mediaCodec
            mediaCodec = null
            thread = handlerThread
            handlerThread = null
            handler = null
            availableIndices.clear()
            packetQueue.clear()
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

        // Do NOT close _sizeChanges / _errors channels here.
        // They are garbage-collected with the decoder instance, and closing them
        // prematurely causes trySend() to silently fail if the decoder is recreated
        // (e.g. during PiP transitions or reconnection).
        DebugLog.d(TAG, "Decoder released")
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
                // No packet ready â€” put the index back so it isn't lost
                availableIndices.offer(index)
                return
            }
            fillInputBuffer(index, packet)
        }
    }

    /**
     * Fills an input buffer with packet data and submits it to MediaCodec.
     */
    private fun fillInputBuffer(index: Int, packet: VideoPacket) {
        synchronized(this) {
        if (!isRunning.get()) return@synchronized
        val codec = mediaCodec
        if (codec == null) {
            availableIndices.offer(index)
            return@synchronized
        }
        try {
            val inputBuffer = try { codec.getInputBuffer(index) } catch (e: IllegalStateException) { null }
            if (inputBuffer == null) {
                availableIndices.offer(index)
                return@synchronized
            }
            inputBuffer.clear()
            
            val data = packet.data
            data.rewind()
            val inputSize = data.limit()
            if (inputBuffer.remaining() < inputSize) {
                DebugLog.e(TAG, "Input buffer too small (${inputBuffer.remaining()} < $inputSize), dropping packet and requesting keyframe")
                waitingForKeyFrame = true
                onResetRequested?.invoke()
                availableIndices.offer(index)
                return@synchronized
            }
            inputBuffer.put(data)
            
            var flags = 0
            if (packet.isConfig) flags = flags or MediaCodec.BUFFER_FLAG_CODEC_CONFIG
            if (packet.isKeyFrame) flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
            
            try {
                codec.queueInputBuffer(index, 0, inputSize, packet.pts, flags)
            } catch (e: IllegalStateException) {
                DebugLog.e(TAG, "Codec transitioned to invalid state during queueInputBuffer", e)
                isRunning.set(false)
                _errors.trySend("Video codec error: ${e.message}")
                return@synchronized
            }
            
            if (packet.pts % 1000000 < 50000) {
                DebugLog.d(TAG, "Queued input buffer: index=$index, size=$inputSize, pts=${packet.pts}, flags=$flags")
            }

            // Feed recorder if active
            if (recorder?.isRecording() == true && !packet.isConfig) {
                val bufferInfo = MediaCodec.BufferInfo().apply {
                    offset = 0
                    size = data.limit()
                    presentationTimeUs = packet.pts
                    this.flags = flags
                }
                data.rewind()
                recorder?.writeSampleData(data, bufferInfo)
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Error filling input buffer", e)
            // Never lose an input buffer index: give it back for reuse.
            availableIndices.offer(index)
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
                    DebugLog.d(TAG, "Output buffer available: index=$index, size=${info.size}, pts=${info.presentationTimeUs}")
                }
                
                // Use AvSyncManager for precise nanosecond pacing
                var presentationTimeNs: Long = 0L // 0 means render immediately
                var render = true
                
                if (avSyncManager != null && info.size > 0 && info.presentationTimeUs > 0) {
                    val targetNs = avSyncManager.computePresentationTimeNs(info.presentationTimeUs)
                    if (targetNs == -1L) {
                        // Frame is severely backlogged, drop it
                        render = false
                    } else {
                        presentationTimeNs = targetNs
                    }
                }
                
                // Verify surface health before rendering
                val currentSurface = activeSurface
                if (render && (currentSurface == null || !currentSurface.isValid)) {
                    render = false
                }
                
                if (render) {
                    codec.releaseOutputBuffer(index, presentationTimeNs)
                    
                    // Calculate and report latency (smoothed with EMA)
                    if (info.presentationTimeUs > 0) {
                        ptsToReceptionTime.remove(info.presentationTimeUs)?.let { receptionTime ->
                            val rawLatency = System.currentTimeMillis() - receptionTime
                            // Exponential Moving Average (EMA) to smooth out fluctuations
                            // lat = lat * (1 - alpha) + new_val * alpha
                            val alpha = 0.2f
                            lastLatency = (lastLatency * (1 - alpha) + rawLatency * alpha).toLong()
                            _videoLatency.trySend(lastLatency)
                        }
                    }
                } else {
                    codec.releaseOutputBuffer(index, false)
                    ptsToReceptionTime.remove(info.presentationTimeUs)
                }
            } catch (e: Exception) {
                DebugLog.e(TAG, "Error releasing output buffer", e)
            }
        }
        
        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            isRunning.set(false)
            DebugLog.e(TAG, "MediaCodec error", e)
            _errors.trySend("Video decode error: ${e.message}")
        }
        
        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)
            DebugLog.d(TAG, "Output format changed: ${width}x${height}")
            _sizeChanges.trySend(width to height)
        }
    }

    private fun findDecoder(mimeType: String): MediaCodec {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val codecInfos = codecList.codecInfos
        
        val emulator = isEmulator()
        if (emulator) {
            DebugLog.i(TAG, "Emulator detected, searching for non-goldfish software decoder for $mimeType")
            // Prefer software decoders on emulator to avoid goldfish bugs
            val swDecoder = codecInfos.filter { !it.isEncoder }
                .filter { info -> info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) } }
                .firstOrNull { info ->
                    val name = info.name.lowercase()
                    // Avoid goldfish hardware decoders which are known to be buggy
                    !name.contains("goldfish") && 
                    // Prefer standard Android software decoders
                    (name.startsWith("c2.android.") || name.startsWith("omx.google."))
                }
                
            if (swDecoder != null) {
                DebugLog.i(TAG, "Selected software decoder for emulator: ${swDecoder.name}")
                return MediaCodec.createByCodecName(swDecoder.name)
            }
            DebugLog.w(TAG, "No suitable software decoder found for emulator, falling back to default")
        }
        
        // Fallback to default behavior (usually createDecoderByType)
        return MediaCodec.createDecoderByType(mimeType)
    }

    private fun isEmulator(): Boolean {
        return Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
                || Build.MANUFACTURER.contains("Genymotion")
                || Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")
                || Build.PRODUCT.contains("google_sdk")
                || Build.HARDWARE.contains("goldfish")
                || Build.HARDWARE.contains("ranchu")
    }
}


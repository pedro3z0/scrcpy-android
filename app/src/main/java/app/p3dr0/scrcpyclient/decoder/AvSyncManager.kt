package app.p3dr0.scrcpyclient.decoder

import android.media.MediaCodec
import android.os.SystemClock
import app.p3dr0.scrcpyclient.util.DebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages audio-video synchronization using PTS (Presentation Time Stamps).
 * 
 * Ensures audio and video packets are presented at the correct relative times.
 */
class AvSyncManager(
    private val bufferSizeMs: Int = 50
) {
    companion object {
        private const val TAG = "AvSyncManager"
        private const val MAX_DRIFT_MS = 500L // Expanded to 500ms to prevent rubber-banding on normal spikes
        private const val SPEED_ADJUST_THRESHOLD_MS = 50L
    }
    
    // Written from the video codec callback thread and read from the audio
    // thread: keep the values visible across threads.
    @Volatile
    private var videoStartPts: Long = -1L
    @Volatile
    private var audioStartPts: Long = -1L
    @Volatile
    private var systemStartTime: Long = -1L
    @Volatile
    private var _systemStartTimeNs: Long = -1L
    
    private val _videoDelayMs = MutableStateFlow(0L)
    val videoDelayMs: StateFlow<Long> = _videoDelayMs.asStateFlow()
    
    private val _audioDelayMs = MutableStateFlow(0L)
    val audioDelayMs: StateFlow<Long> = _audioDelayMs.asStateFlow()
    
    private val _isInSync = MutableStateFlow(true)
    val isInSync: StateFlow<Boolean> = _isInSync.asStateFlow()
    
    /**
     * Resets the sync manager for a new stream.
     */
    fun reset() {
        videoStartPts = -1L
        audioStartPts = -1L
        systemStartTime = -1L
        _systemStartTimeNs = -1L
        _videoDelayMs.value = 0L
        _audioDelayMs.value = 0L
        _isInSync.value = true
    }
    
    /**
     * Computes the absolute presentation time for a video frame in nanoseconds.
     * Uses SystemClock.elapsedRealtimeNanos().
     * 
     * @param pts Presentation timestamp in microseconds
     * @return Absolute system time in nanoseconds, or -1 if the frame should be dropped.
     */
    fun computePresentationTimeNs(pts: Long): Long {
        if (pts == 0L || pts == MediaCodec.BUFFER_FLAG_CODEC_CONFIG.toLong()) {
            return 0L
        }
        
        val nowNs = java.lang.System.nanoTime()
        val ptsNs = pts * 1000L

        if (_systemStartTimeNs < 0) {
            _systemStartTimeNs = nowNs
            systemStartTime = SystemClock.elapsedRealtime()
            videoStartPts = ptsNs
            return nowNs
        }

        val elapsedPtsNs = ptsNs - videoStartPts
        val targetNs = _systemStartTimeNs + elapsedPtsNs
        val driftMs = (targetNs - nowNs) / 1_000_000L

        // Desync recovery: if we are severely behind, reset the clock offset
        if (driftMs < -100L) {
            DebugLog.w(TAG, "Sync offset resetting due to large drift (${-driftMs}ms)")
            _systemStartTimeNs = nowNs
            videoStartPts = ptsNs
            return nowNs
        }

        // Drop threshold: do not render items immediately that are more than 30ms backlogged.
        if (driftMs < -30L) {
            return -1L
        }

        // Wait ceiling: never block the decoder buffer for more than bufferSizeMs
        val waitLimitMs = bufferSizeMs.toLong()
        if (driftMs > waitLimitMs) {
            return nowNs + (waitLimitMs * 1_000_000L)
        }

        return targetNs
    }

    
    /**
     * Computes synchronization adjustment for audio.
     * 
     * @param pts Audio presentation timestamp in microseconds
     * @return Speed adjustment factor (1.0 = normal, >1.0 = speed up, <1.0 = slow down)
     */
    fun computeAudioSpeedFactor(pts: Long): Float {
        if (pts == 0L || systemStartTime < 0) {
            return 1.0f
        }
        
        if (audioStartPts < 0) {
            audioStartPts = pts
        }
        
        val now = SystemClock.elapsedRealtime()
        
        val elapsedPtsUs = pts - audioStartPts
        val elapsedPtsMs = elapsedPtsUs / 1000
        
        val expectedPresentTimeMs = systemStartTime + elapsedPtsMs
        val driftMs = now - expectedPresentTimeMs
        
        _audioDelayMs.value = -driftMs
        
        // Adjust speed based on drift
        return when {
            driftMs > SPEED_ADJUST_THRESHOLD_MS -> {
                // Audio is behind, speed up slightly
                1.05f
            }
            driftMs < -SPEED_ADJUST_THRESHOLD_MS -> {
                // Audio is ahead, slow down slightly
                0.95f
            }
            else -> 1.0f
        }
    }
    

    
    /**
     * Gets statistics about current sync state.
     */
    fun getSyncStats(): SyncStats {
        return SyncStats(
            videoDelayMs = _videoDelayMs.value,
            audioDelayMs = _audioDelayMs.value,
            isInSync = _isInSync.value,
            elapsedMs = if (systemStartTime >= 0) {
                SystemClock.elapsedRealtime() - systemStartTime
            } else 0L
        )
    }
}

/**
 * Sync statistics for debugging.
 */
data class SyncStats(
    val videoDelayMs: Long,
    val audioDelayMs: Long,
    val isInSync: Boolean,
    val elapsedMs: Long
)


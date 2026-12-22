package app.p3dr0.scrcpyclient.recorder

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import app.p3dr0.scrcpyclient.util.DebugLog
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Records the mirrored video stream to an MP4 file using [MediaMuxer].
 *
 * Thread-safety: [writeSampleData] is called from the IO dispatcher while
 * [stop] can be called from the main thread. A [ReentrantLock] serialises
 * access to the muxer to prevent [IllegalStateException] from concurrent use.
 */
class ScreenRecorder(private val context: Context) {
    companion object {
        private const val TAG = "ScreenRecorder"
    }

    private val lock = ReentrantLock()
    private var muxer: MediaMuxer? = null
    private var videoTrackIndex = -1
    private var isStarted = false
    private var isPendingStart = false
    private var startTimeUs: Long = -1

    fun start(videoFormat: MediaFormat): String? = lock.withLock {
        if (isStarted) return null
        
        isPendingStart = true
        
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "scrcpy_$timestamp.mp4"
        
        var moviesDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
        var scrcpyDir = File(moviesDir, "Scrcpy")
        if (!scrcpyDir.exists() && !scrcpyDir.mkdirs()) {
            scrcpyDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: context.filesDir
        }
        val file = File(scrcpyDir, filename)

        try {
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            videoTrackIndex = muxer!!.addTrack(videoFormat)
            if (videoTrackIndex < 0) {
                throw IllegalStateException("Failed to add video track to muxer")
            }
            startTimeUs = -1
            muxer!!.start()
            isStarted = true
            DebugLog.d(TAG, "Muxer started to ${file.absolutePath}, waiting for keyframe...")
            return file.absolutePath
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to start recorder", e)
            stopLocked()
            return null
        }
    }

    fun writeSampleData(byteBuffer: ByteBuffer, bufferInfo: MediaCodec.BufferInfo) {
        lock.withLock {
            if (!isStarted || videoTrackIndex < 0) return

            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
            
            // If we are pending start, wait for the first keyframe
            if (isPendingStart) {
                if (isKeyFrame) {
                    isPendingStart = false
                    DebugLog.d(TAG, "First keyframe received, recording started effectively.")
                } else {
                    // Skip packets until we find a keyframe
                    return
                }
            }

            // Rebase PTS to the first recorded frame: the muxer requires
            // monotonic timestamps and the encoder clock may restart (e.g. on
            // rotation or reconnect).
            if (startTimeUs < 0) {
                startTimeUs = bufferInfo.presentationTimeUs
            }
            val sampleInfo = MediaCodec.BufferInfo().apply {
                offset = bufferInfo.offset
                size = bufferInfo.size
                flags = bufferInfo.flags
                presentationTimeUs = (bufferInfo.presentationTimeUs - startTimeUs).coerceAtLeast(0)
            }
            muxer?.writeSampleData(videoTrackIndex, byteBuffer, sampleInfo)
        }
    }

    fun stop() {
        lock.withLock { stopLocked() }
    }

    /** Must be called while holding [lock]. */
    private fun stopLocked() {
        try {
            if (isStarted) {
                muxer?.stop()
            }
            muxer?.release()
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to stop recorder", e)
        } finally {
            isStarted = false
            isPendingStart = false
            muxer = null
            videoTrackIndex = -1
            startTimeUs = -1
        }
    }

    fun isRecording(): Boolean = lock.withLock { isStarted }
}


package app.p3dr0.scrcpyclient.util

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Log severity levels matching android.util.Log priorities.
 */
enum class LogLevel(val label: String, val priority: Int) {
    DEBUG("D", Log.DEBUG),
    INFO("I", Log.INFO),
    WARN("W", Log.WARN),
    ERROR("E", Log.ERROR)
}

/**
 * Single structured log entry with timestamp, level, tag, message, and optional throwable.
 */
data class LogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String,
    val throwable: Throwable? = null
) {
    /** Formatted timestamp for display: HH:mm:ss.SSS */
    val formattedTime: String
        get() = TIME_FORMAT.format(Date(timestamp))

    /** Full display string including throwable stack trace if present. */
    val displayText: String
        get() = buildString {
            append("[$formattedTime] ${level.label}/$tag: $message")
            throwable?.let {
                append("\n  ${it::class.simpleName}: ${it.message}")
                it.cause?.let { cause ->
                    append("\n  Caused by: ${cause::class.simpleName}: ${cause.message}")
                }
            }
        }

    companion object {
        private val TIME_FORMAT = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
}

/**
 * Ring-buffer debug logger that captures recent log entries for on-device display.
 *
 * All entries are forwarded to [android.util.Log] and simultaneously stored in an
 * in-memory ring buffer (capped at [MAX_ENTRIES]). The buffer is exposed as a
 * [StateFlow] for live observation in Compose UI.
 *
 * Thread-safe via [ConcurrentLinkedDeque] and atomic StateFlow updates.
 */
object DebugLog {

    private const val MAX_ENTRIES = 500

    private val buffer = ConcurrentLinkedDeque<LogEntry>()
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())

    /** Live observable list of log entries, most recent last. */
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    /** Log at DEBUG level. */
    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)

    /** Log at INFO level. */
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)

    /** Log at WARN level. */
    fun w(tag: String, message: String, throwable: Throwable? = null) =
        log(LogLevel.WARN, tag, message, throwable)

    /** Log at ERROR level. */
    fun e(tag: String, message: String, throwable: Throwable? = null) =
        log(LogLevel.ERROR, tag, message, throwable)

    /** Clear all buffered entries. */
    fun clear() {
        buffer.clear()
        _entries.value = emptyList()
    }

    /** Export all entries as a single string for clipboard / sharing. */
    fun exportAll(): String = buffer.joinToString("\n") { it.displayText }

    private fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        // Forward to Android system log
        when (level) {
            LogLevel.DEBUG -> if (throwable != null) Log.d(tag, message, throwable) else Log.d(tag, message)
            LogLevel.INFO -> if (throwable != null) Log.i(tag, message, throwable) else Log.i(tag, message)
            LogLevel.WARN -> if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
            LogLevel.ERROR -> if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        }

        // Store in ring buffer
        val entry = LogEntry(level = level, tag = tag, message = message, throwable = throwable)
        buffer.addLast(entry)
        while (buffer.size > MAX_ENTRIES) {
            buffer.pollFirst()
        }
        _entries.value = buffer.toList()
    }
}


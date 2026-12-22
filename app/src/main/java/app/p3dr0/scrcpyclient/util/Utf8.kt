package app.p3dr0.scrcpyclient.util

import java.nio.charset.StandardCharsets

/**
 * Truncates this string so that its UTF-8 encoding fits in [maxBytes],
 * without splitting a multi-byte code point.
 */
fun String.truncateUtf8(maxBytes: Int): String {
    if (maxBytes <= 0) return ""
    val bytes = toByteArray(StandardCharsets.UTF_8)
    if (bytes.size <= maxBytes) return this

    // Walk back to a code point boundary: continuation bytes start with 10xxxxxx.
    var end = maxBytes
    while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) {
        end--
    }
    return String(bytes, 0, end, StandardCharsets.UTF_8)
}

/**
 * Splits this string into consecutive chunks whose UTF-8 encoding is at most
 * [maxBytes] each. Chunks never split a code point.
 */
fun String.chunkByUtf8Bytes(maxBytes: Int): List<String> {
    if (isEmpty() || maxBytes <= 0) return emptyList()

    val chunks = mutableListOf<String>()
    var remaining = this
    while (remaining.isNotEmpty()) {
        val chunk = remaining.truncateUtf8(maxBytes)
        if (chunk.isEmpty()) break // maxBytes too small to make progress
        chunks.add(chunk)
        remaining = remaining.substring(chunk.length)
    }
    return chunks
}

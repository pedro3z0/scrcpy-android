package app.p3dr0.scrcpyclient.util

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extension functions for working with byte buffers and streams.
 */

/**
 * Reads exactly [length] bytes from the input stream into a new byte array.
 * @throws java.io.EOFException if end of stream is reached before reading all bytes.
 */
fun InputStream.readFully(length: Int): ByteArray {
    val buffer = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val read = read(buffer, offset, length - offset)
        if (read == -1) {
            throw java.io.EOFException("Unexpected end of stream after $offset bytes (expected $length)")
        }
        offset += read
    }
    return buffer
}

/**
 * Reads exactly [length] bytes from the input stream into the provided buffer.
 * @throws java.io.EOFException if end of stream is reached before reading all bytes.
 */
fun InputStream.readFully(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size - offset) {
    var bytesRead = 0
    while (bytesRead < length) {
        val read = read(buffer, offset + bytesRead, length - bytesRead)
        if (read == -1) {
            throw java.io.EOFException("Unexpected end of stream after $bytesRead bytes (expected $length)")
        }
        bytesRead += read
    }
}

/**
 * Writes all bytes from the ByteBuffer to the output stream.
 */
fun OutputStream.writeFully(buffer: ByteBuffer) {
    if (buffer.hasArray()) {
        write(buffer.array(), buffer.arrayOffset() + buffer.position(), buffer.remaining())
        buffer.position(buffer.limit())
    } else {
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        write(bytes)
    }
}

/**
 * Creates a ByteBuffer with big-endian byte order (network byte order).
 */
fun allocateBigEndian(capacity: Int): ByteBuffer =
    ByteBuffer.allocate(capacity).order(ByteOrder.BIG_ENDIAN)

/**
 * Reads an unsigned 32-bit integer from the buffer.
 */
fun ByteBuffer.getUInt(): Long = getInt().toLong() and 0xFFFFFFFFL

/**
 * Reads an unsigned 16-bit integer from the buffer.
 */
fun ByteBuffer.getUShort(): Int = getShort().toInt() and 0xFFFF

/**
 * Writes an unsigned 32-bit integer to the buffer.
 */
fun ByteBuffer.putUInt(value: Long): ByteBuffer = putInt(value.toInt())

/**
 * Writes an unsigned 16-bit integer to the buffer.
 */
fun ByteBuffer.putUShort(value: Int): ByteBuffer = putShort(value.toShort())


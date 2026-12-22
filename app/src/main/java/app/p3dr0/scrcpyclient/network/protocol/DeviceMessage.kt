package app.p3dr0.scrcpyclient.network.protocol

import app.p3dr0.scrcpyclient.util.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Device message types matching scrcpy protocol.
 * These are sent from server to client.
 */
object DeviceMessageType {
    const val CLIPBOARD = 0
    const val ACK_CLIPBOARD = 1
    const val UHID_OUTPUT = 2
}

/**
 * Sealed class hierarchy for all device messages.
 * These are messages sent from the device to the client.
 */
sealed class DeviceMessage {
    
    /**
     * Clipboard content from the device.
     */
    data class Clipboard(val text: String) : DeviceMessage()
    
    /**
     * Acknowledgment for a clipboard set operation.
     */
    data class AckClipboard(val sequence: Long) : DeviceMessage()
    
    /**
     * UHID output data from the device.
     */
    data class UhidOutput(
        val id: Int,
        val data: ByteArray
    ) : DeviceMessage() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is UhidOutput) return false
            return id == other.id && data.contentEquals(other.data)
        }
        
        override fun hashCode(): Int = 31 * id + data.contentHashCode()
    }
    
    companion object {
        /**
         * Deserializes a device message from bytes.
         * 
         * @param data The raw bytes to parse
         * @return The parsed DeviceMessage, or null if not enough data
         * @throws IllegalArgumentException if the message type is unknown
         */
        fun deserialize(data: ByteArray): Pair<DeviceMessage, Int>? =
            deserialize(data, 0, data.size)

        /**
         * Deserializes a device message from a slice of [data].
         *
         * @param data Buffer containing the message
         * @param offset Index of the first message byte
         * @param length Number of available bytes
         * @return The parsed DeviceMessage and its size, or null if more data is needed
         * @throws IllegalArgumentException if the message type or a length field is invalid
         */
        fun deserialize(data: ByteArray, offset: Int, length: Int): Pair<DeviceMessage, Int>? {
            if (length <= 0) return null

            val buffer = ByteBuffer.wrap(data, offset, length).order(ByteOrder.BIG_ENDIAN)
            val type = buffer.get().toInt() and 0xFF

            return when (type) {
                DeviceMessageType.CLIPBOARD -> parseClipboard(buffer)
                DeviceMessageType.ACK_CLIPBOARD -> parseAckClipboard(buffer)
                DeviceMessageType.UHID_OUTPUT -> parseUhidOutput(buffer)
                else -> throw IllegalArgumentException("Unknown device message type: $type")
            }
        }
        
        private fun parseClipboard(buffer: ByteBuffer): Pair<Clipboard, Int>? {
            if (buffer.remaining() < 4) return null

            val textLength = buffer.int
            if (textLength < 0 || textLength > Constants.DEVICE_MSG_MAX_SIZE) {
                throw IllegalArgumentException("Invalid clipboard text length: $textLength")
            }
            if (buffer.remaining() < textLength) return null
            
            val textBytes = ByteArray(textLength)
            buffer.get(textBytes)
            val text = String(textBytes, StandardCharsets.UTF_8)
            
            return Clipboard(text) to (1 + 4 + textLength)
        }
        
        private fun parseAckClipboard(buffer: ByteBuffer): Pair<AckClipboard, Int>? {
            if (buffer.remaining() < 8) return null
            
            val sequence = buffer.long
            return AckClipboard(sequence) to (1 + 8)
        }
        
        private fun parseUhidOutput(buffer: ByteBuffer): Pair<UhidOutput, Int>? {
            if (buffer.remaining() < 4) return null
            
            val id = buffer.short.toInt() and 0xFFFF
            val dataSize = buffer.short.toInt() and 0xFFFF
            
            if (buffer.remaining() < dataSize) return null
            
            val outputData = ByteArray(dataSize)
            buffer.get(outputData)
            
            return UhidOutput(id, outputData) to (1 + 4 + dataSize)
        }
    }
}


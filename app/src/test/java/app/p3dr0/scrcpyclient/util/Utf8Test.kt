package app.p3dr0.scrcpyclient.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Utf8Test {

    @Test
    fun `truncate keeps strings that fit`() {
        assertEquals("abc", "abc".truncateUtf8(10))
        assertEquals("", "".truncateUtf8(10))
        assertEquals("", "abc".truncateUtf8(0))
    }

    @Test
    fun `truncate never splits a multi-byte code point`() {
        // a=1 byte, é=2, €=3, emoji=4
        val text = "aé€\uD83D\uDE00"

        assertEquals("aé", text.truncateUtf8(4)) // 1 + 2, the next char needs 3
        assertEquals("a", "aé".truncateUtf8(2))  // only 1 byte left for é
        assertEquals("", "é".truncateUtf8(1))
        assertEquals("aé€", text.truncateUtf8(6))
    }

    @Test
    fun `chunk by utf8 bytes reassembles the original`() {
        val text = "aé€\uD83D\uDE00"
        val chunks = text.chunkByUtf8Bytes(4)

        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.toByteArray(Charsets.UTF_8).size <= 4 })
    }

    @Test
    fun `chunk returns empty list for empty input`() {
        assertTrue("".chunkByUtf8Bytes(10).isEmpty())
    }
}

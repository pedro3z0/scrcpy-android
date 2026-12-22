package app.p3dr0.scrcpyclient.util

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppJsonTest {

    @Serializable
    private data class Sample(val count: Int = 1, val label: String = "default")

    @Test
    fun `unknown keys are ignored`() {
        val decoded = AppJson.decodeFromString<Sample>(
            """{"count": 3, "label": "x", "futureField": true}"""
        )
        assertEquals(Sample(count = 3, label = "x"), decoded)
    }

    @Test
    fun `defaults are encoded`() {
        val encoded = AppJson.encodeToString(Sample())
        assertTrue(encoded.contains("\"count\""))
        assertTrue(encoded.contains("\"label\""))
    }

    @Test
    fun `round trip keeps values`() {
        val value = Sample(count = 7, label = "round")
        assertEquals(value, AppJson.decodeFromString<Sample>(AppJson.encodeToString(value)))
    }
}

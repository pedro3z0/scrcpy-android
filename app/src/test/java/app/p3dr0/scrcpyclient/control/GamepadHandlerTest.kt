package app.p3dr0.scrcpyclient.control

import android.view.KeyEvent
import android.view.MotionEvent
import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Before

class GamepadHandlerTest {

    private lateinit var handler: GamepadHandler

    @Before
    fun setup() {
        handler = GamepadHandler()
    }

    /** Collects every batch emitted by the handler while the test runs. */
    private fun kotlinx.coroutines.test.TestScope.collectMessages(): List<List<ControlMessage>> {
        val messages = mutableListOf<List<ControlMessage>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            handler.controlMessages.collect { messages.add(it) }
        }
        return messages
    }

    @Test
    fun `test first interaction creates uhid device`() = runTest {
        val messages = collectMessages()

        val event = mockk<KeyEvent>()
        every { event.source } returns android.view.InputDevice.SOURCE_GAMEPAD
        every { event.keyCode } returns KeyEvent.KEYCODE_BUTTON_A
        every { event.action } returns KeyEvent.ACTION_DOWN

        handler.onKeyEvent(event)

        val createMsg = messages.flatten().filterIsInstance<ControlMessage.UhidCreate>().first()
        assertEquals(1, createMsg.id)
        assertEquals(0x045E, createMsg.vendorId) // Microsoft
        assertEquals(0x028E, createMsg.productId) // Xbox 360
    }

    @Test
    fun `test button press emits uhid input`() = runTest {
        val messages = collectMessages()

        // First event to create UHID
        val downEvent = mockk<KeyEvent>()
        every { downEvent.source } returns android.view.InputDevice.SOURCE_GAMEPAD
        every { downEvent.keyCode } returns KeyEvent.KEYCODE_BUTTON_A
        every { downEvent.action } returns KeyEvent.ACTION_DOWN
        
        handler.onKeyEvent(downEvent)
        
        val inputMsg = messages.flatten().filterIsInstance<ControlMessage.UhidInput>().first()
        
        assertEquals(1, inputMsg.id)
        // Button A is bit 0 in reports[7]
        assertEquals(0x01.toByte(), inputMsg.data[7])
    }

    @Test
    fun `test stick motion emits uhid input`() = runTest {
        val messages = collectMessages()

        val motionEvent = mockk<MotionEvent>()
        every { motionEvent.source } returns android.view.InputDevice.SOURCE_JOYSTICK
        every { motionEvent.getAxisValue(any()) } returns 0.0f
        every { motionEvent.getAxisValue(MotionEvent.AXIS_X) } returns 1.0f
        every { motionEvent.getAxisValue(MotionEvent.AXIS_Y) } returns -1.0f

        handler.onGenericMotionEvent(motionEvent)
        
        val inputMsg = messages.flatten().filterIsInstance<ControlMessage.UhidInput>().first()
        
        assertEquals(0xFF.toByte(), inputMsg.data[0]) // Left X 1.0f -> 255
        assertEquals(0x00.toByte(), inputMsg.data[1]) // Left Y -1.0f -> 0
    }

    @Test
    fun `test virtual button mapping`() = runTest {
        val messages = collectMessages()

        handler.onVirtualButton(GamepadButton.X, isDown = true)
        
        val inputMsg = messages.flatten().filterIsInstance<ControlMessage.UhidInput>().first()
        
        // Button X = 1 shl 3 = 0x08
        assertEquals(0x08.toByte(), inputMsg.data[7])
    }
}

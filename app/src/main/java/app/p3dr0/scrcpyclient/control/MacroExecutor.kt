package app.p3dr0.scrcpyclient.control

import app.p3dr0.scrcpyclient.data.model.Macro
import app.p3dr0.scrcpyclient.data.model.MacroAction
import app.p3dr0.scrcpyclient.data.model.Position
import app.p3dr0.scrcpyclient.network.protocol.ControlMessage
import app.p3dr0.scrcpyclient.util.DebugLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Executes macros (sequences of actions) on the remote device.
 * Handles resolution scaling to ensure consistent results across different devices.
 */
@Singleton
class MacroExecutor @Inject constructor(
    private val controlManager: ControlManager
) {
    companion object {
        private const val TAG = "MacroExecutor"
    }

    /**
     * Executes a macro.
     * @param macro The macro to execute.
     * @param remoteDimensions Flow containing current device dimensions for scaling.
     */
    suspend fun execute(
        macro: Macro,
        remoteDimensions: StateFlow<app.p3dr0.scrcpyclient.decoder.ScreenDimensions>
    ) {
        DebugLog.i(TAG, "Starting macro execution: ${macro.name}")
        
        for (action in macro.actions) {
            val dims = remoteDimensions.value
            when (action) {
                is MacroAction.Tap -> {
                    val rx = (action.x * dims.width).toInt().coerceIn(0, dims.width - 1)
                    val ry = (action.y * dims.height).toInt().coerceIn(0, dims.height - 1)
                    val pos = Position(rx, ry, dims.width, dims.height)
                    
                    // Send Down
                    controlManager.send(ControlMessage.InjectTouchEvent(
                        action = 0, // AMOTION_EVENT_ACTION_DOWN
                        pointerId = -1L,
                        position = pos,
                        pressure = 1.0f,
                        actionButton = 0,
                        buttons = 0
                    ))
                    
                    delay(50) // Small delay to register tap
                    
                    // Send Up
                    controlManager.send(ControlMessage.InjectTouchEvent(
                        action = 1, // AMOTION_EVENT_ACTION_UP
                        pointerId = -1L,
                        position = pos,
                        pressure = 0.0f,
                        actionButton = 0,
                        buttons = 0
                    ))
                }
                
                is MacroAction.Swipe -> {
                    val x1 = (action.x1 * dims.width).toInt().coerceIn(0, dims.width - 1)
                    val y1 = (action.y1 * dims.height).toInt().coerceIn(0, dims.height - 1)
                    val x2 = (action.x2 * dims.width).toInt().coerceIn(0, dims.width - 1)
                    val y2 = (action.y2 * dims.height).toInt().coerceIn(0, dims.height - 1)
                    
                    val steps = (action.durationMs / 16).coerceAtLeast(1).toInt()
                    
                    // Down
                    controlManager.send(ControlMessage.InjectTouchEvent(
                        action = 0,
                        pointerId = -1L,
                        position = Position(x1, y1, dims.width, dims.height),
                        pressure = 1.0f,
                        actionButton = 0,
                        buttons = 0
                    ))
                    
                    // Move
                    for (i in 1..steps) {
                        val progress = i.toFloat() / steps
                        val curX = (x1 + (x2 - x1) * progress).toInt()
                        val curY = (y1 + (y2 - y1) * progress).toInt()
                        
                        controlManager.send(ControlMessage.InjectTouchEvent(
                            action = 2, // AMOTION_EVENT_ACTION_MOVE
                            pointerId = -1L,
                            position = Position(curX, curY, dims.width, dims.height),
                            pressure = 1.0f,
                            actionButton = 0,
                            buttons = 0
                        ))
                        delay(16)
                    }
                    
                    // Up
                    controlManager.send(ControlMessage.InjectTouchEvent(
                        action = 1,
                        pointerId = -1L,
                        position = Position(x2, y2, dims.width, dims.height),
                        pressure = 0.0f,
                        actionButton = 0,
                        buttons = 0
                    ))
                }
                
                is MacroAction.Wait -> {
                    delay(action.ms)
                }
                
                is MacroAction.Key -> {
                    controlManager.injectKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, action.keycode))
                    delay(50)
                    controlManager.injectKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, action.keycode))
                }
                
                is MacroAction.Text -> {
                    controlManager.injectText(action.content)
                }
                
                is MacroAction.Scroll -> {
                    val rx = (action.x * dims.width).toInt().coerceIn(0, dims.width - 1)
                    val ry = (action.y * dims.height).toInt().coerceIn(0, dims.height - 1)
                    controlManager.send(ControlMessage.InjectScrollEvent(
                        position = app.p3dr0.scrcpyclient.data.model.Position(rx, ry, dims.width, dims.height),
                        hScroll = action.hScroll,
                        vScroll = action.vScroll,
                        buttons = 0
                    ))
                }
                
                is MacroAction.Hid -> {
                    val bytes = hexToBytes(action.data)
                    controlManager.send(ControlMessage.UhidInput(action.id, bytes))
                }
                
                is MacroAction.System -> {
                    when (action.type.uppercase()) {
                        "NOTIFICATION" -> controlManager.expandNotifications()
                        "QUICK_SETTINGS" -> controlManager.expandSettings()
                        "COLLAPSE" -> controlManager.collapsePanels()
                        "HOME" -> controlManager.pressHome()
                        "BACK" -> controlManager.pressBack()
                        "RECENTS" -> controlManager.pressRecents()
                        "ROTATE" -> controlManager.send(ControlMessage.RotateDevice)
                    }
                }
                
                is MacroAction.LaunchApp -> {
                    controlManager.send(ControlMessage.StartApp(action.packageName))
                }
                
                is MacroAction.Paste -> {
                    controlManager.setClipboard(action.content, paste = true)
                }
            }
        }
        
        DebugLog.i(TAG, "Macro execution finished: ${macro.name}")
    }

    private fun hexToBytes(hex: String): ByteArray {
        val result = ByteArray(hex.length / 2)
        for (i in result.indices) {
            result[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return result
    }
}


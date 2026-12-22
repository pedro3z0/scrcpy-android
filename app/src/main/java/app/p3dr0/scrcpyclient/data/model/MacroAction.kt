package app.p3dr0.scrcpyclient.data.model

import kotlinx.serialization.Serializable

/**
 * Represents a single action within an automated script (Macro).
 * All coordinates used in actions are normalized (0.0 to 1.0) to maintain 
 * resolution independence.
 */
@Serializable
sealed class MacroAction {
    /** 
     * Injects a tap at the specified normalized coordinates.
     * @param x Normalized X coordinate (0.0 to 1.0)
     * @param y Normalized Y coordinate (0.0 to 1.0)
     */
    @Serializable
    data class Tap(val x: Float, val y: Float) : MacroAction()
    
    /**
     * Performs a swipe gesture between two normalized points.
     * @param x1 Starting normalized X
     * @param y1 Starting normalized Y
     * @param x2 Ending normalized X
     * @param y2 Ending normalized Y
     * @param durationMs Duration of the swipe in milliseconds
     */
    @Serializable
    data class Swipe(
        val x1: Float, 
        val y1: Float, 
        val x2: Float, 
        val y2: Float, 
        val durationMs: Long
    ) : MacroAction()
    
    /**
     * Pauses the script execution for a specified duration.
     * @param ms Wait duration in milliseconds
     */
    @Serializable
    data class Wait(val ms: Long) : MacroAction()
    
    /**
     * Injects a specific Android key event.
     * @param keycode The Android KeyEvent constant (e.g., KeyEvent.KEYCODE_BACK)
     */
    @Serializable
    data class Key(val keycode: Int) : MacroAction()
    
    /**
     * Rapidly injects a string of text into an active input field.
     * @param content The text to inject
     */
    @Serializable
    data class Text(val content: String) : MacroAction()
    
    /**
     * Injects a scroll event at a specific normalized position.
     * @param x Normalized X
     * @param y Normalized Y
     * @param hScroll Horizontal scroll delta (normalized -1.0 to 1.0)
     * @param vScroll Vertical scroll delta (normalized -1.0 to 1.0)
     */
    @Serializable
    data class Scroll(
        val x: Float,
        val y: Float,
        val hScroll: Float,
        val vScroll: Float
    ) : MacroAction()
    
    /**
     * Injects a raw HID report from a UHID device.
     * @param id The UHID device ID (0 for Keyboard, 1 for Mouse, 2 for Gamepad)
     * @param data Hex string representing the raw HID report
     */
    @Serializable
    data class Hid(val id: Int, val data: String) : MacroAction()
    
    /**
     * Performs a system-level control action.
     * @param type Action type (NOTIFICATION, QUICK_SETTINGS, COLLAPSE, HOME, BACK, RECENTS)
     */
    @Serializable
    data class System(val type: String) : MacroAction()
    
    /**
     * Launches an application by its package name.
     * @param packageName The Android package name (e.g., "com.android.settings")
     */
    @Serializable
    data class LaunchApp(val packageName: String) : MacroAction()

    /**
     * Pastes the specified text into the active field.
     * @param content The text to paste
     */
    @Serializable
    data class Paste(val content: String) : MacroAction()
}

/**
 * A named sequence of [MacroAction]s.
 * @property name Descriptive name for the script
 * @property actions List of actions to execute in sequence
 */
@Serializable
data class Macro(
    val name: String,
    val actions: List<MacroAction>
)


package app.p3dr0.scrcpyclient.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.sp
import app.p3dr0.scrcpyclient.control.GamepadButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.*

/**
 * Overlay component with Material 3 aesthetic and dual analog sticks.
 */
@Composable
fun VirtualGamepad(
    onLeftStick: (x: Float, y: Float) -> Unit,
    onRightStick: (x: Float, y: Float) -> Unit,
    onButton: (buttonMask: Int, isDown: Boolean) -> Unit,
    onDpad: (x: Float, y: Float) -> Unit,
    layout: app.p3dr0.scrcpyclient.data.model.GamepadLayout = app.p3dr0.scrcpyclient.data.model.GamepadLayout.DEFAULT,
    modifier: Modifier = Modifier

) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val isLandscape = screenWidth > screenHeight
        
        val buttons = if (isLandscape) {
            layout.landscape.ifEmpty { layout.portrait }
        } else {
            layout.portrait.ifEmpty { layout.landscape }
        }
        
        buttons.forEach { (id, props) ->
            if (!props.visible) return@forEach
            
            Box(
                modifier = Modifier
                    .offset {
                        // Offset by center instead of top-left
                        val sizePx = when (id) {
                            "stick_left", "stick_right" -> 150.dp.toPx()
                            else -> 160.dp.toPx()
                        } * props.scale
                        IntOffset(
                            (props.x * screenWidth.toPx() - sizePx / 2).roundToInt(),
                            (props.y * screenHeight.toPx() - sizePx / 2).roundToInt()
                        )
                    }
                   .scale(props.scale)
                    .then(if (props.opacity < 1f) Modifier.alpha(props.opacity) else Modifier)
            ) {
                when (id) {
                    "stick_left" -> MaterialJoystick(label = "L", onMove = onLeftStick, enabled = true)
                    "stick_right" -> MaterialJoystick(label = "R", onMove = onRightStick, enabled = true)
                    "abxy" -> ActionButtons(onButton = onButton, enabled = true)
                    "dpad" -> DPad(onDpad = onDpad, enabled = true)
                }
            }
        }
    }
}

@Composable
fun MaterialJoystick(
    label: String,
    onMove: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val outerRadius = 75.dp
    val innerRadius = 38.dp
    var thumbOffset by remember { mutableStateOf(Offset.Zero) }
    val isMoving = thumbOffset != Offset.Zero
    
    val scale by animateFloatAsState(targetValue = if (isMoving) 1.05f else 1.0f)
    val view = LocalView.current

    Box(
        modifier = modifier
            .size(outerRadius * 2)
            .scale(scale)
            .shadow(if (isMoving) 8.dp else 2.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
            .then(if (enabled) Modifier.pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        val localOffset = offset - Offset(size.width / 2f, size.height / 2f)
                        updateJoystick(localOffset, size.width / 2f, onMove) { thumbOffset = it }
                    },
                    onDragEnd = {
                        thumbOffset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        thumbOffset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val localOffset = change.position - Offset(size.width / 2f, size.height / 2f)
                        updateJoystick(localOffset, size.width / 2f, onMove) { thumbOffset = it }
                    }
                )
            } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        // Guide markings (Crosshair style)
        repeat(4) { i ->
            Box(
                modifier = Modifier
                    .rotate(i * 90f)
                    .size(width = 1.dp, height = outerRadius * 1.8f)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f))
            )
        }

        // Outer Ring Outline
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape)
        )

        // Joystick Thumb
        Surface(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.x.toInt(), thumbOffset.y.toInt()) }
                .size(innerRadius * 2),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.2f)),
            tonalElevation = if (isMoving) 12.dp else 4.dp,
            shadowElevation = if (isMoving) 6.dp else 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun updateJoystick(
    localOffset: Offset,
    maxRadius: Float,
    onMove: (x: Float, y: Float) -> Unit,
    updateThumb: (Offset) -> Unit
) {
    val dist = sqrt(localOffset.x.pow(2) + localOffset.y.pow(2))
    val angle = atan2(localOffset.y, localOffset.x)
    
    val constrainedDist = min(dist, maxRadius)
    val thumbX = constrainedDist * cos(angle)
    val thumbY = constrainedDist * sin(angle)
    
    updateThumb(Offset(thumbX, thumbY))
    
    // Normalize to -1.0 to 1.0
    onMove(thumbX / maxRadius, thumbY / maxRadius)
}

@Composable
fun ActionButtons(
    onButton: (buttonMask: Int, isDown: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = Modifier.size(160.dp),
        contentAlignment = Alignment.Center
    ) {
        // Diamond Layout using Theme colors
        ActionButton(
            label = "Y",
            color = MaterialTheme.colorScheme.tertiary,
            buttonMask = GamepadButton.Y,
            onButton = onButton,
            enabled = enabled,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        ActionButton(
            label = "X",
            color = MaterialTheme.colorScheme.secondary,
            buttonMask = GamepadButton.X,
            onButton = onButton,
            enabled = enabled,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        ActionButton(
            label = "B",
            color = MaterialTheme.colorScheme.error,
            buttonMask = GamepadButton.B,
            onButton = onButton,
            enabled = enabled,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        ActionButton(
            label = "A",
            color = MaterialTheme.colorScheme.primary,
            buttonMask = GamepadButton.A,
            onButton = onButton,
            enabled = enabled,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    color: Color,
    buttonMask: Int,
    onButton: (buttonMask: Int, isDown: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.9f else 1.0f)
    val elevation by animateFloatAsState(targetValue = if (isPressed) 0f else 6f)
    val view = LocalView.current

    Surface(
        modifier = modifier
            .size(56.dp)
            .scale(scale)
            .then(if (enabled) Modifier.pointerInput(buttonMask) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        onButton(buttonMask, true)
                        tryAwaitRelease()
                        isPressed = false
                        onButton(buttonMask, false)
                    }
                )
            } else Modifier),
        shape = CircleShape,
        color = if (isPressed) color.copy(alpha = 0.5f) else color.copy(alpha = 0.2f),
        border = BorderStroke(2.dp, color.copy(alpha = if (isPressed) 0.6f else 0.3f)),
        tonalElevation = elevation.dp,
        shadowElevation = (elevation / 2).dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            val textColor = when (color) {
                MaterialTheme.colorScheme.primary -> MaterialTheme.colorScheme.onPrimary
                MaterialTheme.colorScheme.secondary -> MaterialTheme.colorScheme.onSecondary
                MaterialTheme.colorScheme.tertiary -> MaterialTheme.colorScheme.onTertiary
                MaterialTheme.colorScheme.error -> MaterialTheme.colorScheme.onError
                else -> Color.White
            }
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                color = if (isPressed) textColor else color,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun DPad(
    onDpad: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = Modifier.size(160.dp),
        contentAlignment = Alignment.Center
    ) {
        DPadButton(icon = Icons.Default.KeyboardArrowUp, x = 0f, y = -1f, onDpad = onDpad, enabled = enabled, modifier = Modifier.align(Alignment.TopCenter))
        DPadButton(icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft, x = -1f, y = 0f, onDpad = onDpad, enabled = enabled, modifier = Modifier.align(Alignment.CenterStart))
        DPadButton(icon = Icons.AutoMirrored.Filled.KeyboardArrowRight, x = 1f, y = 0f, onDpad = onDpad, enabled = enabled, modifier = Modifier.align(Alignment.CenterEnd))
        DPadButton(icon = Icons.Default.KeyboardArrowDown, x = 0f, y = 1f, onDpad = onDpad, enabled = enabled, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun DPadButton(
    icon: ImageVector,
    x: Float,
    y: Float,
    onDpad: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var isPressed by remember { mutableStateOf(false) }
    val view = LocalView.current
    
    Surface(
        modifier = modifier
            .size(48.dp)
            .then(if (enabled) Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        onDpad(x, y)
                        tryAwaitRelease()
                        isPressed = false
                        onDpad(0f, 0f)
                    }
                )
            } else Modifier),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isPressed) 0.6f else 0.2f),
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.15f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}



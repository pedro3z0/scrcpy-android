package app.p3dr0.scrcpyclient.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.Macro
import kotlin.math.roundToInt

@Composable
fun FloatingControls(
    onBack: () -> Unit,
    onHome: () -> Unit,
    onRecents: () -> Unit,
    onPower: () -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onRotate: () -> Unit,
    onKeyboardToggle: () -> Unit,
    onRecordingToggle: () -> Unit,
    onGamepadToggle: () -> Unit,
    onMouseCaptureToggle: () -> Unit = {},
    onRunTestMacro: () -> Unit = {},
    isRecording: Boolean = false,
    isRecordingMacro: Boolean = false,
    onMacroRecordToggle: () -> Unit = {},
    savedMacros: List<Macro> = emptyList(),
    onRunMacro: (Macro) -> Unit = {},
    onDeleteMacro: (Macro) -> Unit = {},
    onImportMacros: () -> Unit = {},
    onExportMacros: () -> Unit = {},
    onScreenshot: () -> Unit = {},
    onPullFolder: () -> Unit = {},
    onMacrosOpen: () -> Unit = {},
    isMouseCaptured: Boolean,
    isKeyboardActive: Boolean = false,
    isPinned: Boolean = false,
    onPinToggle: () -> Unit = {},
    onDisconnect: () -> Unit,
    onInteraction: () -> Unit = {},
    enabledControls: Set<String> = emptySet(),
    quickActions: List<String> = listOf("back", "home", "recents"),
    modifier: Modifier = Modifier
) {
    val controlIcons = remember {
        mapOf(
            "back" to Icons.AutoMirrored.Filled.ArrowBack,
            "home" to Icons.Default.Home,
            "recents" to Icons.Default.ViewCarousel,
            "power" to Icons.Default.PowerSettingsNew,
            "volume_up" to Icons.AutoMirrored.Filled.VolumeUp,
            "volume_down" to Icons.AutoMirrored.Filled.VolumeDown,
            "keyboard" to Icons.Default.Keyboard,
            "gamepad" to Icons.Default.VideogameAsset,
            "screenshot" to Icons.Default.AddAPhoto,
            "rotate" to Icons.Default.ScreenRotation,
            "recording" to Icons.Default.Videocam,
            "record_macro" to Icons.Default.FiberManualRecord,
            "test_macro" to Icons.Default.PlayArrow,
            "mouse" to Icons.Default.Mouse,
            "pull_folder" to Icons.Default.FolderZip,
            "disconnect" to Icons.Default.Close
        )
    }

    val controlActions = remember(
        onBack, onHome, onRecents, onPower, onVolumeUp, onVolumeDown, onRotate,
        onKeyboardToggle, onGamepadToggle, onScreenshot, onRecordingToggle,
        onMacroRecordToggle, onRunTestMacro, onMouseCaptureToggle, onPullFolder, onDisconnect
    ) {
        mapOf(
            "back" to onBack,
            "home" to onHome,
            "recents" to onRecents,
            "power" to onPower,
            "volume_up" to onVolumeUp,
            "volume_down" to onVolumeDown,
            "rotate" to onRotate,
            "keyboard" to onKeyboardToggle,
            "gamepad" to onGamepadToggle,
            "screenshot" to onScreenshot,
            "recording" to onRecordingToggle,
            "record_macro" to onMacroRecordToggle,
            "test_macro" to onRunTestMacro,
            "mouse" to onMouseCaptureToggle,
            "pull_folder" to onPullFolder,
            "disconnect" to onDisconnect
        )
    }

    var expanded by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    if (showHelp) {
        HelpDialog(onDismiss = { showHelp = false })
    }

    Box(
        modifier = modifier
            .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .pointerInput(Unit) {
                // Consume all taps/clicks on the control pill area so they don't leak to the video surface
                detectTapGestures { /* No-op, just consume */ }
            }
    ) {
        Surface(
            shape = RoundedCornerShape(percent = 50), // Pill shape
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
            shadowElevation = 8.dp,
            modifier = Modifier.clip(RoundedCornerShape(percent = 50))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.3f), CircleShape)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { onInteraction() },
                                onDrag = { change: PointerInputChange, dragAmount: Offset ->
                                    change.consume()
                                    offset += dragAmount
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = stringResource(R.string.drag_handle),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))

                // Pin Toggle
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
                            CircleShape
                        )
                        .clickable {
                            onPinToggle()
                            onInteraction()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = stringResource(R.string.pin_controls),
                        tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))

                // Expand Toggle
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f), CircleShape)
                        .clickable {
                            expanded = !expanded
                            onInteraction()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                        contentDescription = stringResource(R.string.toggle_menu),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))

                // Core Nav (Always visible if expanding is false, or inline if expanded)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    quickActions.take(3).forEach { id ->
                        if (enabledControls.contains(id)) {
                            val icon = controlIcons[id] ?: Icons.AutoMirrored.Filled.Help
                            val action = controlActions[id] ?: {}
                            val tint = when (id) {
                                "disconnect" -> MaterialTheme.colorScheme.error
                                "recording" -> if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                "keyboard" -> if (isKeyboardActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                "mouse" -> if (isMouseCaptured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            PillButton(
                                icon = if (id == "recording" && isRecording) Icons.Default.Stop else icon,
                                onClick = { action(); onInteraction() },
                                tint = tint,
                                label = controlLabel(id)
                            )
                        }
                    }
                }

                // Expanded Controls
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
                    exit = shrinkHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMedium))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.width(1.dp).height(24.dp).background(Color.Gray.copy(alpha = 0.3f)))
                        Spacer(modifier = Modifier.width(4.dp))

                        // Media / Sys
                        // Show others in expanded view, excluding those already in quick actions
                        val others = enabledControls.filter { it !in quickActions.take(3) }
                        others.forEach { id ->
                            val icon = controlIcons[id] ?: Icons.AutoMirrored.Filled.Help
                            val action = controlActions[id] ?: {}
                            val tint = when (id) {
                                "disconnect" -> MaterialTheme.colorScheme.error
                                "recording" -> if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                "keyboard" -> if (isKeyboardActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                "mouse" -> if (isMouseCaptured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            PillButton(
                                icon = if (id == "recording" && isRecording) Icons.Default.Stop else icon,
                                onClick = { action(); onInteraction() },
                                tint = tint,
                                label = controlLabel(id)
                            )
                        }

                        Box(modifier = Modifier.width(1.dp).height(24.dp).background(Color.Gray.copy(alpha = 0.3f)))
                        Spacer(modifier = Modifier.width(4.dp))
                        PillButton(
                            icon = Icons.Default.Bolt,
                            onClick = { onMacrosOpen(); onInteraction() },
                            tint = MaterialTheme.colorScheme.primary,
                            label = stringResource(R.string.saved_macros)
                        )
                        PillButton(
                            icon = Icons.AutoMirrored.Filled.Help,
                            onClick = { showHelp = true; onInteraction() },
                            label = stringResource(R.string.control_help)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PillButton(
    icon: ImageVector,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    label: String? = null
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Localized accessibility label for a control id. */
@Composable
private fun controlLabel(id: String): String = when (id) {
    "back" -> stringResource(R.string.control_back)
    "home" -> stringResource(R.string.control_home)
    "recents" -> stringResource(R.string.control_recents)
    "power" -> stringResource(R.string.control_power)
    "volume_up" -> stringResource(R.string.control_volume_up)
    "volume_down" -> stringResource(R.string.control_volume_down)
    "rotate" -> stringResource(R.string.control_rotate)
    "keyboard" -> stringResource(R.string.control_keyboard)
    "gamepad" -> stringResource(R.string.control_gamepad)
    "screenshot" -> stringResource(R.string.control_screenshot)
    "recording" -> stringResource(R.string.control_record)
    "record_macro" -> stringResource(R.string.control_record_macro_start)
    "test_macro" -> stringResource(R.string.control_test_macro)
    "mouse" -> stringResource(R.string.control_mouse_capture)
    "pull_folder" -> stringResource(R.string.control_pull_folder)
    "disconnect" -> stringResource(R.string.control_disconnect)
    else -> id
}


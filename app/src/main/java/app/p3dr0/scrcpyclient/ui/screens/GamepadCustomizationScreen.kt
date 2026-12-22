package app.p3dr0.scrcpyclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.ButtonProperties
import app.p3dr0.scrcpyclient.data.model.GamepadLayout
import app.p3dr0.scrcpyclient.ui.components.ActionButtons
import app.p3dr0.scrcpyclient.ui.components.DPad
import app.p3dr0.scrcpyclient.ui.components.MaterialJoystick
import app.p3dr0.scrcpyclient.ui.viewmodel.ConnectionViewModel
import app.p3dr0.scrcpyclient.util.AppJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GamepadCustomizationScreen(
    viewModel: ConnectionViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var currentLayout by remember(settings?.gamepadLayoutJson) {
        val json = settings?.gamepadLayoutJson
        mutableStateOf(if (json != null) AppJson.decodeFromString<GamepadLayout>(json) else GamepadLayout.DEFAULT)
    }

    var isEditingLandscape by remember { mutableStateOf(true) }
    var selectedButton by remember { mutableStateOf<String?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.gamepad_layout_editor)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(if (isEditingLandscape) R.string.landscape else R.string.portrait),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Switch(
                            checked = isEditingLandscape,
                            onCheckedChange = { isEditingLandscape = it },
                            modifier = Modifier.scale(0.7f).padding(horizontal = 4.dp)
                        )
                    }
                    IconButton(onClick = { showResetDialog = true }) {
                        Icon(
                            androidx.compose.material.icons.Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.gamepad_reset_layout)
                        )
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    val json = AppJson.encodeToString(currentLayout)
                    viewModel.updateGamepadLayout(json)
                    onBack()
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.zIndex(10f)
            ) {
                Icon(androidx.compose.material.icons.Icons.Default.Check, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.gamepad_save_layout))
            }
        }
    ) { padding ->
        val buttons = if (isEditingLandscape) currentLayout.landscape else currentLayout.portrait

        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val pulseAlpha by infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // "Phone Surface" background
            Box(
                modifier = Modifier
                    .fillMaxSize(0.95f)
                    .align(Alignment.Center)
                    .aspectRatio(if (isEditingLandscape) 16f / 9f else 9f / 16f)
                    .background(Color(0xFF1A1A1A), shape = RoundedCornerShape(24.dp))
                    .border(
                        2.dp,
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.3f),
                                Color.Black.copy(alpha = 0.3f)
                            )
                        ),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(8.dp) // Bezel width
            ) {
                // Inner Screen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black, shape = RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    // Notch / Punch-hole simulation for realism
                    Box(
                        modifier = Modifier
                            .align(if (isEditingLandscape) Alignment.CenterStart else Alignment.TopCenter)
                            .padding(if (isEditingLandscape) 4.dp else 8.dp)
                            .size(if (isEditingLandscape) 12.dp else 12.dp)
                            .background(Color(0xFF0A0A0A), CircleShape)
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                        val screenWidth = maxWidth
                        val screenHeight = maxHeight

                        buttons.forEach { (id, props) ->
                            val isSelected = selectedButton == id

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
                                    .alpha(props.opacity)
                                    .then(
                                        if (isSelected) Modifier
                                            .shadow(
                                                12.dp,
                                                CircleShape,
                                                spotColor = MaterialTheme.colorScheme.primary
                                            )
                                            .border(
                                                2.dp,
                                                MaterialTheme.colorScheme.primary,
                                                CircleShape
                                            )
                                        else Modifier
                                    )
                                    .pointerInput(id, isEditingLandscape) {
                                        detectDragGestures(
                                            onDragStart = { selectedButton = id },
                                            onDrag = { change, dragAmount ->
                                                change.consume()

                                                val sizePx = when (id) {
                                                    "stick_left", "stick_right" -> 150.dp.toPx()
                                                    else -> 160.dp.toPx()
                                                } * props.scale

                                                // Boundary enforcement: don't let the component edge go off screen
                                                val halfSizeWidth =
                                                    (sizePx / 2) / screenWidth.toPx()
                                                val halfSizeHeight =
                                                    (sizePx / 2) / screenHeight.toPx()

                                                val minX = halfSizeWidth
                                                val maxX = 1f - halfSizeWidth
                                                val minY = halfSizeHeight
                                                val maxY = 1f - halfSizeHeight

                                                val newX =
                                                    (props.x + dragAmount.x / screenWidth.toPx()).coerceIn(
                                                        minX,
                                                        maxX
                                                    )
                                                val newY =
                                                    (props.y + dragAmount.y / screenHeight.toPx()).coerceIn(
                                                        minY,
                                                        maxY
                                                    )

                                                val updatedButtons = buttons.toMutableMap().apply {
                                                    put(id, props.copy(x = newX, y = newY))
                                                }

                                                currentLayout = if (isEditingLandscape) {
                                                    currentLayout.copy(landscape = updatedButtons)
                                                } else {
                                                    currentLayout.copy(portrait = updatedButtons)
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(id) {
                                        detectTapGestures { selectedButton = id }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                // Render actual components (disabled in editor)
                                when (id) {
                                    "stick_left" -> MaterialJoystick(
                                        label = "L",
                                        onMove = { _, _ -> },
                                        enabled = false
                                    )

                                    "stick_right" -> MaterialJoystick(
                                        label = "R",
                                        onMove = { _, _ -> },
                                        enabled = false
                                    )

                                    "abxy" -> ActionButtons(onButton = { _, _ -> }, enabled = false)
                                    "dpad" -> DPad(onDpad = { _, _ -> }, enabled = false)
                                }

                                if (!props.visible) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Color.Black.copy(alpha = 0.5f),
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            androidx.compose.material.icons.Icons.Default.VisibilityOff,
                                            null,
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Properties Overlay
                AnimatedVisibility(
                    visible = selectedButton != null,
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter).zIndex(5f)
                ) {
                    selectedButton?.let { id ->
                        val props = buttons[id]!!
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
                            )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    id.replace("_", " ").uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(12.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Scale",
                                        modifier = Modifier.width(70.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Slider(
                                        value = props.scale,
                                        onValueChange = { s ->
                                            val updated = buttons.toMutableMap()
                                                .apply { put(id, props.copy(scale = s)) }
                                            currentLayout =
                                                if (isEditingLandscape) currentLayout.copy(landscape = updated) else currentLayout.copy(
                                                    portrait = updated
                                                )
                                        },
                                        valueRange = 0.5f..2.0f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Opacity",
                                        modifier = Modifier.width(70.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Slider(
                                        value = props.opacity,
                                        onValueChange = { o ->
                                            val updated = buttons.toMutableMap()
                                                .apply { put(id, props.copy(opacity = o)) }
                                            currentLayout =
                                                if (isEditingLandscape) currentLayout.copy(landscape = updated) else currentLayout.copy(
                                                    portrait = updated
                                                )
                                        },
                                        valueRange = 0.05f..1.0f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "Visible",
                                        modifier = Modifier.width(70.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Switch(
                                        checked = props.visible,
                                        onCheckedChange = { v ->
                                            val updated = buttons.toMutableMap()
                                                .apply { put(id, props.copy(visible = v)) }
                                            currentLayout =
                                                if (isEditingLandscape) currentLayout.copy(landscape = updated) else currentLayout.copy(
                                                    portrait = updated
                                                )
                                        }
                                    )
                                    Spacer(Modifier.weight(1f))
                                    OutlinedButton(onClick = {
                                        val updated = buttons.toMutableMap()
                                            .apply { put(id, props.copy(x = 0.5f, y = 0.5f)) }
                                        currentLayout =
                                            if (isEditingLandscape) currentLayout.copy(landscape = updated) else currentLayout.copy(
                                                portrait = updated
                                            )
                                    }) {
                                        Text("Center")
                                    }
                                    TextButton(onClick = { selectedButton = null }) {
                                        Text("Apply")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(androidx.compose.material.icons.Icons.Default.Refresh, contentDescription = null) },
            title = { Text(stringResource(R.string.gamepad_reset_layout)) },
            text = { Text(stringResource(R.string.gamepad_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    currentLayout = GamepadLayout.DEFAULT
                    showResetDialog = false
                }) {
                    Text(stringResource(R.string.reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}



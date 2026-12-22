package app.p3dr0.scrcpyclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.MotionEvent
import android.view.WindowManager
import android.util.Rational
import android.app.PictureInPictureParams
import android.os.Build
import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.material3.*
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.ConnectionState
import app.p3dr0.scrcpyclient.ui.components.FloatingControls
import app.p3dr0.scrcpyclient.ui.components.VirtualGamepad
import app.p3dr0.scrcpyclient.ui.viewmodel.MirrorViewModel
import app.p3dr0.scrcpyclient.ui.viewmodel.UiEvent
import app.p3dr0.scrcpyclient.MainActivity
import app.p3dr0.scrcpyclient.control.HidHealthStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.ui.geometry.Offset
import kotlinx.serialization.json.Json
import app.p3dr0.scrcpyclient.decoder.ScreenDimensions
import app.p3dr0.scrcpyclient.util.AppJson
import app.p3dr0.scrcpyclient.data.model.GamepadLayout

/**
 * Main mirroring screen with video surface and touch controls.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MirrorScreen(
    host: String,
    port: Int,
    enableAudio: Boolean,
    enableControl: Boolean,
    onDisconnect: () -> Unit,
    viewModel: MirrorViewModel = hiltViewModel()
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val deviceName by viewModel.deviceName.collectAsStateWithLifecycle()
    val dimensions by viewModel.dimensions.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    
    val settings by viewModel.settings.collectAsStateWithLifecycle(initialValue = null)
    val videoFps by viewModel.videoFps.collectAsStateWithLifecycle()
    val videoBitrate by viewModel.videoBitrate.collectAsStateWithLifecycle()
    val isRecordingMacro by viewModel.isRecordingMacro.collectAsStateWithLifecycle()
    val savedMacros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val videoLatency by viewModel.videoLatency.collectAsStateWithLifecycle()
    val inputLatency by viewModel.inputLatency.collectAsStateWithLifecycle()
    val hidHealth by viewModel.hidHealthStatus.collectAsStateWithLifecycle()
    
    val context = LocalContext.current
    val unnamedMacroLabel = stringResource(R.string.macro_unnamed)
    var isInPipMode by remember { mutableStateOf(false) }
    
    // Metrics overlay position state (clamped to the screen bounds)
    var metricsOffset by remember { mutableStateOf(Offset(16f, 16f)) }
    var metricsSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var containerSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    
    run {
        val activity = context as? Activity
        val isPip = activity?.isInPictureInPictureMode == true
        if (isPip && !isInPipMode) {
            viewModel.resetVirtualGamepadInputs()
        }
        isInPipMode = isPip
    }
    
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var showSoftwareKeyboard by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    
    val dndTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val clipData = event.toAndroidDragEvent().clipData
                if (clipData != null) {
                    val uris = mutableListOf<android.net.Uri>()
                    for (i in 0 until clipData.itemCount) {
                        clipData.getItemAt(i).uri?.let { uris.add(it) }
                    }
                    if (uris.isNotEmpty()) {
                        viewModel.onFilesDropped(uris)
                        return true
                    }
                }
                return false
            }
        }
    }
    
    var showVirtualGamepad by remember { mutableStateOf(false) }
    var showPullFolderDialog by remember { mutableStateOf(false) }
    // Remote (target device) path, not the local one.
    var remotePathToPull by remember { mutableStateOf("/sdcard/Download") }
    
    var showMacroSheet by remember { mutableStateOf(false) }
    var showMacroNamingDialog by remember { mutableStateOf(false) }
    var macroSaveName by remember { mutableStateOf("") }
    var onMacroNameEntered by remember { mutableStateOf<((String) -> Unit)?>(null) }
    
    var toastMessage by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    
    // Auto-hide controls
    var showControls by remember { mutableStateOf(true) }
    var isControlsPinned by remember { mutableStateOf(false) }
    var isMouseCaptured by remember { mutableStateOf(false) }
    val interactionId = remember { mutableLongStateOf(0L) }
    
    val compositionView = LocalView.current
    LaunchedEffect(showControls, connectionState, interactionId.longValue, isControlsPinned) {
        if (showControls && !isControlsPinned && connectionState is ConnectionState.Connected) {
            delay(8000) // 8 seconds timeout
            showControls = false
        }
    }
    
    val window = (context as? Activity)?.window
    
    var hasConnected by remember { mutableStateOf(false) }

    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            hasConnected = true
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window!!, compositionView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window!!, compositionView).show(WindowInsetsCompat.Type.systemBars())
            
            // Auto-navigate back only after a session ended. Errors stay on
            // screen so the user can read them and retry.
            if (hasConnected && connectionState is ConnectionState.Disconnected) {
                onDisconnect()
            }
        }
    }

    // UI Event Observation
    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is UiEvent.ShowToast -> {
                    toastMessage = event.message
                }
                is UiEvent.ShowSnackbar -> {
                    uiScope.launch { snackbarHostState.showSnackbar(event.message) }
                }
                is UiEvent.RequestMacroName -> {
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    macroSaveName = "$unnamedMacroLabel $timestamp"
                    onMacroNameEntered = event.onNameEntered
                    showMacroNamingDialog = true
                }
            }
        }
    }

    // Auto-hide toast
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2500)
            toastMessage = null
        }
    }
    
    // Macro Import/Export Launchers
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { outputUri: android.net.Uri? ->
        outputUri?.let { uri ->
            viewModel.exportMacros { json ->
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(json.toByteArray())
                }
            }
        }
    }
    
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { inputUri: android.net.Uri? ->
        inputUri?.let { uri ->
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val json = stream.bufferedReader().readText()
                viewModel.importMacros(json)
            }
        }
    }
    
    val pullFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: android.net.Uri? ->
        treeUri?.let { uri ->
            viewModel.pullRemoteDirectory(remotePathToPull, uri)
        }
    }
    
    LaunchedEffect(host, port) {
        viewModel.connect(
            host = host,
            port = port,
            enableAudio = enableAudio,
            enableControl = enableControl
        )
    }
    
    // Cleanup on dispose
    DisposableEffect(Unit) {
        onDispose {
            MainActivity.isMirroring = false
            viewModel.disconnect()
            
            // Reset PiP params to prevent auto-PiP leak in menus
            val activity = context as? Activity
            try {
                val builder = PictureInPictureParams.Builder()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    builder.setAutoEnterEnabled(false)
                }
                activity?.setPictureInPictureParams(builder.build())
            } catch (_: Exception) {
                // Ignore reset errors
            }
        }
    }

    // Automatically go back on terminal error/handle isMirroring flag
    LaunchedEffect(connectionState) {
        when (connectionState) {
            is ConnectionState.Connected -> MainActivity.isMirroring = true
            is ConnectionState.Error -> {
                MainActivity.isMirroring = false
            }
            is ConnectionState.Disconnected -> MainActivity.isMirroring = false
            else -> {}
        }
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = dndTarget
            )
            .onSizeChanged { containerSize = it }
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { keyEvent: androidx.compose.ui.input.key.KeyEvent ->
                if (!viewModel.onGamepadKeyEvent(keyEvent.nativeKeyEvent)) {
                    viewModel.onKeyEvent(keyEvent.nativeKeyEvent)
                }
                true
            },
        contentAlignment = Alignment.Center
    ) {
        // LAYER 0: Background/Video
        Box(modifier = Modifier.fillMaxSize().zIndex(0f), contentAlignment = Alignment.Center) {
            when (connectionState) {
                is ConnectionState.Connecting -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(R.string.connecting_to, host, port),
                            color = Color.White
                        )
                    }
                }
                
                is ConnectionState.Error -> {
                    val error = (connectionState as ConnectionState.Error).message
                    Column(
                        modifier = Modifier.padding(32.dp).fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.connection_failed),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = onDisconnect,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Text(stringResource(R.string.back))
                            }
                            Button(
                                onClick = {
                                    viewModel.connect(
                                        host = host,
                                        port = port,
                                        enableAudio = enableAudio,
                                        enableControl = enableControl
                                    )
                                }
                            ) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
                
                is ConnectionState.Connected, is ConnectionState.Disconnected, is ConnectionState.Reconnecting -> {
                    // Update PiP aspect ratio
                    LaunchedEffect(dimensions, connectionState) {
                        if (connectionState is ConnectionState.Connected) {
                            val activity = context as? Activity
                            val (width, height) = dimensions
                            if (width > 0 && height > 0) {
                                try {
                                    val rational = Rational(width, height)
                                    val builder = PictureInPictureParams.Builder()
                                        .setAspectRatio(rational)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        builder.setAutoEnterEnabled(true).setSeamlessResizeEnabled(true)
                                    }
                                    activity?.setPictureInPictureParams(builder.build())
                                } catch (_: Exception) {}
                            }
                        }
                    }


                    // Stable refs for factory-time lambdas to avoid re-assigning
                    // listeners on recomposition, which drops mid-gesture events.
                    val currentConnectionState by rememberUpdatedState(connectionState)
                    val currentMouseCaptured by rememberUpdatedState(isMouseCaptured)
                    
                    AndroidView(
                        factory = { context ->
                            SurfaceView(context).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) { viewModel.onSurfaceCreated(holder.surface) }
                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) { viewModel.onSurfaceChanged(w, h) }
                                    override fun surfaceDestroyed(holder: SurfaceHolder) { viewModel.onSurfaceDestroyed() }
                                })
                                
                                setOnGenericMotionListener { _, event ->
                                    interactionId.longValue = System.currentTimeMillis()
                                    if (currentConnectionState is ConnectionState.Connected) {
                                        if (viewModel.onGamepadGenericMotionEvent(event)) {
                                            return@setOnGenericMotionListener true
                                        }
                                        viewModel.onTouchEvent(event, currentMouseCaptured)
                                    } else {
                                        false
                                    }
                                }

                                setOnCapturedPointerListener { _, event ->
                                    interactionId.longValue = System.currentTimeMillis()
                                    if (currentConnectionState is ConnectionState.Connected) {
                                        viewModel.onTouchEvent(event, currentMouseCaptured)
                                        true
                                    } else {
                                        false
                                    }
                                }

                                var downTime = 0L
                                setOnTouchListener { v, event ->
                                    val now = System.currentTimeMillis()
                                    interactionId.longValue = now
                                    
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            downTime = now
                                            showControls = true // Reset hide timer on down
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            // Only toggle controls if it was a quick tap (e.g. < 200ms)
                                            if (now - downTime < 200) {
                                                v.performClick()
                                                showControls = !showControls
                                            }
                                        }
                                    }

                                    if (currentConnectionState is ConnectionState.Connected) {
                                        viewModel.onTouchEvent(event, currentMouseCaptured)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .aspectRatio(if (dimensions.height > 0) dimensions.width.toFloat() / dimensions.height.toFloat() else 1f)
                    )

                    // Keyboard input
                    if (showSoftwareKeyboard) {
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { newValue ->
                                if (newValue.text.length > textFieldValue.text.length) {
                                    viewModel.onTextInput(newValue.text.substring(textFieldValue.text.length))
                                }
                                textFieldValue = newValue
                            },
                            modifier = Modifier.size(1.dp).focusRequester(focusRequester),
                            decorationBox = { }
                        )
                        LaunchedEffect(Unit) {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    }
                }
            }
        }

        // Reconnecting overlay (Behind controls, but on top of video)
        AnimatedVisibility(
            visible = connectionState is ConnectionState.Reconnecting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize().zIndex(2.5f)
        ) {
            val reconnectingState = connectionState as? ConnectionState.Reconnecting
            if (reconnectingState != null) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(R.string.reconnecting_attempt, reconnectingState.attempt, reconnectingState.maxAttempts),
                            color = Color.White, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (connectionState is ConnectionState.Connected && !isInPipMode) {
            // Virtual Gamepad
            if (showVirtualGamepad) {
                var selectedPresetName by remember { mutableStateOf("Default") }
                
                val currentLayout = remember(selectedPresetName, settings?.gamepadLayoutJson) {
                    when (selectedPresetName) {
                        "FPS Layout" -> GamepadLayout(
                            portrait = mapOf(
                                "stick_left" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.15f, 0.82f, 1.3f),
                                "stick_right" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.85f, 0.82f, 1.3f),
                                "dpad" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.15f, 0.58f, 0.9f),
                                "abxy" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.85f, 0.58f, 1.1f)
                            ),
                            landscape = mapOf(
                                "stick_left" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.12f, 0.78f, 1.3f),
                                "stick_right" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.88f, 0.78f, 1.3f),
                                "dpad" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.12f, 0.42f, 0.9f),
                                "abxy" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.88f, 0.42f, 1.1f)
                            )
                        )
                        "Racing Layout" -> GamepadLayout(
                            portrait = mapOf(
                                "stick_left" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.18f, 0.85f, 1.2f),
                                "stick_right" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.82f, 0.85f, 1.2f),
                                "dpad" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.18f, 0.62f, 1.0f),
                                "abxy" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.82f, 0.62f, 1.0f)
                            ),
                            landscape = mapOf(
                                "stick_left" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.15f, 0.80f, 1.2f),
                                "stick_right" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.85f, 0.80f, 1.2f),
                                "dpad" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.15f, 0.50f, 1.0f),
                                "abxy" to app.p3dr0.scrcpyclient.data.model.ButtonProperties(0.85f, 0.50f, 1.0f)
                            )
                        )
                        "Custom Layout" -> {
                            val json = settings?.gamepadLayoutJson
                            if (json != null && json.isNotBlank()) {
                                try {
                                    AppJson.decodeFromString<GamepadLayout>(json)
                                } catch (_: Exception) {
                                    GamepadLayout.DEFAULT
                                }
                            } else {
                                GamepadLayout.DEFAULT
                            }
                        }
                        else -> GamepadLayout.DEFAULT
                    }
                }

                Box(modifier = Modifier.fillMaxSize().zIndex(2f)) {
                    VirtualGamepad(
                        onLeftStick = viewModel::onVirtualGamepadLeftStick,
                        onRightStick = viewModel::onVirtualGamepadRightStick,
                        onButton = viewModel::onVirtualGamepadButton,
                        onDpad = viewModel::onVirtualGamepadDpad,
                        layout = currentLayout,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Profile Selector overlay pill
                    var showPresetsMenu by remember { mutableStateOf(false) }
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(20.dp),
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 120.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { showPresetsMenu = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.gamepad_profile_label, stringResource(presetLabelRes(selectedPresetName))),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (showPresetsMenu) {
                            val presets = listOf("Default", "FPS Layout", "Racing Layout", "Custom Layout")
                            AlertDialog(
                                onDismissRequest = { showPresetsMenu = false },
                                title = { Text(stringResource(R.string.gamepad_select_profile)) },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        presets.forEach { preset ->
                                            Card(
                                                colors = CardDefaults.cardColors(
                                                    containerColor = if (selectedPresetName == preset) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        selectedPresetName = preset
                                                        showPresetsMenu = false
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(selected = selectedPresetName == preset, onClick = null)
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(stringResource(presetLabelRes(preset)), fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showPresetsMenu = false }) {
                                        Text(stringResource(R.string.cancel))
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Connection Status (Top Left)
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp).statusBarsPadding().zIndex(3f)
            ) {
                ConnectionStatusBadge(
                    deviceName = deviceName,
                    isConnected = true,
                    hidHealth = hidHealth
                )
            }

            // Metrics Overlay (Top Right, Draggable)
            if (settings?.showMetrics == true) {
                MetricsOverlay(
                    fps = videoFps,
                    bitrate = videoBitrate,
                    videoLatency = videoLatency,
                    inputLatency = inputLatency,
                    dimensions = dimensions,
                    opacity = (settings?.metricsOpacity ?: 60) / 100f,
                    modifier = Modifier
                        .onSizeChanged { metricsSize = it }
                        .offset {
                            val maxX = (containerSize.width - metricsSize.width).coerceAtLeast(0)
                            val maxY = (containerSize.height - metricsSize.height).coerceAtLeast(0)
                            IntOffset(
                                metricsOffset.x.toInt().coerceIn(0, maxX),
                                metricsOffset.y.toInt().coerceIn(0, maxY)
                            )
                        }
                        .pointerInput(containerSize, metricsSize) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val maxX = (containerSize.width - metricsSize.width).coerceAtLeast(0).toFloat()
                                val maxY = (containerSize.height - metricsSize.height).coerceAtLeast(0).toFloat()
                                metricsOffset = Offset(
                                    (metricsOffset.x + dragAmount.x).coerceIn(0f, maxX),
                                    (metricsOffset.y + dragAmount.y).coerceIn(0f, maxY)
                                )
                            }
                        }
                        .padding(16.dp)
                        .statusBarsPadding()
                        .align(Alignment.TopStart)
                        .zIndex(3f)
                )
            }

            // Immersive Macro Recording HUD Overlay
            AnimatedVisibility(
                visible = isRecordingMacro,
                enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .statusBarsPadding()
                    .zIndex(4f)
            ) {
                val macroActionCount by viewModel.macroActionCount.collectAsStateWithLifecycle()
                
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.3f)),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Pulsing recording red indicator
                        var pulseState by remember { mutableStateOf(true) }
                        LaunchedEffect(Unit) {
                            while (true) {
                                delay(600)
                                pulseState = !pulseState
                            }
                        }
                        
                        Icon(
                            imageVector = Icons.Default.Circle,
                            contentDescription = null,
                            modifier = Modifier.size(10.dp),
                            tint = if (pulseState) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
                        )
                        
                        Text(
                            text = stringResource(R.string.recording_macro_hud),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            letterSpacing = 1.sp
                        )
                        
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.2f))
                        )
                        
                        Text(
                            text = androidx.compose.ui.res.pluralStringResource(R.plurals.macro_actions_captured, macroActionCount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.2f))
                        )
                        
                        TextButton(
                            onClick = { viewModel.stopRecordingMacro() },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.stop), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Floating Controls
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .navigationBarsPadding()
                    .zIndex(3f)
            ) {
                FloatingControls(
                    onBack = viewModel::pressBack,
                    onHome = viewModel::pressHome,
                    onRecents = viewModel::pressRecents,
                    onPower = viewModel::pressPower,
                    onVolumeUp = viewModel::pressVolumeUp,
                    onVolumeDown = viewModel::pressVolumeDown,
                    onRotate = viewModel::rotateDevice,
                    onKeyboardToggle = {
                        showSoftwareKeyboard = !showSoftwareKeyboard
                        if (showSoftwareKeyboard) focusRequester.requestFocus() else keyboardController?.hide()
                    },
                    onRecordingToggle = viewModel::toggleRecording,
                    onGamepadToggle = { showVirtualGamepad = !showVirtualGamepad },
                    onMouseCaptureToggle = {
                        isMouseCaptured = !isMouseCaptured
                        if (isMouseCaptured) {
                            compositionView.requestPointerCapture()
                        } else {
                            compositionView.releasePointerCapture()
                        }
                    },
                    onRunTestMacro = viewModel::runTestMacro,
                    isRecording = isRecording,
                    isRecordingMacro = isRecordingMacro,
                    onMacroRecordToggle = {
                        if (isRecordingMacro) {
                            viewModel.stopRecordingMacro()
                        } else {
                            viewModel.startRecordingMacro()
                        }
                    },
                    savedMacros = savedMacros,
                    onRunMacro = viewModel::runMacro,
                    onDeleteMacro = viewModel::deleteMacro,
                    onImportMacros = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    onExportMacros = { exportLauncher.launch("macros_${System.currentTimeMillis()}.json") },
                    onScreenshot = viewModel::takeScreenshot,
                    onPullFolder = { showPullFolderDialog = true },
                    onMacrosOpen = { showMacroSheet = true },
                    isMouseCaptured = isMouseCaptured,
                    isKeyboardActive = showSoftwareKeyboard,
                    isPinned = isControlsPinned,
                    onPinToggle = { isControlsPinned = !isControlsPinned },
                    onDisconnect = { viewModel.disconnect(); onDisconnect() },
                    onInteraction = { interactionId.longValue = System.currentTimeMillis() },
                    enabledControls = settings?.enabledControls ?: emptySet(),
                    quickActions = settings?.quickActions ?: listOf("back", "home", "recents")
                )
            }
        }



        // Macro sheet: run/delete saved macros, import/export and record new ones
        if (showMacroSheet) {
            ModalBottomSheet(onDismissRequest = { showMacroSheet = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.saved_macros), style = MaterialTheme.typography.titleLarge)
                        Row {
                            IconButton(onClick = {
                                showMacroSheet = false
                                importLauncher.launch(arrayOf("application/json", "text/plain"))
                            }) {
                                Icon(Icons.Default.UploadFile, contentDescription = stringResource(R.string.macro_import))
                            }
                            IconButton(onClick = {
                                showMacroSheet = false
                                exportLauncher.launch("macros_${System.currentTimeMillis()}.json")
                            }) {
                                Icon(Icons.Default.FileDownload, contentDescription = stringResource(R.string.macro_export))
                            }
                        }
                    }

                    if (savedMacros.isEmpty()) {
                        Text(
                            text = stringResource(R.string.no_macros_saved),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(savedMacros) { macro ->
                                ListItem(
                                    headlineContent = { Text(macro.name) },
                                    supportingContent = { Text(stringResource(R.string.macro_actions_count, macro.actions.size)) },
                                    leadingContent = {
                                        Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    },
                                    trailingContent = {
                                        Row {
                                            IconButton(onClick = { viewModel.runMacro(macro) }) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.macro_run))
                                            }
                                            IconButton(onClick = { viewModel.deleteMacro(macro) }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.macro_delete),
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = {
                            showMacroSheet = false
                            if (isRecordingMacro) viewModel.stopRecordingMacro() else viewModel.startRecordingMacro()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FiberManualRecord, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (isRecordingMacro) R.string.stop_recording_macro else R.string.record_new_macro))
                    }
                }
            }
        }

        if (showPullFolderDialog) {
            AlertDialog(
                onDismissRequest = { showPullFolderDialog = false },
                icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                title = { Text(stringResource(R.string.pull_folder_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.pull_folder_desc), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = remotePathToPull,
                            onValueChange = { remotePathToPull = it },
                            placeholder = { Text("/sdcard/Download") },
                            label = { Text(stringResource(R.string.pull_folder_remote_label)) },
                            supportingText = { Text(stringResource(R.string.pull_folder_remote_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showPullFolderDialog = false
                            pullFolderLauncher.launch(null)
                        },
                        enabled = remotePathToPull.isNotBlank()
                    ) {
                        Text(stringResource(R.string.select_destination))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPullFolderDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        if (showMacroNamingDialog) {
            AlertDialog(
                onDismissRequest = {
                    showMacroNamingDialog = false
                    onMacroNameEntered = null
                },
                title = { Text(stringResource(R.string.macro_save_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.macro_save_desc), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = macroSaveName,
                            onValueChange = { macroSaveName = it },
                            placeholder = { Text(stringResource(R.string.macro_name_placeholder)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val name = macroSaveName.ifBlank { unnamedMacroLabel }
                        onMacroNameEntered?.invoke(name)
                        showMacroNamingDialog = false
                        onMacroNameEntered = null
                    }) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showMacroNamingDialog = false
                        onMacroNameEntered = null
                    }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        // Snackbar host for ViewModel events (errors, screenshot saved, ...)
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 100.dp, start = 16.dp, end = 16.dp)
                .zIndex(10f)
        )

        // Toast Overlay
        toastMessage?.let { msg ->
            Box(
                modifier = Modifier.fillMaxSize().padding(bottom = 100.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 4.dp
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun MetricsOverlay(
    fps: Int,
    bitrate: Int,
    videoLatency: Long,
    inputLatency: Long,
    dimensions: ScreenDimensions,
    modifier: Modifier = Modifier,
    opacity: Float = 0.6f
) {
    // Rolling historical stats
    val fpsHistory = remember { mutableStateListOf<Float>() }
    val latencyHistory = remember { mutableStateListOf<Float>() }
    val maxPoints = 30

    // Keep history lists limited to maxPoints
    LaunchedEffect(fps) {
        fpsHistory.add(fps.toFloat())
        if (fpsHistory.size > maxPoints) fpsHistory.removeAt(0)
    }

    LaunchedEffect(videoLatency) {
        latencyHistory.add(videoLatency.toFloat())
        if (latencyHistory.size > maxPoints) latencyHistory.removeAt(0)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = opacity),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 8.dp,
        modifier = modifier.width(220.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.metrics_stream_performance),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = stringResource(R.string.metrics_dimensions_value, dimensions.width, dimensions.height),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }

            // FPS Stat & Graph
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(stringResource(R.string.metrics_framerate), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.metrics_fps_value, fps), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold)
                }
                
                RollingMetricGraph(
                    history = fpsHistory,
                    color = MaterialTheme.colorScheme.primary,
                    minVal = 0f,
                    maxVal = 65f,
                    modifier = Modifier.fillMaxWidth().height(36.dp)
                )
            }

            // Latency Stat & Graph
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(stringResource(R.string.metrics_video_latency), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    val latencyColor = if (videoLatency < 35) Color(0xFF4CAF50) else if (videoLatency < 75) Color(0xFFFFC107) else Color(0xFFF44336)
                    Text(stringResource(R.string.metrics_ms_value, videoLatency), style = MaterialTheme.typography.bodyMedium, color = latencyColor, fontWeight = FontWeight.ExtraBold)
                }
                
                RollingMetricGraph(
                    history = latencyHistory,
                    color = if (videoLatency < 35) Color(0xFF4CAF50) else if (videoLatency < 75) Color(0xFFFFC107) else Color(0xFFF44336),
                    minVal = 0f,
                    maxVal = 100f,
                    modifier = Modifier.fillMaxWidth().height(36.dp)
                )
            }

            // Bitrate & Input lag footer row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(stringResource(R.string.metrics_bitrate), style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    Text(stringResource(R.string.metrics_mbps_value, bitrate / 1_000_000f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.metrics_input_lag), style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    Text(stringResource(R.string.metrics_ms_value, inputLatency), style = MaterialTheme.typography.labelMedium, color = if (inputLatency < 20) Color(0xFF4CAF50) else Color(0xFFFFC107), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun RollingMetricGraph(
    history: List<Float>,
    color: Color,
    minVal: Float = 0f,
    maxVal: Float = 100f,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        if (history.isEmpty()) return@Canvas
        
        val width = size.width
        val height = size.height
        
        // Draw grid lines
        val gridLines = 3
        for (i in 0..gridLines) {
            val y = (height / gridLines) * i
            drawLine(
                color = color.copy(alpha = 0.08f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx()
            )
        }
        
        if (history.size < 2) return@Canvas
        
        val stepX = width / (history.size - 1)
        val path = androidx.compose.ui.graphics.Path()
        val fillPath = androidx.compose.ui.graphics.Path()
        
        history.forEachIndexed { index, value ->
            val clamped = value.coerceIn(minVal, maxVal)
            val normalized = (clamped - minVal) / (maxVal - minVal)
            val x = index * stepX
            val y = height - (normalized * height)
            
            if (index == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            
            if (index == history.lastIndex) {
                fillPath.lineTo(x, height)
                fillPath.close()
            }
        }
        
        // Gradient area fill
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = 0.25f), Color.Transparent),
                startY = 0f,
                endY = height
            )
        )
        
        // Main line stroke
        drawPath(
            path = path,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 1.5.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
    }
}
@Composable
fun ConnectionStatusBadge(
    deviceName: String,
    isConnected: Boolean,
    hidHealth: HidHealthStatus = HidHealthStatus.Idle,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Circle,
                // The colored dot alone is not accessible nor color-blind friendly.
                contentDescription = stringResource(if (isConnected) R.string.status_connected else R.string.status_disconnected),
                modifier = Modifier.size(8.dp),
                tint = if (isConnected) Color(0xFF4CAF50) else Color(0xFFF44336)
            )
            Text(
                text = deviceName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            if (hidHealth !is HidHealthStatus.Idle) {
                VerticalDivider(modifier = Modifier.height(12.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                val healthColor = when(hidHealth) {
                    is HidHealthStatus.Healthy -> Color(0xFF4CAF50)
                    is HidHealthStatus.Initializing -> Color(0xFFFFC107)
                    is HidHealthStatus.Warning -> Color(0xFFFF9800)
                    is HidHealthStatus.Error -> Color(0xFFF44336)
                    is HidHealthStatus.Idle -> Color.Gray
                }
                val healthLabel = when (hidHealth) {
                    is HidHealthStatus.Healthy -> stringResource(R.string.hid_health_healthy)
                    is HidHealthStatus.Initializing -> stringResource(R.string.hid_health_initializing)
                    is HidHealthStatus.Warning -> stringResource(R.string.hid_health_warning)
                    is HidHealthStatus.Error -> stringResource(R.string.hid_health_error)
                    is HidHealthStatus.Idle -> stringResource(R.string.hid_health_idle)
                }
                Icon(
                    imageVector = Icons.Default.Circle,
                    contentDescription = stringResource(R.string.hid_input_status, healthLabel),
                    modifier = Modifier.size(8.dp),
                    tint = healthColor
                )
            }
        }
    }
}

/** Maps a gamepad preset name to its localized label. */
private fun presetLabelRes(name: String): Int = when (name) {
    "FPS Layout" -> R.string.gamepad_preset_fps
    "Racing Layout" -> R.string.gamepad_preset_racing
    "Custom Layout" -> R.string.gamepad_preset_custom
    else -> R.string.gamepad_preset_default
}

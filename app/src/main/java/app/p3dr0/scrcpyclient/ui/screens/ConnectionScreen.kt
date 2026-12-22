package app.p3dr0.scrcpyclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.adb.AdbMethod
import app.p3dr0.scrcpyclient.adb.AdbOperationState
import app.p3dr0.scrcpyclient.adb.DiscoveredDevice
import app.p3dr0.scrcpyclient.data.repository.SavedConnection
import app.p3dr0.scrcpyclient.ui.viewmodel.ConnectionViewModel
import app.p3dr0.scrcpyclient.ui.theme.premiumClickable
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(
    onConnect: (host: String, port: Int, enableAudio: Boolean, enableControl: Boolean) -> Unit,
    viewModel: ConnectionViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var maxSizeInput by remember { mutableStateOf("") }
    var hasLoadedSettings by remember { mutableStateOf(false) }

    LaunchedEffect(settings) {
        if (!hasLoadedSettings && settings != null) {
            val s = settings!!
            host = s.lastHost.takeIf { it != "localhost" } ?: ""
            port = s.lastPort.toString()
            maxSizeInput = s.maxSize.toString()
            hasLoadedSettings = true
        }
    }

    val adbState by viewModel.adbState.collectAsStateWithLifecycle()
    val availableMethods by viewModel.availableMethods.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.prioritizedDevices.collectAsStateWithLifecycle()
    val isConnecting by viewModel.isConnecting.collectAsStateWithLifecycle()
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val connectionEvent by viewModel.connectionEvent.collectAsStateWithLifecycle()
    val wirelessPairingState by viewModel.wirelessPairingState.collectAsStateWithLifecycle()
    val requirementsState by viewModel.requirementsState.collectAsStateWithLifecycle()

    var showSetupGuide by remember { mutableStateOf(false) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var pairingCode by remember { mutableStateOf("") }
    var pairingHost by remember { mutableStateOf("") }
    var pairingPort by remember { mutableIntStateOf(0) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    // Applies the edited max size before any kind of connection, so the value
    // is not lost when connecting from a device card or from history.
    val connectTo: (String, Int) -> Unit = { targetHost, targetPort ->
        viewModel.updateMaxSize(maxSizeInput.toIntOrNull() ?: 0)
        viewModel.connect(targetHost, targetPort)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result handled by the requirements polling loop */ }

        LaunchedEffect(connectionEvent) {
            connectionEvent?.let { (h, p) ->
                viewModel.connectionHandled()
                onConnect(h, p, settings?.enableAudio ?: true, true)
            }
        }

        LaunchedEffect(error) {
            error?.let {
                Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                viewModel.clearError()
            }
        }

        BackHandler(enabled = isConnecting) {
            viewModel.cancelConnection()
        }

    LaunchedEffect(discoveredDevices) {
        if (host.isEmpty() && discoveredDevices.any { !it.isPairing }) {
            val firstReady = discoveredDevices.first { !it.isPairing }
            host = firstReady.host
            port = if (firstReady.port != 0) firstReady.port.toString() else port
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            // Replaced default topbar with a Hero header in the main scrollable area
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val state = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(state),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                val heroTransition = rememberInfiniteTransition(label = "hero")
                val logoScale by heroTransition.animateFloat(
                    initialValue = 0.95f,
                    targetValue = 1.05f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2500, easing = EaseInOutSine),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "logoScale"
                )
                val colorAlpha by heroTransition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 0.7f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(4000, easing = EaseInOutSine),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "colorAlpha"
                )

                // Hero Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = colorAlpha),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(horizontal = 24.dp, vertical = 64.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(80.dp)
                                .graphicsLayer {
                                    scaleX = logoScale
                                    scaleY = logoScale
                                },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.CastConnected,
                                contentDescription = "Logo",
                                modifier = Modifier.padding(16.dp).fillMaxSize(),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = "Scrcpy",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 4.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.wireless_mirroring),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                        )
                    }
                }

                // Main Content Area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Method Selector
                    MethodSelectorCard(
                        currentMethod = settings?.preferredAdbMethod ?: "Auto",
                        availableMethods = availableMethods,
                        onMethodSelected = { viewModel.updatePreferredMethod(it) },
                        onHelpClick = { showSetupGuide = true }
                    )

                    // Requirements Warning
                    if (!requirementsState.isAllGranted) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.missing_requirements), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(8.dp))

                                if (!requirementsState.hasWifiConnected) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.wifi_disconnected),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = {
                                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                                        }) {
                                            Text(stringResource(R.string.open), color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                }

                                if (!requirementsState.isPreferredMethodReady) {
                                    if (requirementsState.preferredMethod == app.p3dr0.scrcpyclient.adb.AdbMethod.SHIZUKU) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                stringResource(R.string.shizuku_permission_missing),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { viewModel.requestShizukuPermission() }) {
                                                Text(stringResource(R.string.grant), color = MaterialTheme.colorScheme.onErrorContainer)
                                            }
                                        }
                                    } else if (requirementsState.preferredMethod == app.p3dr0.scrcpyclient.adb.AdbMethod.ROOT) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                stringResource(R.string.root_access_missing),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { showSetupGuide = true }) {
                                                Text(stringResource(R.string.help), color = MaterialTheme.colorScheme.onErrorContainer)
                                            }
                                        }
                                    }
                                }

                                if (requirementsState.preferredMethod == app.p3dr0.scrcpyclient.adb.AdbMethod.WIRELESS && !requirementsState.isWirelessDebuggingEnabled) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.wireless_debugging_disabled),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = {
                                            try {
                                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                            } catch (e: Exception) {
                                                context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                            }
                                        }) {
                                            Text(stringResource(R.string.open), color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                }

                                if (!requirementsState.hasNotificationPermission) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.notification_permission_missing),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                    data = Uri.fromParts("package", context.packageName, null)
                                                }
                                                context.startActivity(intent)
                                            }
                                        }) {
                                            Text(stringResource(R.string.allow), color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Error Box
                    if (adbState is AdbOperationState.Error) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = (adbState as AdbOperationState.Error).message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    // Devices Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.target_device),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        // Manual pair button — always visible so users don't need a discovered device
                        IconButton(
                            onClick = {
                                pairingHost = ""
                                pairingPort = 0
                                showPairingDialog = true
                            },
                        ) {
                            Icon(
                                Icons.Default.VpnKey,
                                contentDescription = stringResource(R.string.manual_pair_button),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (isDiscovering) {
                            val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
                            val scale by infiniteTransition.animateFloat(
                                initialValue = 0.8f,
                                targetValue = 1.2f,
                                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                                    animation = androidx.compose.animation.core.tween(800),
                                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                                ),
                                label = "scale"
                            )
                            val alpha by infiniteTransition.animateFloat(
                                initialValue = 1f,
                                targetValue = 0.4f,
                                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                                    animation = androidx.compose.animation.core.tween(800),
                                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                                ),
                                label = "alpha"
                            )
                            Icon(
                                Icons.Default.Sensors,
                                contentDescription = "Scanning",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        this.alpha = alpha
                                    }
                            )
                        } else {
                            IconButton(onClick = { viewModel.refreshDevices() }) {
                                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_devices), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    // Discovered Devices Cards
                    if (discoveredDevices.isEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Sensors,
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.no_wireless_devices),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.no_wireless_devices_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(onClick = {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                    } catch (e: Exception) {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    }
                                }) {
                                    Text(stringResource(R.string.open_wireless_settings))
                                }
                            }
                        }
                    } else {
                        // Animate the list in once; re-running this on every
                        // discovery update made all cards flicker.
                        var listVisible by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) {
                            kotlinx.coroutines.delay(50)
                            listVisible = true
                        }

                        discoveredDevices.forEachIndexed { index, device ->
                            AnimatedVisibility(
                                visible = listVisible,
                                enter = androidx.compose.animation.fadeIn(animationSpec = tween(durationMillis = 400, delayMillis = index * 100)) + 
                                        androidx.compose.animation.slideInVertically(
                                            animationSpec = tween(durationMillis = 400, delayMillis = index * 100),
                                            initialOffsetY = { 50 }
                                        )
                            ) {
                                DeviceCard(
                                    device = device,
                                    isConnecting = isConnecting,
                                    onConnectClick = {
                                        if (!isConnecting) {
                                            val targetPort = if (device.port == 0) (port.toIntOrNull() ?: 0) else device.port
                                            host = device.host
                                            port = targetPort.toString()
                                            connectTo(device.host, targetPort)
                                        }
                                    },
                                    onPairClick = {
                                        if (!isConnecting) {
                                            pairingHost = device.host
                                            pairingPort = device.port
                                            showPairingDialog = true
                                        }
                                    }
                                )
                            }
                        }
                    }


                    // Advanced Section
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAdvanced = !showAdvanced }
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(stringResource(R.string.advanced_connection), fontWeight = FontWeight.SemiBold)
                                }
                                Icon(
                                    if (showAdvanced) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            
                            AnimatedVisibility(
                                visible = showAdvanced,
                                enter = expandVertically(animationSpec = tween(300)),
                                exit = shrinkVertically(animationSpec = tween(300))
                            ) {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = host,
                                            onValueChange = { host = it },
                                            label = { Text(stringResource(R.string.host_ip_address)) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                                        )
                                        OutlinedTextField(
                                            value = port,
                                            onValueChange = { port = it },
                                            label = { Text(stringResource(R.string.port_auto_label)) },
                                            singleLine = true,
                                            modifier = Modifier.width(120.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                        )
                                    }

                                    OutlinedTextField(
                                        value = maxSizeInput,
                                        onValueChange = { maxSizeInput = it.filter(Char::isDigit) },
                                        label = { Text(stringResource(R.string.max_size)) },
                                        supportingText = { Text(stringResource(R.string.port_unlimited_hint)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                    )

                                    
                                    
                                    Button(
                                        onClick = { connectTo(host, port.toIntOrNull() ?: 0) },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !isConnecting && host.isNotEmpty() &&
                                            (maxSizeInput.isBlank() || maxSizeInput.toIntOrNull() != null)
                                    ) {
                                        Text(stringResource(R.string.connect))
                                    }

                                    if (history.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(stringResource(R.string.history_heading), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                            TextButton(onClick = { showClearHistoryDialog = true }) {
                                                Text(stringResource(R.string.clear), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        history.forEach { conn ->
                                            SavedConnectionItem(
                                                connection = conn,
                                                onClick = {
                                                    if (!isConnecting) {
                                                        host = conn.host
                                                        port = conn.port.toString()
                                                        connectTo(host, conn.port)
                                                    }
                                                },
                                                onDelete = {
                                                    if (!isConnecting) {
                                                        viewModel.removeFromHistory(conn)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }

            // Immersive full-screen progress view when connecting
            AnimatedVisibility(
                visible = isConnecting,
                enter = androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.9f))
                        // Consume taps so the UI behind the overlay is not interactive.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {},
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            modifier = Modifier.size(120.dp),
                            shape = RoundedCornerShape(32.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                            border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.CastConnected,
                                contentDescription = null,
                                modifier = Modifier.padding(32.dp).fillMaxSize(),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(32.dp))
                        
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 4.dp
                        )
                        
                        Spacer(modifier = Modifier.height(24.dp))
                        
                        AnimatedContent(
                            targetState = when (adbState) {
                                is AdbOperationState.PushingServer -> stringResource(R.string.adb_state_pushing_server)
                                is AdbOperationState.ForwardingPort -> stringResource(R.string.adb_state_forwarding_tunnels)
                                is AdbOperationState.StartingServer -> stringResource(R.string.adb_state_waking_server)
                                is AdbOperationState.ConnectingClient -> stringResource(R.string.adb_state_handshaking)
                                else -> stringResource(R.string.adb_state_connecting)
                            },
                            transitionSpec = {
                                androidx.compose.animation.fadeIn() togetherWith androidx.compose.animation.fadeOut()
                            },
                            label = "adbStateText"
                        ) { stateText ->
                            Text(
                                text = stateText,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        
                        Text(
                            text = stringResource(R.string.connecting_wait),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        
                        Spacer(modifier = Modifier.height(32.dp))
                        
                        OutlinedButton(
                            onClick = { viewModel.cancelConnection() },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }

    if (showSetupGuide) {
        SetupGuideDialog(onDismiss = { showSetupGuide = false })
    }

    if (showPairingDialog) {
        WirelessPairingWizard(
            host = pairingHost,
            initialPort = pairingPort,
            pairingState = wirelessPairingState,
            onPair = { pairHost, actualPort, code ->
                viewModel.pairDevice(pairHost, actualPort, code)
            },
            onDismiss = { showPairingDialog = false },
            onConnect = { pairHost, connectPort ->
                showPairingDialog = false
                host = pairHost
                port = connectPort.toString()
                connectTo(pairHost, connectPort)
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            icon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
            title = { Text(stringResource(R.string.clear_history)) },
            text = { Text(stringResource(R.string.clear_history_confirmation)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearHistory()
                    showClearHistoryDialog = false
                }) {
                    Text(stringResource(R.string.clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun MethodSelectorCard(
    currentMethod: String,
    availableMethods: List<AdbMethod>,
    onMethodSelected: (String) -> Unit,
    onHelpClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().premiumClickable { showMenu = true }
    ) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.adb_method_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = if(currentMethod == "Auto") stringResource(R.string.adb_method_auto) else currentMethod,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (availableMethods.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.adb_method_available, availableMethods.joinToString(", ") { it.name }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                    )
                }
            }
            IconButton(onClick = onHelpClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = stringResource(R.string.adb_method_select),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
    
    if (showMenu) {
        val methods = listOf(
            "Auto" to stringResource(R.string.adb_method_auto_desc),
            "Shizuku" to stringResource(R.string.adb_method_shizuku_desc),
            "Root" to stringResource(R.string.adb_method_root_desc),
            "Wireless" to stringResource(R.string.adb_method_wireless_desc),
            "Manual" to stringResource(R.string.adb_method_manual_desc)
        )
        AlertDialog(
            onDismissRequest = { showMenu = false },
            title = { Text(stringResource(R.string.adb_method_select)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    methods.forEach { (method, desc) ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (currentMethod == method) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth().clickable {
                                onMethodSelected(method)
                                showMenu = false
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = currentMethod == method, onClick = null)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(text = if(method == "Auto") stringResource(R.string.adb_method_auto) else method, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                    Text(text = desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMenu = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun DeviceCard(
    device: DiscoveredDevice,
    isConnecting: Boolean,
    onConnectClick: () -> Unit,
    onPairClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .premiumClickable(enabled = !isConnecting) {
                if (device.isPairing) onPairClick() else onConnectClick()
            },
        colors = CardDefaults.cardColors(
            containerColor = if (device.isPairing) 
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) 
            else 
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, 
            if (device.isPairing) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f) 
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        )
    ) {
        Row(
            modifier = Modifier.padding(20.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (device.isPairing) 
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f) 
                        else 
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (device.isPairing) Icons.Default.VpnKey else Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = if (device.isPairing) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (device.isPairing) stringResource(R.string.ready_to_pair) else device.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = if (device.isPairing) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    Box(modifier = Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(statusColor))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${device.host}:${if (device.port > 0) device.port else "auto"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
            if (device.isPairing) {
                Button(
                    onClick = onPairClick, 
                    enabled = !isConnecting,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("PAIR", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onConnectClick, 
                    enabled = !isConnecting,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("MIRROR", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Renders an item representing a saved connection in the connection history.
 * Displays the host address, last seen port, a delete action, and a navigate action.
 *
 * @param connection The saved connection data.
 * @param onClick Triggered when the user taps the item to initiate a connection.
 * @param onDelete Triggered when the user deletes the connection from history.
 */
@Composable
fun SavedConnectionItem(
    connection: SavedConnection,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .premiumClickable(onClick = onClick),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.History, 
                contentDescription = null, 
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = connection.host, 
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(R.string.history_last_seen_port, connection.port), 
                    style = MaterialTheme.typography.labelSmall, 
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete, 
                    contentDescription = stringResource(R.string.history_delete), 
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Icon(
                Icons.Default.ChevronRight, 
                contentDescription = null, 
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            )
        }
    }
}

@Composable
fun SetupGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.setup_guide))
            }
        },
        text = {
            val scrollState = rememberScrollState()
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(scrollState)) {
                GuideItem(stringResource(R.string.setup_guide_shizuku_title), stringResource(R.string.setup_guide_shizuku_desc))
                GuideItem(stringResource(R.string.setup_guide_wireless_title), stringResource(R.string.setup_guide_wireless_desc))
                GuideItem(stringResource(R.string.setup_guide_root_title), stringResource(R.string.setup_guide_root_desc))
                GuideItem(stringResource(R.string.setup_guide_manual_title), stringResource(R.string.setup_guide_manual_desc))
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.got_it))
            }
        }
    )
}

@Composable
fun GuideItem(title: String, description: String) {
    Column {
        Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(text = description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun WirelessPairingWizard(
    host: String,
    initialPort: Int,
    pairingState: app.p3dr0.scrcpyclient.adb.WirelessPairingState,
    onPair: (host: String, port: Int, code: String) -> Unit,
    onDismiss: () -> Unit,
    onConnect: (host: String, port: Int) -> Unit = { _, _ -> }
) {
    var step by remember { mutableIntStateOf(1) }
    var code by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(if (initialPort != 0) initialPort.toString() else "") }
    var hostInput by remember { mutableStateOf(host) }
    val isManual = host.isEmpty()

    val context = LocalContext.current
    val developerSettingsOpenFailed = stringResource(R.string.developer_settings_open_failed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = stringResource(R.string.wireless_pairing_wizard),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Step Progress Indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(3) { index ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (step > index) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                )
                        )
                    }
                }

                when (step) {
                    1 -> {
                        Text(
                            text = stringResource(R.string.pair_step1_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.pair_step1_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                try {
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, developerSettingsOpenFailed, Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.open_developer_settings))
                        }
                    }
                    2 -> {
                        Text(
                            text = stringResource(R.string.pair_step2_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.pair_step2_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        // Show host field when opened manually (no pre-filled host from mDNS)
                        if (isManual) {
                            OutlinedTextField(
                                value = hostInput,
                                onValueChange = { hostInput = it },
                                label = { Text(stringResource(R.string.device_ip_address)) },
                                placeholder = { Text(stringResource(R.string.ip_address_placeholder)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.filter(Char::isDigit).take(6) },
                            label = { Text(stringResource(R.string.pairing_code_label)) },
                            placeholder = { Text(stringResource(R.string.pairing_code_placeholder)) },
                            isError = code.isNotEmpty() && code.length != 6,
                            supportingText = if (code.isNotEmpty() && code.length != 6) {
                                { Text(stringResource(R.string.pairing_code_error)) }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        val portValue = port.toIntOrNull()
                        val portValid = portValue != null && portValue in 1..65535
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                            label = { Text(stringResource(R.string.pairing_port_label)) },
                            placeholder = { Text(stringResource(R.string.pairing_port_placeholder)) },
                            isError = port.isNotEmpty() && !portValid,
                            supportingText = if (port.isNotEmpty() && !portValid) {
                                { Text(stringResource(R.string.pairing_port_error)) }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    3 -> {
                        Text(
                            text = stringResource(R.string.pair_step3_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        when (pairingState) {
                            is app.p3dr0.scrcpyclient.adb.WirelessPairingState.Pairing -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                    Text(stringResource(R.string.pairing_in_progress, hostInput, port), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            is app.p3dr0.scrcpyclient.adb.WirelessPairingState.PairingSuccess -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(stringResource(R.string.pairing_succeeded_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(stringResource(R.string.pairing_succeeded_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            is app.p3dr0.scrcpyclient.adb.WirelessPairingState.Error -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Error,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(stringResource(R.string.pairing_failed_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                    Text(pairingState.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                }
                            }
                            else -> {
                                Text(stringResource(R.string.starting_pairing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step == 1) {
                    Button(
                        onClick = { step = 2 },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.next))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                } else if (step == 2) {
                    TextButton(
                        onClick = { step = 1 }
                    ) {
                        Text(stringResource(R.string.back))
                    }
                    Button(
                        onClick = {
                            val portValue = port.toIntOrNull()
                            if (portValue != null) {
                                step = 3
                                onPair(hostInput, portValue, code)
                            }
                        },
                        enabled = code.length == 6 &&
                            port.toIntOrNull()?.let { it in 1..65535 } == true &&
                            hostInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.pair))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Default.Cast, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                } else if (step == 3) {
                    if (pairingState is app.p3dr0.scrcpyclient.adb.WirelessPairingState.PairingSuccess) {
                        if (pairingState.connectPort > 0) {
                            Button(
                                onClick = { onConnect(hostInput, pairingState.connectPort) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.connect))
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.done))
                        }
                    } else if (pairingState is app.p3dr0.scrcpyclient.adb.WirelessPairingState.Error) {
                        TextButton(
                            onClick = { step = 2 }
                        ) {
                            Text(stringResource(R.string.retry))
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.close))
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (step < 3) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    )
}


package app.p3dr0.scrcpyclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlin.math.roundToInt
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.AudioCodec
import app.p3dr0.scrcpyclient.data.model.VideoCodec
import app.p3dr0.scrcpyclient.ui.viewmodel.SettingsViewModel
import app.p3dr0.scrcpyclient.ui.theme.premiumClickable

/**
 * Global settings screen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateToGamepadCustom: () -> Unit,
    onNavigateToMacroManagement: () -> Unit,
    onNavigateToControlCustom: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showResetDialog by remember { mutableStateOf(false) }
    
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { 
                    Text(stringResource(R.string.settings)) 
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                ),
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            
            // Video Settings
            SettingsSection(title = stringResource(R.string.video_settings), icon = Icons.Default.Videocam) {
                // Performance Presets
                Text(stringResource(R.string.quick_presets), style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(
                        Triple("Fast", 8_000_000, 0),
                        Triple("Balanced", 16_000_000, 50),
                        Triple("Quality", 32_000_000, 100)
                    )
                    presets.forEach { (label, bitrate, buffer) ->
                        // A preset also sets max size and codec: include them so
                        // the chip state reflects what is actually applied.
                        val presetMaxSize = if (label == "Fast") 720 else 0
                        val presetCodec = if (label == "Fast") VideoCodec.H264 else VideoCodec.H265
                        val isSelected = settings.videoBitrate == bitrate &&
                            settings.displayBufferMs == buffer &&
                            settings.maxSize == presetMaxSize &&
                            settings.videoCodec == presetCodec
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.updateSettings(settings.copy(
                                    videoBitrate = bitrate,
                                    displayBufferMs = buffer,
                                    maxSize = presetMaxSize,
                                    videoCodec = presetCodec
                                ))
                            },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                selectedBorderColor = MaterialTheme.colorScheme.primary,
                                selectedBorderWidth = 1.dp,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                enabled = true,
                                selected = isSelected
                            )
                        )
                    }
                }
                SettingsHint(stringResource(R.string.presets_hint))

                // Max Resolution Dropdown
                var expandedRes by remember { mutableStateOf(false) }
                val resolutions = listOf(
                    "Original" to 0,
                    "480p" to 480,
                    "720p" to 720,
                    "1080p" to 1080,
                    "1440p" to 1440,
                    "2160p (4K)" to 2160
                )
                val currentResLabel = resolutions.find { it.second == settings.maxSize }?.first ?: "${settings.maxSize}p"

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Monitor, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.max_size_label), style = MaterialTheme.typography.bodyLarge)
                    }
                    SettingsHint(stringResource(R.string.max_size_hint))
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedCard(
                            onClick = { expandedRes = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().premiumClickable { expandedRes = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(currentResLabel, style = MaterialTheme.typography.bodyMedium)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                        }
                        DropdownMenu(
                            expanded = expandedRes,
                            onDismissRequest = { expandedRes = false },
                            modifier = Modifier.fillMaxWidth(0.8f)
                        ) {
                            resolutions.forEach { (label, value) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        viewModel.updateSettings(settings.copy(maxSize = value))
                                        expandedRes = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bitrate Slider
                // Local slider state: persist once when the drag ends instead
                // of writing to DataStore on every frame.
                var bitrateMbps by remember(settings.videoBitrate) {
                    mutableFloatStateOf(settings.videoBitrate / 1_000_000f)
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.bitrate_label), style = MaterialTheme.typography.bodyLarge)
                        }
                        Text(
                            stringResource(R.string.bitrate_value, bitrateMbps.roundToInt()),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = bitrateMbps,
                        onValueChange = { bitrateMbps = it },
                        onValueChangeFinished = {
                            viewModel.updateSettings(settings.copy(videoBitrate = bitrateMbps.roundToInt() * 1_000_000))
                        },
                        valueRange = 1f..64f,
                        steps = 62,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                // Max FPS Slider
                var maxFpsLocal by remember(settings.maxFps) { mutableFloatStateOf(settings.maxFps.toFloat()) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.max_fps), style = MaterialTheme.typography.bodyLarge)
                        }
                            SettingsHint(stringResource(R.string.max_fps_hint))
                        }
                        val fpsPreview = maxFpsLocal.roundToInt()
                        Text(
                            if (fpsPreview == 0) stringResource(R.string.fps_uncapped) else stringResource(R.string.fps_value, fpsPreview),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = maxFpsLocal,
                        onValueChange = { maxFpsLocal = it },
                        onValueChangeFinished = {
                            val fps = maxFpsLocal.roundToInt()
                            viewModel.updateSettings(settings.copy(maxFps = if (fps < 5) 0 else fps))
                        },
                        valueRange = 0f..120f,
                        steps = 119,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = stringResource(R.string.video_codec),
                    style = MaterialTheme.typography.bodyLarge
                )
                SettingsHint(stringResource(R.string.video_codec_hint))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoCodec.entries.forEach { codec ->
                        FilterChip(
                            selected = settings.videoCodec == codec,
                            onClick = { viewModel.updateSettings(settings.copy(videoCodec = codec)) },
                            label = { Text(codec.name) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Display Buffer Slider
                var displayBufferLocal by remember(settings.displayBufferMs) {
                    mutableFloatStateOf(settings.displayBufferMs.toFloat())
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                            Text(stringResource(R.string.display_buffer), style = MaterialTheme.typography.bodyLarge)
                            SettingsHint(stringResource(R.string.display_buffer_hint))
                        }
                        Text(
                            if (displayBufferLocal.roundToInt() == 0) {
                                stringResource(R.string.buffer_none)
                            } else {
                                stringResource(R.string.buffer_ms_value, displayBufferLocal.roundToInt())
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = displayBufferLocal,
                        onValueChange = { displayBufferLocal = it },
                        onValueChangeFinished = {
                            viewModel.updateSettings(settings.copy(displayBufferMs = displayBufferLocal.roundToInt()))
                        },
                        valueRange = 0f..500f,
                        steps = 49,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = settings.videoEncoder ?: "",
                    onValueChange = { 
                        viewModel.updateSettings(settings.copy(videoEncoder = if (it.isBlank()) null else it))
                    },
                    label = { Text(stringResource(R.string.video_encoder)) },
                    supportingText = { Text(stringResource(R.string.encoder_optional_hint, "OMX.qcom.video.encoder.avc")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            
            // Audio Settings
            SettingsSection(title = stringResource(R.string.audio_settings), icon = Icons.Default.AudioFile) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.audioDup,
                            enabled = settings.enableAudio,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(audioDup = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.audio_duplication), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.audio_duplication_hint))
                    }
                    Switch(
                        checked = settings.audioDup,
                        onCheckedChange = null,
                        enabled = settings.enableAudio
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.audio_codec),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (settings.enableAudio) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
                SettingsHint(stringResource(R.string.audio_codec_hint))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioCodec.entries.forEach { codec ->
                        if (codec != AudioCodec.RAW) { // RAW might not be supported easily yet
                            FilterChip(
                                selected = settings.audioCodec == codec,
                                onClick = { viewModel.updateSettings(settings.copy(audioCodec = codec)) },
                                label = { Text(codec.name) },
                                enabled = settings.enableAudio
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = settings.audioEncoder ?: "",
                    onValueChange = { 
                        viewModel.updateSettings(settings.copy(audioEncoder = if (it.isBlank()) null else it))
                    },
                    enabled = settings.enableAudio,
                    label = { Text(stringResource(R.string.audio_encoder)) },
                    supportingText = { Text(stringResource(R.string.encoder_optional_hint, "OMX.google.opus.encoder")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            
            // Display Settings
            SettingsSection(title = stringResource(R.string.display_settings), icon = Icons.Default.Monitor) {
                // Dynamic Color Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.useDynamicColor,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(useDynamicColor = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.use_dynamic_color), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.use_dynamic_color_hint))
                    }
                    Switch(
                        checked = settings.useDynamicColor,
                        onCheckedChange = null
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Theme mode (system / light / dark)
                Text(stringResource(R.string.theme_mode), style = MaterialTheme.typography.bodyLarge)
                SettingsHint(stringResource(R.string.theme_mode_hint))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "system" to R.string.theme_system,
                        "light" to R.string.theme_light,
                        "dark" to R.string.theme_dark
                    ).forEach { (value, labelRes) ->
                        FilterChip(
                            selected = settings.themeMode == value,
                            onClick = { viewModel.updateSettings(settings.copy(themeMode = value)) },
                            label = { Text(stringResource(labelRes)) }
                        )
                    }
                }
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.showTouches,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(showTouches = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.show_touches), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.show_touches_hint))
                    }
                    Switch(
                        checked = settings.showTouches,
                        onCheckedChange = null
                    )
                }
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.stayAwake,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(stayAwake = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.stay_awake), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.stay_awake_hint))
                    }
                    Switch(
                        checked = settings.stayAwake,
                        onCheckedChange = null
                    )
                }
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.clipboardAutosync,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(clipboardAutosync = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.clipboard_autosync_label), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.clipboard_autosync_hint))
                    }
                    Switch(
                        checked = settings.clipboardAutosync,
                        onCheckedChange = null
                    )
                }

                // Performance Metrics Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.showMetrics,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(showMetrics = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.metrics_overlay_title), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.metrics_overlay_hint))
                    }
                    Switch(
                        checked = settings.showMetrics,
                        onCheckedChange = null
                    )
                }

                if (settings.showMetrics) {
                    var metricsOpacityLocal by remember(settings.metricsOpacity) {
                        mutableFloatStateOf(settings.metricsOpacity.toFloat())
                    }
                    var metricsRefreshLocal by remember(settings.metricsRefreshMs) {
                        mutableFloatStateOf(settings.metricsRefreshMs.toFloat())
                    }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            "${stringResource(R.string.metrics_opacity_label)}: ${stringResource(R.string.metrics_opacity_value, metricsOpacityLocal.toInt())}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = metricsOpacityLocal,
                            onValueChange = { metricsOpacityLocal = it },
                            onValueChangeFinished = {
                                viewModel.updateSettings(settings.copy(metricsOpacity = metricsOpacityLocal.toInt()))
                            },
                            valueRange = 0f..100f,
                            modifier = Modifier.fillMaxWidth()
                        )
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Text(stringResource(R.string.metrics_refresh_value, metricsRefreshLocal.toInt()), style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = metricsRefreshLocal,
                            onValueChange = { metricsRefreshLocal = it },
                            onValueChangeFinished = {
                                viewModel.updateSettings(settings.copy(metricsRefreshMs = metricsRefreshLocal.toInt()))
                            },
                            valueRange = 100f..2000f,
                            steps = 18,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            
            // Input & Control
            SettingsSection(title = stringResource(R.string.input_and_control), icon = Icons.Default.Tune) {
                Button(
                    onClick = onNavigateToGamepadCustom,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.gamepad_layout_editor_action))
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Button(
                    onClick = onNavigateToMacroManagement,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Icon(Icons.Default.PlayCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.macro_management_action))
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onNavigateToControlCustom,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.customize_floating_controls))
                }
            }
            
            // Advanced Connection Settings
            SettingsSection(title = stringResource(R.string.advanced_options), icon = Icons.Default.Memory) {
                // Local text state so the field can be cleared while typing.
                var displayIdInput by remember(settings.displayId) { mutableStateOf(settings.displayId.toString()) }
                OutlinedTextField(
                    value = displayIdInput,
                    onValueChange = { raw ->
                        val digits = raw.filter(Char::isDigit)
                        displayIdInput = digits
                        digits.toIntOrNull()?.let { id ->
                            viewModel.updateSettings(settings.copy(displayId = id))
                        }
                    },
                    label = { Text(stringResource(R.string.display_id_label)) },
                    supportingText = { Text(stringResource(R.string.display_id_hint)) },
                    isError = displayIdInput.isNotEmpty() && displayIdInput.toIntOrNull() == null,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                OutlinedTextField(
                    value = settings.crop ?: "",
                    onValueChange = { 
                        viewModel.updateSettings(settings.copy(crop = if (it.isBlank()) null else it))
                    },
                    label = { Text(stringResource(R.string.crop_label)) },
                    supportingText = { Text(stringResource(R.string.crop_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.powerOffOnClose,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(powerOffOnClose = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.power_off_on_close_label), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.power_off_on_close_hint))
                    }
                    Switch(
                        checked = settings.powerOffOnClose,
                        onCheckedChange = null
                    )
                }
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.turnScreenOff,
                            role = Role.Switch,
                            onValueChange = { viewModel.updateSettings(settings.copy(turnScreenOff = it)) }
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(stringResource(R.string.turn_screen_off_label), style = MaterialTheme.typography.bodyLarge)
                        SettingsHint(stringResource(R.string.turn_screen_off_hint))
                    }
                    Switch(
                        checked = settings.turnScreenOff,
                        onCheckedChange = null
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                
                Text(
                    text = stringResource(R.string.video_source_label),
                    style = MaterialTheme.typography.bodyMedium
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = settings.videoSource == "screen",
                        onClick = { viewModel.updateSettings(settings.copy(videoSource = "screen")) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text(stringResource(R.string.video_source_screen))
                    }
                    SegmentedButton(
                        selected = settings.videoSource == "camera",
                        onClick = { viewModel.updateSettings(settings.copy(videoSource = "camera")) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text(stringResource(R.string.video_source_camera))
                    }
                }
                
                if (settings.videoSource == "camera") {
                    OutlinedTextField(
                        value = settings.cameraId ?: "",
                        onValueChange = { 
                            viewModel.updateSettings(settings.copy(cameraId = if (it.isBlank()) null else it))
                        },
                        label = { Text(stringResource(R.string.camera_id_label)) },
                        supportingText = { Text(stringResource(R.string.video_source_camera_hint)) },
                        placeholder = { Text(stringResource(R.string.camera_id_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    OutlinedTextField(
                        value = settings.virtualDisplay ?: "",
                        onValueChange = { 
                            viewModel.updateSettings(settings.copy(virtualDisplay = if (it.isBlank()) null else it))
                        },
                        label = { Text(stringResource(R.string.virtual_display_label)) },
                        supportingText = { Text(stringResource(R.string.video_source_virtual_display_hint)) },
                        placeholder = { Text(stringResource(R.string.virtual_display_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                
                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
                
                // Custom Options
                Text(
                    text = stringResource(R.string.custom_options_title),
                    style = MaterialTheme.typography.bodyLarge
                )
                OutlinedTextField(
                    value = settings.customOptions,
                    onValueChange = { viewModel.updateSettings(settings.copy(customOptions = it)) },
                    label = { Text(stringResource(R.string.custom_options_label)) },
                    supportingText = { Text(stringResource(R.string.custom_options_hint)) },
                    placeholder = { Text(stringResource(R.string.custom_options_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            
            // End of settings sections

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            OutlinedButton(
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.reset_settings))
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(Icons.Default.Refresh, contentDescription = null) },
            title = { Text(stringResource(R.string.reset_settings)) },
            text = { Text(stringResource(R.string.reset_settings_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resetToDefaults()
                    showResetDialog = false
                }) {
                    Text(stringResource(R.string.reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun SettingsSection(
    title: String, 
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, 
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
        )
    ) {
        Column(modifier = Modifier.padding(20.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            content()
        }
    }
}

@Composable
fun SettingsHint(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(start = 0.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
                    )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}


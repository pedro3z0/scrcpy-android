package app.p3dr0.scrcpyclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.ui.viewmodel.SettingsViewModel

/**
 * Represents a toolbar control with its icon and localized strings.
 */
data class ControlItem(
    val id: String,
    val nameRes: Int,
    val descriptionRes: Int,
    val icon: ImageVector
)

/**
 * Screen to customize which controls are shown in the floating toolbar.
 * Shows a live icon preview matching the actual toolbar appearance.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ControlCustomizationScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var selectedSlot by remember { mutableIntStateOf(-1) } // -1 = none, 0-2 = slots
    
    val allControls = remember {
        listOf(
            ControlItem("back", R.string.ctrl_back_name, R.string.ctrl_back_desc, Icons.AutoMirrored.Filled.ArrowBack),
            ControlItem("home", R.string.ctrl_home_name, R.string.ctrl_home_desc, Icons.Default.Home),
            ControlItem("recents", R.string.ctrl_recents_name, R.string.ctrl_recents_desc, Icons.Default.ViewCarousel),
            ControlItem("power", R.string.ctrl_power_name, R.string.ctrl_power_desc, Icons.Default.PowerSettingsNew),
            ControlItem("volume_up", R.string.ctrl_vol_up_name, R.string.ctrl_vol_up_desc, Icons.AutoMirrored.Filled.VolumeUp),
            ControlItem("volume_down", R.string.ctrl_vol_down_name, R.string.ctrl_vol_down_desc, Icons.AutoMirrored.Filled.VolumeDown),
            ControlItem("keyboard", R.string.ctrl_keyboard_name, R.string.ctrl_keyboard_desc, Icons.Default.Keyboard),
            ControlItem("gamepad", R.string.ctrl_gamepad_name, R.string.ctrl_gamepad_desc, Icons.Default.VideogameAsset),
            ControlItem("recording", R.string.ctrl_recording_name, R.string.ctrl_recording_desc, Icons.Default.FiberManualRecord),
            ControlItem("record_macro", R.string.ctrl_record_macro_name, R.string.ctrl_record_macro_desc, Icons.Default.FiberManualRecord),
            ControlItem("test_macro", R.string.ctrl_test_macro_name, R.string.ctrl_test_macro_desc, Icons.Default.PlayArrow),
            ControlItem("mouse", R.string.ctrl_mouse_name, R.string.ctrl_mouse_desc, Icons.Default.Mouse),
            ControlItem("rotate", R.string.ctrl_rotate_name, R.string.ctrl_rotate_desc, Icons.Default.ScreenRotation),
            ControlItem("screenshot", R.string.ctrl_screenshot_name, R.string.ctrl_screenshot_desc, Icons.Default.AddAPhoto),
            ControlItem("pull_folder", R.string.ctrl_pull_folder_name, R.string.ctrl_pull_folder_desc, Icons.Default.FolderZip),
            ControlItem("disconnect", R.string.ctrl_disconnect_name, R.string.ctrl_disconnect_desc, Icons.Default.Close)
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.customize_controls)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = {
                        val allIds = allControls.map { it.id }.toSet()
                        viewModel.updateSettings(settings.copy(enabledControls = allIds))
                    }) {
                        Text(stringResource(R.string.select_all))
                    }
                    TextButton(onClick = {
                        viewModel.updateSettings(settings.copy(enabledControls = emptySet()))
                    }) {
                        Text(stringResource(R.string.deselect_all))
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Preview Section
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(R.string.toolbar_preview),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        maxItemsInEachRow = 6
                    ) {
                        allControls.forEach { control ->
                            if (settings.enabledControls.contains(control.id)) {
                                Box(
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = control.icon,
                                        contentDescription = stringResource(control.nameRes),
                                        tint = if (control.id == "disconnect")
                                            MaterialTheme.colorScheme.error
                                        else
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Actions Slots
            Text(
                stringResource(R.string.quick_actions_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Text(
                stringResource(R.string.quick_actions_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(3) { index ->
                    val actionId = settings.quickActions.getOrNull(index)
                    val control = allControls.find { it.id == actionId }
                    
                    OutlinedCard(
                        onClick = { selectedSlot = if (selectedSlot == index) -1 else index },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(
                            width = if (selectedSlot == index) 2.dp else 1.dp,
                            color = if (selectedSlot == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = if (selectedSlot == index) 
                                MaterialTheme.colorScheme.primaryContainer 
                            else 
                                MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = control?.icon ?: Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = if (selectedSlot == index) 
                                    MaterialTheme.colorScheme.onPrimaryContainer 
                                else 
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.slot_label, index + 1),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedSlot == index) 
                                    MaterialTheme.colorScheme.onPrimaryContainer 
                                else 
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Text(
                stringResource(R.string.select_buttons_to_show),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(allControls) { control ->
                    ControlToggleItem(
                        item = control,
                        isSelected = settings.enabledControls.contains(control.id),
                        isQuickAction = settings.quickActions.contains(control.id),
                        onToggle = { selected ->
                            val newSet = settings.enabledControls.toMutableSet()
                            if (selected) newSet.add(control.id) else newSet.remove(control.id)
                            viewModel.updateSettings(settings.copy(enabledControls = newSet))
                        },
                        onSelect = {
                            if (selectedSlot != -1) {
                                val newActions = settings.quickActions.toMutableList()
                                while (newActions.size <= selectedSlot) newActions.add("")
                                
                                val existingIndex = newActions.indexOf(control.id)
                                if (existingIndex != -1) {
                                    newActions[existingIndex] = if (selectedSlot < newActions.size) newActions[selectedSlot] else ""
                                }
                                
                                newActions[selectedSlot] = control.id
                                viewModel.updateSettings(settings.copy(
                                    quickActions = newActions,
                                    enabledControls = settings.enabledControls + control.id
                                ))
                                selectedSlot = -1
                            }
                        },
                        selectionMode = selectedSlot != -1,
                        slotIndex = selectedSlot
                    )
                }
            }
        }
    }
}

@Composable
fun ControlToggleItem(
    item: ControlItem,
    isSelected: Boolean,
    isQuickAction: Boolean,
    onToggle: (Boolean) -> Unit,
    onSelect: () -> Unit,
    selectionMode: Boolean = false,
    slotIndex: Int = -1
) {
    val isPrimary = selectionMode || isQuickAction
    
    OutlinedCard(
        // Tapping anywhere on the card toggles the control (or assigns it
        // while a quick-action slot is selected).
        onClick = { if (selectionMode) onSelect() else onToggle(!isSelected) },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(
            width = if (isPrimary) 2.dp else 1.dp,
            color = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selectionMode) 
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f) 
            else 
                MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                    if (isQuickAction) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(10.dp).offset(x = 4.dp, y = (-4).dp)
                        )
                    }
                }
                Column {
                    Text(stringResource(item.nameRes), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(item.descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            
            // Properties Overlay
            if (selectionMode) {
                Button(
                    onClick = onSelect,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(stringResource(R.string.assign), style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Switch(checked = isSelected, onCheckedChange = null)
            }
        }
    }
}


package app.p3dr0.scrcpyclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.Macro
import app.p3dr0.scrcpyclient.data.model.MacroAction
import app.p3dr0.scrcpyclient.ui.viewmodel.MirrorViewModel

/**
 * Screen that allows users to create macros from scratch or edit, reorder, delete,
 * rename, and save actions of existing recorded macros.
 *
 * @param macroName The identifier name of the macro being edited, or "_new_" to create a new macro.
 * @param onBack Callback triggered to navigate back to the previous screen.
 * @param viewModel The view model managing saved macros.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroEditorScreen(
    macroName: String,
    onBack: () -> Unit,
    viewModel: MirrorViewModel = hiltViewModel()
) {
    val savedMacros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val newMacroTitle = stringResource(R.string.macro_editor_new_title)
    val unnamedMacroLabel = stringResource(R.string.macro_unnamed)
    var isInitialized by remember { mutableStateOf(false) }
    var macroNotFound by remember { mutableStateOf(false) }
    var currentName by remember { mutableStateOf("") }
    var originalName by remember { mutableStateOf("") }
    val actions = remember { mutableStateListOf<MacroAction>() }
    val originalActions = remember { mutableStateListOf<MacroAction>() }

    // Dialog state
    var showActionDialog by remember { mutableStateOf(false) }
    var editingActionIndex by remember { mutableStateOf<Int?>(null) }
    var actionToEdit by remember { mutableStateOf<MacroAction?>(null) }
    var actionToDelete by remember { mutableStateOf<Int?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    LaunchedEffect(savedMacros) {
        if (!isInitialized) {
            if (macroName == "_new_") {
                currentName = newMacroTitle
                originalName = newMacroTitle
                isInitialized = true
            } else {
                val macro = savedMacros.find { it.name == macroName }
                if (macro != null) {
                    currentName = macro.name
                    originalName = macro.name
                    actions.clear()
                    actions.addAll(macro.actions)
                    originalActions.clear()
                    originalActions.addAll(macro.actions)
                    isInitialized = true
                } else {
                    // Saved macros are a StateFlow that starts with a sample:
                    // wait briefly before declaring the macro missing.
                    kotlinx.coroutines.delay(500)
                    if (savedMacros.none { it.name == macroName }) {
                        macroNotFound = true
                        isInitialized = true
                    }
                }
            }
        }
    }

    val isDirty = isInitialized && !macroNotFound &&
        (currentName != originalName || actions.toList() != originalActions.toList())

    BackHandler(enabled = isDirty) { showDiscardDialog = true }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (macroName == "_new_") R.string.macro_editor_new_title else R.string.macro_editor_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = { if (isDirty) showDiscardDialog = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            val finalName = currentName.trim().ifEmpty { unnamedMacroLabel }
                            val newMacro = Macro(name = finalName, actions = actions.toList())
                            viewModel.updateMacro(macroName, newMacro)
                            onBack()
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.save))
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { paddingValues ->
        if (!isInitialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (macroNotFound) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.SearchOff,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.macro_not_found), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.macro_not_found_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onBack) { Text(stringResource(R.string.back)) }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = currentName,
                        onValueChange = { currentName = it },
                        label = { Text(stringResource(R.string.macro_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Text(
                        text = stringResource(R.string.macro_actions_sequence, actions.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                if (actions.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(R.string.macro_no_actions),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(actions) { index, action ->
                        ActionCard(
                            index = index,
                            action = action,
                            totalActions = actions.size,
                            onEdit = {
                                editingActionIndex = index
                                actionToEdit = action
                                showActionDialog = true
                            },
                            onDelete = {
                                actionToDelete = index
                            },
                            onMoveUp = {
                                if (index > 0) {
                                    val temp = actions[index]
                                    actions[index] = actions[index - 1]
                                    actions[index - 1] = temp
                                }
                            },
                            onMoveDown = {
                                if (index < actions.size - 1) {
                                    val temp = actions[index]
                                    actions[index] = actions[index + 1]
                                    actions[index + 1] = temp
                                }
                            }
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            editingActionIndex = null
                            actionToEdit = null
                            showActionDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.macro_add_action), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showActionDialog) {
        ActionEditorDialog(
            action = actionToEdit,
            onDismiss = {
                showActionDialog = false
                editingActionIndex = null
                actionToEdit = null
            },
            onConfirm = { resultAction ->
                val idx = editingActionIndex
                if (idx != null) {
                    actions[idx] = resultAction
                } else {
                    actions.add(resultAction)
                }
                showActionDialog = false
                editingActionIndex = null
                actionToEdit = null
            }
        )
    }

    actionToDelete?.let { index ->
        AlertDialog(
            onDismissRequest = { actionToDelete = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.macro_delete_action_title)) },
            text = { Text(stringResource(R.string.macro_delete_action_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    if (index in actions.indices) actions.removeAt(index)
                    actionToDelete = null
                }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { actionToDelete = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text(stringResource(R.string.macro_discard_changes)) },
            text = { Text(stringResource(R.string.macro_discard_changes_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) {
                    Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text(stringResource(R.string.keep_editing)) }
            }
        )
    }
}

/**
 * Card representing a single action step in the Macro Editor Screen.
 * Shows action type, detailed step description, and controls to reorder, delete, or configure it.
 */
@Composable
fun ActionCard(
    index: Int,
    action: MacroAction,
    totalActions: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val icon = when (action) {
        is MacroAction.Tap -> Icons.Default.TouchApp
        is MacroAction.Swipe -> Icons.Default.Swipe
        is MacroAction.Wait -> Icons.Default.Timer
        is MacroAction.Key -> Icons.Default.Keyboard
        is MacroAction.Text -> Icons.Default.Abc
        is MacroAction.Paste -> Icons.Default.Abc
        is MacroAction.LaunchApp -> Icons.AutoMirrored.Filled.Launch
        is MacroAction.System -> Icons.Default.SettingsSystemDaydream
        is MacroAction.Scroll -> Icons.Default.Mouse
        else -> Icons.Default.Settings
    }

    val typeLabel = when (action) {
        is MacroAction.Tap -> stringResource(R.string.action_type_tap)
        is MacroAction.Swipe -> stringResource(R.string.action_type_swipe)
        is MacroAction.Wait -> stringResource(R.string.action_type_wait)
        is MacroAction.Key -> stringResource(R.string.action_type_key)
        is MacroAction.Text -> stringResource(R.string.action_type_text)
        is MacroAction.Paste -> stringResource(R.string.action_type_paste)
        is MacroAction.LaunchApp -> stringResource(R.string.action_type_launch)
        is MacroAction.System -> stringResource(R.string.action_type_system)
        is MacroAction.Scroll -> stringResource(R.string.action_type_scroll)
        else -> stringResource(R.string.action_type_other)
    }

    val description = when (action) {
        is MacroAction.Tap -> stringResource(R.string.action_tap_summary, (action.x * 100).toInt(), (action.y * 100).toInt())
        is MacroAction.Swipe -> stringResource(R.string.action_swipe_summary, (action.x1 * 100).toInt(), (action.y1 * 100).toInt(), (action.x2 * 100).toInt(), (action.y2 * 100).toInt(), action.durationMs)
        is MacroAction.Wait -> stringResource(R.string.action_wait_summary, action.ms)
        is MacroAction.Key -> stringResource(R.string.action_keycode_summary, action.keycode)
        is MacroAction.Text -> stringResource(R.string.action_text_summary, action.content)
        is MacroAction.Paste -> stringResource(R.string.action_paste_summary, action.content)
        is MacroAction.LaunchApp -> stringResource(R.string.action_package_summary, action.packageName)
        is MacroAction.System -> stringResource(R.string.action_system_summary, action.type)
        is MacroAction.Scroll -> stringResource(R.string.action_scroll_summary, (action.x * 100).toInt(), (action.y * 100).toInt(), action.hScroll, action.vScroll)
        else -> stringResource(R.string.action_custom_details)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMoveUp, enabled = index > 0) {
                    Icon(
                        Icons.Default.ArrowUpward,
                        contentDescription = stringResource(R.string.move_up),
                        modifier = Modifier.size(18.dp),
                        tint = if (index > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                    )
                }
                IconButton(onClick = onMoveDown, enabled = index < totalActions - 1) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = stringResource(R.string.move_down),
                        modifier = Modifier.size(18.dp),
                        tint = if (index < totalActions - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(R.string.edit_action),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.macro_delete_action),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

/**
 * Comprehensive Dialog to select and customize parameters of a specific MacroAction.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionEditorDialog(
    action: MacroAction?,
    onDismiss: () -> Unit,
    onConfirm: (MacroAction) -> Unit
) {
    var selectedType by remember {
        mutableStateOf(
            // Internal keys, not display text: the dialog branches on them.
            when (action) {
                is MacroAction.Tap -> "Tap"
                is MacroAction.Swipe -> "Swipe"
                is MacroAction.Wait -> "Wait"
                is MacroAction.Key -> "Key Press"
                is MacroAction.Text -> "Input Text"
                is MacroAction.Paste -> "Paste Text"
                is MacroAction.LaunchApp -> "Launch App"
                is MacroAction.System -> "System Action"
                is MacroAction.Scroll -> "Scroll"
                else -> "Tap"
            }
        )
    }

    // Input States
    var tapX by remember { mutableStateOf(if (action is MacroAction.Tap) action.x.toString() else "0.5") }
    var tapY by remember { mutableStateOf(if (action is MacroAction.Tap) action.y.toString() else "0.5") }

    var swipeX1 by remember { mutableStateOf(if (action is MacroAction.Swipe) action.x1.toString() else "0.2") }
    var swipeY1 by remember { mutableStateOf(if (action is MacroAction.Swipe) action.y1.toString() else "0.5") }
    var swipeX2 by remember { mutableStateOf(if (action is MacroAction.Swipe) action.x2.toString() else "0.8") }
    var swipeY2 by remember { mutableStateOf(if (action is MacroAction.Swipe) action.y2.toString() else "0.5") }
    var swipeDuration by remember { mutableStateOf(if (action is MacroAction.Swipe) action.durationMs.toString() else "300") }

    var waitMs by remember { mutableStateOf(if (action is MacroAction.Wait) action.ms.toString() else "1000") }

    var keyKeycode by remember { mutableStateOf(if (action is MacroAction.Key) action.keycode.toString() else "4") } // Default KEYCODE_BACK

    var textString by remember { mutableStateOf(if (action is MacroAction.Text) action.content else "") }
    var pasteString by remember { mutableStateOf(if (action is MacroAction.Paste) action.content else "") }

    var packageName by remember { mutableStateOf(if (action is MacroAction.LaunchApp) action.packageName else "com.android.settings") }

    var systemType by remember { mutableStateOf(if (action is MacroAction.System) action.type else "BACK") }

    var scrollX by remember { mutableStateOf(if (action is MacroAction.Scroll) action.x.toString() else "0.5") }
    var scrollY by remember { mutableStateOf(if (action is MacroAction.Scroll) action.y.toString() else "0.5") }
    var scrollH by remember { mutableStateOf(if (action is MacroAction.Scroll) action.hScroll.toString() else "0.0") }
    var scrollV by remember { mutableStateOf(if (action is MacroAction.Scroll) action.vScroll.toString() else "-1.0") }

    // Validation helpers
    fun validateFloat(value: String, min: Float = 0f, max: Float = 1f): Boolean {
        val parsed = value.toFloatOrNull() ?: return false
        return parsed in min..max
    }

    fun validateLong(value: String, min: Long = 1): Boolean {
        val parsed = value.toLongOrNull() ?: return false
        return parsed >= min
    }

    fun validateInt(value: String): Boolean {
        return value.toIntOrNull() != null
    }

    val isInputValid = when (selectedType) {
        "Tap" -> validateFloat(tapX) && validateFloat(tapY)
        "Swipe" -> validateFloat(swipeX1) && validateFloat(swipeY1) && validateFloat(swipeX2) && validateFloat(swipeY2) && validateLong(swipeDuration, 50)
        "Wait" -> validateLong(waitMs, 1)
        "Key Press" -> validateInt(keyKeycode)
        "Input Text" -> textString.isNotEmpty()
        "Paste Text" -> pasteString.isNotEmpty()
        "Launch App" -> packageName.isNotEmpty()
        "System Action" -> systemType.isNotEmpty()
        "Scroll" -> validateFloat(scrollX) && validateFloat(scrollY) && (scrollH.toFloatOrNull() != null) && (scrollV.toFloatOrNull() != null)
        else -> false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (action == null) R.string.action_add_title else R.string.action_edit_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.action_type_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                
                var showTypeDropdown by remember { mutableStateOf(false) }
                val types = listOf("Tap", "Swipe", "Wait", "Key Press", "Input Text", "Paste Text", "Launch App", "System Action", "Scroll")
                
                ExposedDropdownMenuBox(
                    expanded = showTypeDropdown,
                    onExpandedChange = { showTypeDropdown = !showTypeDropdown }
                ) {
                    OutlinedTextField(
                        readOnly = true,
                        value = selectedType,
                        onValueChange = {},
                        label = { Text(stringResource(R.string.action_select_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showTypeDropdown) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = showTypeDropdown,
                        onDismissRequest = { showTypeDropdown = false }
                    ) {
                        types.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(stringResource(actionTypeLabelRes(type))) },
                                onClick = {
                                    selectedType = type
                                    showTypeDropdown = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                when (selectedType) {
                    "Tap" -> {
                        OutlinedTextField(
                            value = tapX,
                            onValueChange = { tapX = it },
                            label = { Text(stringResource(R.string.field_normalized_x)) },
                            isError = !validateFloat(tapX),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tapY,
                            onValueChange = { tapY = it },
                            label = { Text(stringResource(R.string.field_normalized_y)) },
                            isError = !validateFloat(tapY),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Swipe" -> {
                        OutlinedTextField(
                            value = swipeX1,
                            onValueChange = { swipeX1 = it },
                            label = { Text(stringResource(R.string.field_start_x)) },
                            isError = !validateFloat(swipeX1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeY1,
                            onValueChange = { swipeY1 = it },
                            label = { Text(stringResource(R.string.field_start_y)) },
                            isError = !validateFloat(swipeY1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeX2,
                            onValueChange = { swipeX2 = it },
                            label = { Text(stringResource(R.string.field_end_x)) },
                            isError = !validateFloat(swipeX2),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeY2,
                            onValueChange = { swipeY2 = it },
                            label = { Text(stringResource(R.string.field_end_y)) },
                            isError = !validateFloat(swipeY2),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeDuration,
                            onValueChange = { swipeDuration = it },
                            label = { Text(stringResource(R.string.field_duration_ms)) },
                            isError = !validateLong(swipeDuration, 50),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Wait" -> {
                        OutlinedTextField(
                            value = waitMs,
                            onValueChange = { waitMs = it },
                            label = { Text(stringResource(R.string.field_duration_ms)) },
                            isError = !validateLong(waitMs, 1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Key Press" -> {
                        var showKeyDropdown by remember { mutableStateOf(false) }
                        val commonKeys = listOf(
                            "4" to stringResource(R.string.key_back),
                            "3" to stringResource(R.string.key_home),
                            "26" to stringResource(R.string.key_power),
                            "187" to stringResource(R.string.key_recents),
                            "24" to stringResource(R.string.key_volume_up),
                            "25" to stringResource(R.string.key_volume_down),
                            "66" to stringResource(R.string.key_enter),
                            "111" to stringResource(R.string.key_escape)
                        )

                        ExposedDropdownMenuBox(
                            expanded = showKeyDropdown,
                            onExpandedChange = { showKeyDropdown = !showKeyDropdown }
                        ) {
                            val currentKeyLabel = commonKeys.find { it.first == keyKeycode }?.second ?: stringResource(R.string.field_custom_keycode)
                            OutlinedTextField(
                                readOnly = true,
                                value = currentKeyLabel,
                                onValueChange = {},
                                label = { Text(stringResource(R.string.field_common_keys)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showKeyDropdown) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            )
                            ExposedDropdownMenu(
                                expanded = showKeyDropdown,
                                onDismissRequest = { showKeyDropdown = false }
                            ) {
                                commonKeys.forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            keyKeycode = code
                                            showKeyDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = keyKeycode,
                            onValueChange = { keyKeycode = it },
                            label = { Text(stringResource(R.string.field_android_keycode)) },
                            isError = !validateInt(keyKeycode),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Input Text" -> {
                        OutlinedTextField(
                            value = textString,
                            onValueChange = { textString = it },
                            label = { Text(stringResource(R.string.field_text_inject)) },
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Paste Text" -> {
                        OutlinedTextField(
                            value = pasteString,
                            onValueChange = { pasteString = it },
                            label = { Text(stringResource(R.string.field_text_paste)) },
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Launch App" -> {
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text(stringResource(R.string.field_package_name)) },

                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "System Action" -> {
                        var showSysDropdown by remember { mutableStateOf(false) }
                        val sysActions = listOf("BACK", "HOME", "RECENTS", "NOTIFICATION", "QUICK_SETTINGS", "COLLAPSE")
                        
                        ExposedDropdownMenuBox(
                            expanded = showSysDropdown,
                            onExpandedChange = { showSysDropdown = !showSysDropdown }
                        ) {
                            OutlinedTextField(
                                readOnly = true,
                                value = systemType,
                                onValueChange = {},
                                label = { Text(stringResource(R.string.field_system_action_type)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showSysDropdown) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            )
                            ExposedDropdownMenu(
                                expanded = showSysDropdown,
                                onDismissRequest = { showSysDropdown = false }
                            ) {
                                sysActions.forEach { act ->
                                    DropdownMenuItem(
                                        text = { Text(act) },
                                        onClick = {
                                            systemType = act
                                            showSysDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    "Scroll" -> {
                        OutlinedTextField(
                            value = scrollX,
                            onValueChange = { scrollX = it },
                            label = { Text(stringResource(R.string.field_normalized_x)) },
                            isError = !validateFloat(scrollX),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollY,
                            onValueChange = { scrollY = it },
                            label = { Text(stringResource(R.string.field_normalized_y)) },
                            isError = !validateFloat(scrollY),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollH,
                            onValueChange = { scrollH = it },
                            label = { Text(stringResource(R.string.field_horizontal_scroll)) },
                            isError = scrollH.toFloatOrNull() == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollV,
                            onValueChange = { scrollV = it },
                            label = { Text(stringResource(R.string.field_vertical_scroll)) },
                            isError = scrollV.toFloatOrNull() == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Explain why Confirm is disabled instead of only showing red outlines.
                if (!isInputValid) {
                    Text(
                        text = when (selectedType) {
                            "Tap" -> stringResource(R.string.validation_coordinates)
                            "Swipe" -> stringResource(R.string.validation_swipe)
                            "Wait" -> stringResource(R.string.validation_wait)
                            "Key Press" -> stringResource(R.string.validation_keycode)
                            "Input Text", "Paste Text" -> stringResource(R.string.validation_text)
                            "Launch App" -> stringResource(R.string.validation_package)
                            "Scroll" -> stringResource(R.string.validation_scroll)
                            else -> stringResource(R.string.validation_generic)
                        },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isInputValid) {
                        val resultAction = when (selectedType) {
                            "Tap" -> MacroAction.Tap(tapX.toFloat(), tapY.toFloat())
                            "Swipe" -> MacroAction.Swipe(swipeX1.toFloat(), swipeY1.toFloat(), swipeX2.toFloat(), swipeY2.toFloat(), swipeDuration.toLong())
                            "Wait" -> MacroAction.Wait(waitMs.toLong())
                            "Key Press" -> MacroAction.Key(keyKeycode.toInt())
                            "Input Text" -> MacroAction.Text(textString)
                            "Paste Text" -> MacroAction.Paste(pasteString)
                            "Launch App" -> MacroAction.LaunchApp(packageName)
                            "System Action" -> MacroAction.System(systemType)
                            "Scroll" -> MacroAction.Scroll(scrollX.toFloat(), scrollY.toFloat(), scrollH.toFloat(), scrollV.toFloat())
                            else -> throw IllegalStateException("Unknown type")
                        }
                        onConfirm(resultAction)
                    }
                },
                enabled = isInputValid
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
/** Maps an internal action type key to its localized label. */
private fun actionTypeLabelRes(type: String): Int = when (type) {
    "Tap" -> R.string.action_type_tap
    "Swipe" -> R.string.action_type_swipe
    "Wait" -> R.string.action_type_wait
    "Key Press" -> R.string.action_type_key
    "Input Text" -> R.string.action_type_text
    "Paste Text" -> R.string.action_type_paste
    "Launch App" -> R.string.action_type_launch
    "System Action" -> R.string.action_type_system
    "Scroll" -> R.string.action_type_scroll
    else -> R.string.action_type_other
}
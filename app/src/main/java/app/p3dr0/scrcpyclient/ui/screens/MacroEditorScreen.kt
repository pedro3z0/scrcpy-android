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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
                currentName = "New Macro"
                originalName = "New Macro"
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
                title = { Text(if (macroName == "_new_") "New Macro" else "Edit Macro") },
                navigationIcon = {
                    IconButton(onClick = { if (isDirty) showDiscardDialog = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            val finalName = currentName.trim().ifEmpty { "Unnamed Macro" }
                            val newMacro = Macro(name = finalName, actions = actions.toList())
                            viewModel.updateMacro(macroName, newMacro)
                            onBack()
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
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
                Text("Macro not found", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "It may have been deleted or renamed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onBack) { Text("Back") }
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
                        label = { Text("Macro Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Text(
                        text = "Actions Sequence (${actions.size})",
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
                                    "No actions added yet. Tap 'Add Action' below to start.",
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
                        Text("Add Action", fontWeight = FontWeight.Bold)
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
            title = { Text("Delete action?") },
            text = { Text("This action will be removed from the macro.") },
            confirmButton = {
                TextButton(onClick = {
                    if (index in actions.indices) actions.removeAt(index)
                    actionToDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { actionToDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text("Discard changes?") },
            text = { Text("Your edits to this macro will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep editing") }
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
        is MacroAction.Tap -> "Tap"
        is MacroAction.Swipe -> "Swipe"
        is MacroAction.Wait -> "Wait"
        is MacroAction.Key -> "Key Press"
        is MacroAction.Text -> "Input Text"
        is MacroAction.Paste -> "Paste Text"
        is MacroAction.LaunchApp -> "Launch App"
        is MacroAction.System -> "System Action"
        is MacroAction.Scroll -> "Scroll"
        else -> "Action"
    }

    val description = when (action) {
        is MacroAction.Tap -> "At (${(action.x * 100).toInt()}%, ${(action.y * 100).toInt()}%)"
        is MacroAction.Swipe -> "From (${(action.x1 * 100).toInt()}%, ${(action.y1 * 100).toInt()}%) to (${(action.x2 * 100).toInt()}%, ${(action.y2 * 100).toInt()}%) in ${action.durationMs}ms"
        is MacroAction.Wait -> "For ${action.ms}ms"
        is MacroAction.Key -> "Android Keycode ${action.keycode}"
        is MacroAction.Text -> "Type: \"${action.content}\""
        is MacroAction.Paste -> "Paste: \"${action.content}\""
        is MacroAction.LaunchApp -> "Package: ${action.packageName}"
        is MacroAction.System -> "Type: ${action.type}"
        is MacroAction.Scroll -> "At (${(action.x * 100).toInt()}%, ${(action.y * 100).toInt()}%) delta (${action.hScroll}, ${action.vScroll})"
        else -> "Custom action details"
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
                        contentDescription = "Move Up",
                        modifier = Modifier.size(18.dp),
                        tint = if (index > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                    )
                }
                IconButton(onClick = onMoveDown, enabled = index < totalActions - 1) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = "Move Down",
                        modifier = Modifier.size(18.dp),
                        tint = if (index < totalActions - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Edit Action",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete Action",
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
        title = { Text(if (action == null) "Add Action" else "Edit Action") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Action Type", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                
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
                        label = { Text("Select Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showTypeDropdown) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = showTypeDropdown,
                        onDismissRequest = { showTypeDropdown = false }
                    ) {
                        types.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type) },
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
                            label = { Text("Normalized X (0.0 to 1.0)") },
                            isError = !validateFloat(tapX),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tapY,
                            onValueChange = { tapY = it },
                            label = { Text("Normalized Y (0.0 to 1.0)") },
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
                            label = { Text("Start X (0.0 to 1.0)") },
                            isError = !validateFloat(swipeX1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeY1,
                            onValueChange = { swipeY1 = it },
                            label = { Text("Start Y (0.0 to 1.0)") },
                            isError = !validateFloat(swipeY1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeX2,
                            onValueChange = { swipeX2 = it },
                            label = { Text("End X (0.0 to 1.0)") },
                            isError = !validateFloat(swipeX2),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeY2,
                            onValueChange = { swipeY2 = it },
                            label = { Text("End Y (0.0 to 1.0)") },
                            isError = !validateFloat(swipeY2),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = swipeDuration,
                            onValueChange = { swipeDuration = it },
                            label = { Text("Duration (ms)") },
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
                            label = { Text("Duration (ms)") },
                            isError = !validateLong(waitMs, 1),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Key Press" -> {
                        var showKeyDropdown by remember { mutableStateOf(false) }
                        val commonKeys = listOf(
                            "4" to "Back (KEYCODE_BACK)",
                            "3" to "Home (KEYCODE_HOME)",
                            "26" to "Power (KEYCODE_POWER)",
                            "187" to "Recents (KEYCODE_APP_SWITCH)",
                            "24" to "Volume Up (KEYCODE_VOLUME_UP)",
                            "25" to "Volume Down (KEYCODE_VOLUME_DOWN)",
                            "66" to "Enter (KEYCODE_ENTER)",
                            "111" to "Escape (KEYCODE_ESCAPE)"
                        )

                        ExposedDropdownMenuBox(
                            expanded = showKeyDropdown,
                            onExpandedChange = { showKeyDropdown = !showKeyDropdown }
                        ) {
                            val currentKeyLabel = commonKeys.find { it.first == keyKeycode }?.second ?: "Custom Keycode"
                            OutlinedTextField(
                                readOnly = true,
                                value = currentKeyLabel,
                                onValueChange = {},
                                label = { Text("Common Keys") },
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
                            label = { Text("Android Keycode") },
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
                            label = { Text("Text content to inject") },
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Paste Text" -> {
                        OutlinedTextField(
                            value = pasteString,
                            onValueChange = { pasteString = it },
                            label = { Text("Text content to paste") },
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Launch App" -> {
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text("Android Package Name") },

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
                                label = { Text("System Action Type") },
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
                            label = { Text("Normalized X (0.0 to 1.0)") },
                            isError = !validateFloat(scrollX),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollY,
                            onValueChange = { scrollY = it },
                            label = { Text("Normalized Y (0.0 to 1.0)") },
                            isError = !validateFloat(scrollY),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollH,
                            onValueChange = { scrollH = it },
                            label = { Text("Horizontal Scroll (-1.0 to 1.0)") },
                            isError = scrollH.toFloatOrNull() == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = scrollV,
                            onValueChange = { scrollV = it },
                            label = { Text("Vertical Scroll (-1.0 to 1.0)") },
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
                            "Tap" -> "Coordinates must be between 0.0 and 1.0."
                            "Swipe" -> "Coordinates must be 0.0-1.0 and the duration at least 50 ms."
                            "Wait" -> "Wait time must be at least 1 ms."
                            "Key Press" -> "Enter a numeric Android key code."
                            "Input Text", "Paste Text" -> "Text cannot be empty."
                            "Launch App" -> "Package name cannot be empty."
                            "Scroll" -> "Position 0.0-1.0 and numeric scroll values."
                            else -> "Fill in the form to continue."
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
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}


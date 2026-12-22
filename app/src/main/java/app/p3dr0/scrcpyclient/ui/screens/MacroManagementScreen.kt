package app.p3dr0.scrcpyclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.data.model.Macro
import app.p3dr0.scrcpyclient.ui.viewmodel.MirrorViewModel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch

/**
 * Screen displaying the list of saved macros, providing options to run, delete, edit, or create them,
 * as well as importing/exporting macros via JSON backups.
 *
 * @param onBack Callback to navigate back to the previous screen.
 * @param onNavigateToEditMacro Callback to navigate to the macro editor screen.
 * @param viewModel The view model managing active scrcpy connections and macros.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroManagementScreen(
    onBack: () -> Unit,
    onNavigateToEditMacro: (String) -> Unit,
    viewModel: MirrorViewModel = hiltViewModel()
) {
    val savedMacros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var macroToDelete by remember { mutableStateOf<Macro?>(null) }

    val importFailedMessage = stringResource(R.string.macro_import_failed)
    val importedMessage = stringResource(R.string.macro_imported)
    val deletedMessage = stringResource(R.string.macro_deleted)
    // Template used from a coroutine (where stringResource cannot be called).
    val runningMacroTemplate = stringResource(R.string.macro_running, "%s")

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            viewModel.exportMacros { json ->
                context.contentResolver.openOutputStream(it)?.use { stream ->
                    stream.write(json.toByteArray())
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { stream ->
                    val json = stream.bufferedReader().readText()
                    viewModel.importMacros(json) { success ->
                        scope.launch {
                            snackbarHostState.showSnackbar(if (success) importedMessage else importFailedMessage)
                        }
                    }
                }
            } catch (e: Exception) {
                scope.launch { snackbarHostState.showSnackbar(importFailedMessage) }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.macro_management_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = stringResource(R.string.macro_import))
                    }
                    IconButton(onClick = { exportLauncher.launch("macros_backup.json") }) {
                        Icon(Icons.Default.FileDownload, contentDescription = stringResource(R.string.macro_export))
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigateToEditMacro("_new_") },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.macro_create)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (savedMacros.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.no_macros_saved),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.macro_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { onNavigateToEditMacro("_new_") }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.macro_create))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // No key by name: duplicate macro names are possible and would
                // crash the lazy list with a duplicate-key exception.
                items(savedMacros) { macro ->
                    MacroItem(
                        macro = macro,
                        onRun = {
                            viewModel.runMacro(macro)
                            scope.launch {
                                snackbarHostState.showSnackbar(runningMacroTemplate.format(macro.name))
                            }
                        },
                        onEdit = { onNavigateToEditMacro(macro.name) },
                        onDelete = { macroToDelete = macro }
                    )
                }
            }
        }
    }

    macroToDelete?.let { macro ->
        AlertDialog(
            onDismissRequest = { macroToDelete = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.macro_delete_title)) },
            text = { Text(stringResource(R.string.macro_delete_message, macro.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteMacro(macro)
                    macroToDelete = null
                    scope.launch { snackbarHostState.showSnackbar(deletedMessage) }
                }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { macroToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

/**
 * Individual item inside the macro list card.
 * Shows metadata indicators of types of actions in the macro, and quick actions to run, edit, or delete it.
 *
 * @param macro The macro data model to display.
 * @param onRun Callback triggered when clicking the Play button.
 * @param onEdit Callback triggered when clicking the Edit button.
 * @param onDelete Callback triggered when clicking the Delete button.
 */
@Composable
fun MacroItem(
    macro: Macro,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = macro.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val uniqueActions = macro.actions.map { it::class }.distinct()
                    uniqueActions.take(5).forEach { actionClass ->
                        val icon = when {
                            actionClass.java.simpleName.contains("Tap") -> Icons.Default.TouchApp
                            actionClass.java.simpleName.contains("Swipe") -> Icons.Default.Swipe
                            actionClass.java.simpleName.contains("Wait") -> Icons.Default.Timer
                            actionClass.java.simpleName.contains("Key") -> Icons.Default.Keyboard
                            actionClass.java.simpleName.contains("Text") || actionClass.java.simpleName.contains("Paste") -> Icons.Default.Abc
                            else -> Icons.Default.Settings
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp).padding(end = 4.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                    if (uniqueActions.size > 5) {
                        Text("+${uniqueActions.size - 5}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.macro_actions_count, macro.actions.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row {
                IconButton(onClick = onRun) {
                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.macro_run), tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.secondary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.macro_delete), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

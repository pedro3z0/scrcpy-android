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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
    val savedMacros by viewModel.savedMacros.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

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
            context.contentResolver.openInputStream(it)?.use { stream ->
                val json = stream.bufferedReader().readText()
                viewModel.importMacros(json)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Macro Management") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = "Import")
                    }
                    IconButton(onClick = { exportLauncher.launch("macros_backup.json") }) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Export")
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onNavigateToEditMacro("_new_") },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create Macro")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (savedMacros.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No macros saved yet", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(savedMacros) { macro ->
                    MacroItem(
                        macro = macro,
                        onRun = { 
                            viewModel.runMacro(macro)
                            scope.launch {
                                snackbarHostState.showSnackbar("Running macro: ${macro.name}")
                            }
                        },
                        onEdit = { onNavigateToEditMacro(macro.name) },
                        onDelete = { viewModel.deleteMacro(macro) }
                    )
                }
            }
        }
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
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${macro.actions.size} actions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row {
                IconButton(onClick = onRun) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Run", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.secondary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}


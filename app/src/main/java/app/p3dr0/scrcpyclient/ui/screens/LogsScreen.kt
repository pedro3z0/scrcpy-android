package app.p3dr0.scrcpyclient.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.p3dr0.scrcpyclient.util.DebugLog
import app.p3dr0.scrcpyclient.util.LogEntry
import app.p3dr0.scrcpyclient.util.LogLevel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen() {
    val entries by DebugLog.entries.collectAsStateWithLifecycle()
    var filterLevel by remember { mutableStateOf<LogLevel?>(null) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var autoScroll by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val filtered = remember(entries, filterLevel, searchQuery) {
        val level = filterLevel
        entries.filter { entry ->
            (level == null || entry.level.priority >= level.priority) &&
                (searchQuery.isBlank() ||
                    entry.message.contains(searchQuery, ignoreCase = true) ||
                    entry.tag.contains(searchQuery, ignoreCase = true))
        }
    }

    // Follow new entries only while the user is at the bottom of the list.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollForward) ->
                if (scrolling) autoScroll = !canScrollForward
            }
    }
    LaunchedEffect(filtered.size, autoScroll) {
        if (autoScroll && filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.size - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (!autoScroll && filtered.isNotEmpty()) {
                SmallFloatingActionButton(
                    onClick = {
                        autoScroll = true
                        scope.launch { listState.animateScrollToItem(filtered.size - 1) }
                    }
                ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Scroll to latest")
                }
            }
        },
        topBar = {
            TopAppBar(
                title = { 
                    val levelSuffix = filterLevel?.let { " (${it.name})" } ?: ""
                    Text("Logs$levelSuffix") 
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(
                            if (showSearch) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = if (showSearch) "Close search" else "Search logs"
                        )
                    }
                    Box {
                        IconButton(onClick = { showFilterMenu = true }) {
                            Icon(Icons.Default.FilterList, contentDescription = "Filter")
                        }
                        DropdownMenu(
                            expanded = showFilterMenu,
                            onDismissRequest = { showFilterMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All") },
                                onClick = { filterLevel = null; showFilterMenu = false }
                            )
                            LogLevel.entries.forEach { level ->
                                DropdownMenuItem(
                                    text = {
                                        Text("${level.label} (${level.name})", color = colorForLevel(level))
                                    },
                                    onClick = { filterLevel = level; showFilterMenu = false }
                                )
                            }
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("scrcpy-logs", DebugLog.exportAll())))
                            Toast.makeText(context, "Logs copied", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy All")
                    }
                    IconButton(onClick = { showClearDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Clear", tint = MaterialTheme.colorScheme.error)
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tag or message") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            filterLevel?.let {
                Text(
                    text = "Showing: ${it.name}+",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorForLevel(it),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            HorizontalDivider()

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "No log entries",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (searchQuery.isNotBlank() || filterLevel != null) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { searchQuery = ""; filterLevel = null }) {
                                Text("Reset filters")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(
                        count = filtered.size,
                        key = { index -> "${filtered[index].timestamp}_$index" }
                    ) { index ->
                        val entry = filtered[index]
                        LogEntryRow(
                            entry = entry,
                            onLongClick = {
                                val logText = buildString {
                                    append("${entry.tag}: ${entry.message}")
                                    entry.throwable?.let { t ->
                                        append("\n  ${t::class.simpleName}: ${t.message}")
                                    }
                                }
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("scrcpy-log-entry", logText)))
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                Toast.makeText(context, "Log entry copied", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null) },
            title = { Text("Clear all logs?") },
            text = { Text("All log entries will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    DebugLog.clear()
                    showClearDialog = false
                }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogEntryRow(
    entry: LogEntry,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = colorForLevel(entry.level).copy(alpha = 0.08f),
                shape = RoundedCornerShape(4.dp)
            )
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = entry.formattedTime,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = entry.level.label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = colorForLevel(entry.level),
            modifier = Modifier.width(12.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${entry.tag}: ${entry.message}",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 14.sp
            )
            entry.throwable?.let { t ->
                Text(
                    text = "  ${t::class.simpleName}: ${t.message}",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.error,
                    lineHeight = 13.sp
                )
            }
        }
    }
}

@Composable
private fun colorForLevel(level: LogLevel): Color {
    return when (level) {
        LogLevel.DEBUG -> Color(0xFF81C784)
        LogLevel.INFO -> Color(0xFF64B5F6)
        LogLevel.WARN -> Color(0xFFFFB74D)
        LogLevel.ERROR -> Color(0xFFE57373)
    }
}

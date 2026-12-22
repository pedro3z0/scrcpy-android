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
import androidx.compose.ui.res.stringResource
import app.p3dr0.scrcpyclient.R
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
    val logsCopiedMessage = stringResource(R.string.logs_copied)
    val entryCopiedMessage = stringResource(R.string.logs_entry_copied)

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
                    Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.logs_scroll_to_latest))
                }
            }
        },
        topBar = {
            TopAppBar(
                title = { 
                    val levelSuffix = filterLevel?.let { " (${it.name})" } ?: ""
                    Text(stringResource(R.string.logs_title) + levelSuffix) 
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(
                            if (showSearch) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(if (showSearch) R.string.logs_close_search else R.string.logs_search)
                        )
                    }
                    Box {
                        IconButton(onClick = { showFilterMenu = true }) {
                            Icon(Icons.Default.FilterList, contentDescription = stringResource(R.string.logs_filter))
                        }
                        DropdownMenu(
                            expanded = showFilterMenu,
                            onDismissRequest = { showFilterMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.logs_filter_all)) },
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
                            Toast.makeText(context, logsCopiedMessage, Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.logs_copy_all))
                    }
                    IconButton(onClick = { showClearDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.logs_clear), tint = MaterialTheme.colorScheme.error)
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
                    placeholder = { Text(stringResource(R.string.logs_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            filterLevel?.let {
                Text(
                    text = stringResource(R.string.logs_showing_level, it.name),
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
                            stringResource(R.string.logs_empty),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (searchQuery.isNotBlank() || filterLevel != null) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { searchQuery = ""; filterLevel = null }) {
                                Text(stringResource(R.string.logs_reset_filters))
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
                                Toast.makeText(context, entryCopiedMessage, Toast.LENGTH_SHORT).show()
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
            title = { Text(stringResource(R.string.logs_clear_title)) },
            text = { Text(stringResource(R.string.logs_clear_message)) },
            confirmButton = {
                TextButton(onClick = {
                    DebugLog.clear()
                    showClearDialog = false
                }) {
                    Text(stringResource(R.string.clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(stringResource(R.string.cancel)) }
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

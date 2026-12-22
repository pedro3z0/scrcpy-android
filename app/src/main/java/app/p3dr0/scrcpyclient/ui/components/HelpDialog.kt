package app.p3dr0.scrcpyclient.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

import app.p3dr0.scrcpyclient.R

data class ControlHelpItem(
    val icon: ImageVector,
    val title: String,
    val description: String
)

@Composable
fun HelpDialog(
    onDismiss: () -> Unit
) {
    val helpItems = listOf(
        ControlHelpItem(Icons.Default.PowerSettingsNew, stringResource(R.string.control_power), stringResource(R.string.control_power_desc)),
        @Suppress("DEPRECATION")
        ControlHelpItem(Icons.Filled.VolumeUp, stringResource(R.string.control_volume_up), stringResource(R.string.control_volume_up_desc)),
        @Suppress("DEPRECATION")
        ControlHelpItem(Icons.Filled.VolumeDown, stringResource(R.string.control_volume_down), stringResource(R.string.control_volume_down_desc)),
        ControlHelpItem(Icons.Default.Home, stringResource(R.string.control_home), stringResource(R.string.control_home_desc)),
        ControlHelpItem(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.control_back), stringResource(R.string.control_back_desc)),
        ControlHelpItem(Icons.Default.ViewCarousel, stringResource(R.string.control_recents), stringResource(R.string.control_recents_desc)),
        ControlHelpItem(Icons.Default.Notifications, stringResource(R.string.control_notifications), stringResource(R.string.control_notifications_desc)),
        ControlHelpItem(Icons.Default.Keyboard, stringResource(R.string.control_keyboard), stringResource(R.string.control_keyboard_desc)),
        ControlHelpItem(Icons.Default.ScreenRotation, stringResource(R.string.control_rotate), stringResource(R.string.control_rotate_desc)),
        ControlHelpItem(Icons.Default.FiberManualRecord, stringResource(R.string.control_record), stringResource(R.string.control_record_desc)),
        ControlHelpItem(Icons.Default.Close, stringResource(R.string.control_disconnect), stringResource(R.string.control_disconnect_desc)),
        ControlHelpItem(Icons.Default.Info, stringResource(R.string.control_help), stringResource(R.string.control_help_desc))
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.controls_guide)) },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(helpItems) { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.got_it))
            }
        }
    )
}


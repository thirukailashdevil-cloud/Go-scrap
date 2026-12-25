package com.zovial.goscrap.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.util.AppUpdateState

@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    onStartDownload: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onInstallNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        is AppUpdateState.Idle -> Unit

        is AppUpdateState.Available -> {
            AlertDialog(
                onDismissRequest = { if (!state.info.forceUpdate) onDismiss() },
                title = { Text("Update Available (v${state.info.latestVersionName})") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            state.info.releaseNotes.ifBlank {
                                "A newer version of GO SCRAP is available. Your login and messages stay intact."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = onStartDownload) {
                        Text("Update Now")
                    }
                },
                dismissButton = if (!state.info.forceUpdate) {
                    { TextButton(onClick = onDismiss) { Text("Later") } }
                } else {
                    null
                },
            )
        }

        is AppUpdateState.Downloading -> {
            val pct = (state.progress * 100).toInt()
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Downloading Update...") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Downloading GO SCRAP v${state.info.latestVersionName} ($pct%)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {},
            )
        }

        is AppUpdateState.NeedsInstallPermission -> {
            AlertDialog(
                onDismissRequest = { if (!state.info.forceUpdate) onDismiss() },
                title = { Text("Allow App Installs") },
                text = {
                    Text(
                        "The update is downloaded. Allow GO SCRAP to install updates in Android Settings, then return to complete the installation.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(onClick = onOpenPermissionSettings) {
                        Text("Open Settings")
                    }
                },
                dismissButton = if (!state.info.forceUpdate) {
                    { TextButton(onClick = onDismiss) { Text("Later") } }
                } else {
                    null
                },
            )
        }

        is AppUpdateState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = { if (!state.info.forceUpdate) onDismiss() },
                title = { Text("Ready to Install") },
                text = {
                    Text(
                        "GO SCRAP v${state.info.latestVersionName} is ready. Tap Install — your login, chats, and data will be kept.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(onClick = onInstallNow) {
                        Text("Install")
                    }
                },
                dismissButton = if (!state.info.forceUpdate) {
                    { TextButton(onClick = onDismiss) { Text("Later") } }
                } else {
                    null
                },
            )
        }

        is AppUpdateState.Failed -> {
            AlertDialog(
                onDismissRequest = { if (!state.info.forceUpdate) onDismiss() },
                title = { Text("Update Failed") },
                text = {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium)
                },
                confirmButton = {
                    Button(onClick = onStartDownload) {
                        Text("Retry")
                    }
                },
                dismissButton = if (!state.info.forceUpdate) {
                    { TextButton(onClick = onDismiss) { Text("Close") } }
                } else {
                    null
                },
            )
        }
    }
}

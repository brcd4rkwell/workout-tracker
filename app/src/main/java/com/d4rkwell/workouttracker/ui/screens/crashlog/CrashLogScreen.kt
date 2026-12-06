package com.d4rkwell.workouttracker.ui.screens.crashlog

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.d4rkwell.workouttracker.crashlog.CrashLogger
import com.d4rkwell.workouttracker.ui.components.ConfirmDialog
import com.d4rkwell.workouttracker.ui.components.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var logText by remember { mutableStateOf(CrashLogger.readLog(context)) }
    var showClearConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crash Log") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (logText.isNotBlank()) {
                        IconButton(onClick = {
                            shareLog(context, logText)
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share crash log")
                        }
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Clear crash log")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (logText.isBlank()) {
            EmptyState(
                title = "No crashes recorded",
                subtitle = "If the app ever closes unexpectedly, the details will show up here automatically — nothing to set up.",
                modifier = Modifier.padding(padding).fillMaxSize()
            )
        } else {
            SelectionContainer {
                Text(
                    logText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "Clear crash log?",
            message = "This permanently deletes the recorded crash history from this device.",
            confirmLabel = "Clear",
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                CrashLogger.clearLog(context)
                logText = ""
                showClearConfirm = false
            }
        )
    }
}

private fun shareLog(context: android.content.Context, logText: String) {
    try {
        val file = CrashLogger.getLogFile(context)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Workout Tracker crash log")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share crash log"))
    } catch (_: Exception) {
        // Sharing failed (e.g. no FileProvider configured) — the log is
        // still fully visible and selectable on screen either way, so
        // nothing is lost; just silently skip the share attempt.
    }
}

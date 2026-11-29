package com.torapp.ui.screens

import com.torapp.data.EngineLog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.torapp.R
import com.torapp.data.CrashLog
import com.torapp.i18n.str

private fun share(context: Context, report: String, subject: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, report)
    try {
        context.startActivity(Intent.createChooser(send, subject))
    } catch (_: ActivityNotFoundException) {
        // Nothing can receive text; the report can still be read on screen.
    }
}

/** The whole report, so the user sees what they would be sharing. */
@Composable
private fun CrashDialog(
    report: String,
    onDismiss: () -> Unit,
    title: String = str(R.string.crash_report),
    note: String = str(R.string.crash_report_privacy),
    shareLabel: String = str(R.string.share_report),
    subject: String = str(R.string.crash_report_subject),
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(note, style = MaterialTheme.typography.bodySmall)
                SelectionContainer {
                    Text(
                        report,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { share(context, report, subject) }) { Text(shareLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.close)) }
        },
    )
}

/** Shown once after the app has closed unexpectedly. */
@Composable
fun CrashPrompt() {
    val context = LocalContext.current
    var report by remember {
        mutableStateOf(if (CrashLog.hasNew(context)) CrashLog.read(context) else null)
    }
    report?.let {
        CrashDialog(it, onDismiss = {
            CrashLog.markSeen(context)
            report = null
        })
    }
}

/** The settings entry for reading or removing the last report. */
@Composable
fun CrashReportRow() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.read(context)) }
    var open by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf<String?>(null) }
    OutlinedButton(onClick = { log = EngineLog.tail() ?: str(R.string.engine_log_empty) }) {
        Text(str(R.string.view_engine_log))
    }
    log?.let {
        CrashDialog(
            report = it,
            onDismiss = { log = null },
            title = str(R.string.engine_log),
            note = str(R.string.engine_log_privacy),
            shareLabel = str(R.string.share_log),
            subject = str(R.string.engine_log_subject),
        )
    }
    val current = report
    if (current == null) {
        Text(
            str(R.string.no_crash_report),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { open = true }) { Text(str(R.string.view_crash_report)) }
        TextButton(onClick = {
            CrashLog.delete(context)
            report = null
        }) { Text(str(R.string.delete_report)) }
    }
    if (open) {
        CrashDialog(current, onDismiss = {
            CrashLog.markSeen(context)
            open = false
        })
    }
}

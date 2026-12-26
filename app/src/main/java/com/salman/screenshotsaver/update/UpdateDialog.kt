package com.salman.screenshotsaver.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.salman.screenshotsaver.BuildConfig
import kotlinx.coroutines.launch

@Composable
fun UpdateDialog(onClose: () -> Unit) {
    val state by Updater.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val close = {
        if (state !is Updater.State.Available && state !is Updater.State.Downloading) {
            Updater.reset()
        }
        onClose()
    }

    when (val s = state) {
        Updater.State.Idle -> Unit

        Updater.State.Checking -> AlertDialog(
            onDismissRequest = close,
            confirmButton = {},
            title = { Text("در حال بررسی آپدیت") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("لطفاً صبر کنید...")
                }
            }
        )

        Updater.State.UpToDate -> AlertDialog(
            onDismissRequest = close,
            confirmButton = {
                Button(onClick = close) { Text("باشه") }
            },
            title = { Text("به‌روز هستید") },
            text = { Text("شما آخرین نسخه (${BuildConfig.VERSION_NAME}) را دارید.") }
        )

        is Updater.State.Available -> AlertDialog(
            onDismissRequest = close,
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { Updater.downloadAndInstall(context, s.release) }
                    }
                ) {
                    Text("دانلود و نصب")
                }
            },
            dismissButton = {
                TextButton(onClick = close) { Text("بعداً") }
            },
            title = { Text("نسخه جدید: ${s.release.name}") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "نسخه فعلی: ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (s.release.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(s.release.notes)
                    }
                }
            }
        )

        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("در حال دانلود آپدیت...") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { s.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${(s.progress * 100).toInt()}%")
                }
            }
        )

        is Updater.State.Failed -> AlertDialog(
            onDismissRequest = close,
            confirmButton = {
                Button(onClick = close) { Text("باشه") }
            },
            title = { Text("خطا در آپدیت") },
            text = { Text(s.message) }
        )
    }
}

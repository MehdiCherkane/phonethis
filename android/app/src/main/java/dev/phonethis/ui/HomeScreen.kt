package dev.phonethis.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phonethis.PhoneThisApp
import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.DownloadJob
import dev.phonethis.jobs.JobStatus
import dev.phonethis.service.ReceiverService
import dev.phonethis.service.ReceiverState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val graph = (context.applicationContext as PhoneThisApp).graph
    val state by graph.receiverState.collectAsStateWithLifecycle()
    val jobs by graph.jobStore.jobs.collectAsStateWithLifecycle()

    val startReceiver = {
        ContextCompat.startForegroundService(
            context,
            Intent(context, ReceiverService::class.java).setAction(ReceiverService.ACTION_START),
        )
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { startReceiver() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("PhoneThis") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Ready to receive", style = MaterialTheme.typography.titleMedium)
                        Switch(
                            checked = state is ReceiverState.Starting || state is ReceiverState.Ready,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        startReceiver()
                                    }
                                } else {
                                    context.stopService(Intent(context, ReceiverService::class.java))
                                }
                            },
                        )
                    }
                    when (val current = state) {
                        ReceiverState.Stopped -> Text("Turn on to accept downloads from your computer on this Wi-Fi.")
                        ReceiverState.Starting -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Starting downloader…")
                        }
                        is ReceiverState.Ready -> {
                            Text("On your computer: right-click a video link and choose Send to phone.")
                            val code = PairingCode.format(current.ip, current.port, graph.token)
                            Text(code, fontFamily = FontFamily.Monospace)
                            Button(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("PhoneThis pairing code", code))
                                Toast.makeText(context, "Pairing code copied", Toast.LENGTH_SHORT).show()
                            }) { Text("Copy") }
                            Text(
                                "Paste this into the PhoneThis extension options. Both devices must be on the same Wi-Fi.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        is ReceiverState.Error -> {
                            Text(current.message)
                            Text("Fix the issue, then turn the switch on again.")
                        }
                    }
                }
            }

            Text("Downloads", style = MaterialTheme.typography.titleMedium)
            if (jobs.isEmpty()) {
                Text("Nothing yet.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    jobs.forEach { job -> JobRow(job) }
                }
            }
        }
    }
}

@Composable
private fun JobRow(job: DownloadJob) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(job.request.label, style = MaterialTheme.typography.bodyLarge)
            when (job.status) {
                JobStatus.QUEUED -> Text("Queued")
                JobStatus.RUNNING -> {
                    LinearProgressIndicator(
                        progress = { (job.progress?.percent ?: 0) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("${job.progress?.percent ?: 0}%")
                }
                JobStatus.DONE -> Text("Saved: ${job.fileName}")
                JobStatus.FAILED -> Text("Failed: ${job.error}")
            }
        }
    }
}

package dev.phonethis.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phonethis.PhoneThisApp
import dev.phonethis.R
import dev.phonethis.data.PairingCode
import dev.phonethis.jobs.DownloadJob
import dev.phonethis.jobs.Formatting
import dev.phonethis.jobs.JobStatus
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.SaverRules
import dev.phonethis.service.ReceiverService
import dev.phonethis.service.ReceiverState

private enum class AppTab(val label: String, val icon: Int, val subtitle: String) {
    VIDEOS("Videos", R.drawable.ic_movie, "Save videos for offline watching"),
    AUDIO("Audio", R.drawable.ic_music, "Save music for offline listening"),
    SETTINGS("Settings", R.drawable.ic_settings, "Storage, info and future preferences"),
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val graph = (context.applicationContext as PhoneThisApp).graph
    val state by graph.receiverState.collectAsStateWithLifecycle()
    val jobs by graph.jobStore.jobs.collectAsStateWithLifecycle()
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = AppTab.entries[selectedIndex]

    val startReceiver = {
        ContextCompat.startForegroundService(
            context,
            Intent(context, ReceiverService::class.java).setAction(ReceiverService.ACTION_START),
        )
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { startReceiver() }
    val onReceiverToggle: (Boolean) -> Unit = { checked ->
        if (checked) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startReceiver()
            }
        } else {
            context.stopService(Intent(context, ReceiverService::class.java))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PhoneThisHeader(selectedTab) },
        bottomBar = {
            PhoneThisNavigationBar(
                selectedIndex = selectedIndex,
                onSelect = { selectedIndex = it },
            )
        },
    ) { padding ->
        when (selectedTab) {
            AppTab.VIDEOS -> DownloadsSection(
                tab = selectedTab,
                format = OutputFormat.MP4,
                state = state,
                jobs = jobs,
                token = graph.token,
                onToggleReceiver = onReceiverToggle,
                modifier = Modifier.padding(padding),
            )
            AppTab.AUDIO -> DownloadsSection(
                tab = selectedTab,
                format = OutputFormat.MP3,
                state = state,
                jobs = jobs,
                token = graph.token,
                onToggleReceiver = onReceiverToggle,
                modifier = Modifier.padding(padding),
            )
            AppTab.SETTINGS -> SettingsSection(
                modifier = Modifier.padding(padding),
                versionName = remember(context) { appVersion(context) },
            )
        }
    }
}

@Composable
private fun PhoneThisHeader(tab: AppTab) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF111318), Color(0xFF23262E)),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                color = Color(0xFFFF5A1F).copy(alpha = 0.18f),
                radius = size.height * 1.5f,
                center = Offset(size.width - size.height * 0.1f, size.height * 0.35f),
            )
            drawCircle(
                color = Color(0xFFFF5A1F).copy(alpha = 0.10f),
                radius = size.height * 0.75f,
                center = Offset(size.width - size.height * 1.1f, size.height * 1.0f),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_logo_mark),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PhoneThis",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Text(
                    text = tab.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC3C7D1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PhoneThisNavigationBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
        ) {
            AppTab.entries.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    icon = {
                        Icon(
                            painter = painterResource(tab.icon),
                            contentDescription = null,
                        )
                    },
                    label = { Text(tab.label) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun DownloadsSection(
    tab: AppTab,
    format: OutputFormat,
    state: ReceiverState,
    jobs: List<DownloadJob>,
    token: String,
    onToggleReceiver: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val visibleJobs = jobs
        .filter { it.request.format == format }
        .sortedWith(
            compareBy<DownloadJob> {
                when (it.status) {
                    JobStatus.RUNNING -> 0
                    JobStatus.QUEUED -> 1
                    JobStatus.DONE, JobStatus.FAILED -> 2
                }
            }.thenByDescending { it.id },
        )
    val folder = if (format == OutputFormat.MP3) "Music/PhoneThis" else "Movies/PhoneThis"
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ReceiverCard(state = state, token = token, onToggleReceiver = onToggleReceiver)
        SectionHeading(
            title = tab.label,
            subtitle = "Saved to $folder · tap a finished card to play",
            count = visibleJobs.size,
        )
        if (visibleJobs.isEmpty()) {
            EmptyDownloads(format)
        } else {
            visibleJobs.forEach { job ->
                DownloadCard(job = job, onOpen = { openSavedMedia(context, job) })
            }
        }
    }
}

@Composable
private fun ReceiverCard(
    state: ReceiverState,
    token: String,
    onToggleReceiver: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val checked = state is ReceiverState.Starting || state is ReceiverState.Ready
    val title = when (state) {
        ReceiverState.Stopped -> "Receiver off"
        ReceiverState.Starting -> "Starting receiver"
        is ReceiverState.Ready -> "Ready to receive"
        is ReceiverState.Error -> "Couldn't start receiver"
    }
    val status = when (state) {
        ReceiverState.Stopped -> "Off"
        ReceiverState.Starting -> "Starting…"
        is ReceiverState.Ready -> "On"
        is ReceiverState.Error -> "Needs attention"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = when (state) {
                            is ReceiverState.Ready -> MaterialTheme.colorScheme.primary
                            is ReceiverState.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Switch(checked = checked, onCheckedChange = onToggleReceiver)
            }
            when (val current = state) {
                ReceiverState.Stopped -> Text(
                    text = "Turn on to accept downloads from your computer on this Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ReceiverState.Starting -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Starting downloader…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is ReceiverState.Ready -> {
                    Text(
                        text = "On your computer, right-click a video link and choose Send to phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val code = PairingCode.format(current.ip, current.port, token)
                    val displayCode = code.split("#", limit = 2).let { parts ->
                        if (parts.size == 2) "${parts[0]}#\n${parts[1]}" else code
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Pairing code",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = displayCode,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("PhoneThis pairing code", code))
                            Toast.makeText(context, "Pairing code copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Copy pairing code")
                    }
                    Text(
                        text = "Paste it into the PhoneThis extension on your computer. Both devices must be on the same Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is ReceiverState.Error -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = current.message,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Text(
                        text = "Fix the issue, then turn the switch on again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String, count: Int? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (count != null && count > 0) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    text = count.toString(),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun EmptyDownloads(format: OutputFormat) {
    val isAudio = format == OutputFormat.MP3
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (isAudio) R.drawable.ic_music else R.drawable.ic_movie),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = if (isAudio) "No audio yet" else "No videos yet",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = if (isAudio) {
                    "Right-click a link in Brave and choose Send to phone → Audio (MP3)."
                } else {
                    "Right-click a link in Brave and choose Send to phone → Video (720p), Video (1080p), or Video (Best)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DownloadCard(job: DownloadJob, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val borderColor = when (job.status) {
        JobStatus.RUNNING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val elevation = CardDefaults.cardElevation(
        defaultElevation = if (job.status == JobStatus.RUNNING) 2.dp else 1.dp,
    )
    if (job.status == JobStatus.DONE && !job.request.playlist) {
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            colors = colors,
            elevation = elevation,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                DoneJobRow(job)
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            colors = colors,
            elevation = elevation,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (job.status) {
                    JobStatus.QUEUED -> QueuedJobRow(job)
                    JobStatus.RUNNING -> RunningJob(job)
                    JobStatus.FAILED -> FailedJobRow(job)
                    JobStatus.DONE -> DoneJobRow(job)
                }
            }
        }
    }
}

@Composable
private fun RunningJob(job: DownloadJob) {
    val progress = job.progress
    val isPlaylist = job.request.playlist
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            JobBadge(job)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (isPlaylist) job.title ?: "Full playlist" else job.request.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isPlaylist) {
                        "${job.itemIndex ?: 0} of ${job.itemCount ?: 0} · ${job.request.label}"
                    } else {
                        "Downloading"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = Formatting.percentLabel(progress?.percent),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (isPlaylist && !job.itemTitle.isNullOrBlank()) {
            Text(
                text = job.itemTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        JobProgressBar(progress?.percent)
        Text(
            text = Formatting.progressDetails(progress).ifEmpty { "Starting download…" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun JobProgressBar(percent: Int?) {
    val shape = RoundedCornerShape(50)
    val modifier = Modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(shape)
    val color = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.primaryContainer
    if (percent == null) {
        LinearProgressIndicator(
            modifier = modifier,
            color = color,
            trackColor = trackColor,
        )
    } else {
        LinearProgressIndicator(
            progress = { percent.coerceIn(0, 100) / 100f },
            modifier = modifier,
            color = color,
            trackColor = trackColor,
        )
    }
}

@Composable
private fun QueuedJobRow(job: DownloadJob) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JobBadge(job)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = job.request.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (job.request.playlist) "Full playlist · Waiting in queue" else "Waiting in queue",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = "Queued",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DoneJobRow(job: DownloadJob) {
    val isPlaylist = job.request.playlist
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JobBadge(job)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (isPlaylist) job.title ?: "Full playlist" else job.request.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isPlaylist) {
                val folder = if (job.request.format == OutputFormat.MP3) "Music/PhoneThis" else "Movies/PhoneThis"
                Text(
                    text = buildString {
                        append("${job.savedCount} saved")
                        if (job.failedCount > 0) append(" · ${job.failedCount} failed")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Saved to $folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = job.fileName ?: "Saved file",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Tap to play",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (!isPlaylist) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun FailedJobRow(job: DownloadJob) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JobBadge(job, isError = true)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = if (job.request.playlist) job.title ?: "Full playlist" else job.request.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Download failed",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = job.error ?: "Something went wrong.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (job.request.playlist && (job.savedCount > 0 || job.failedCount > 0)) {
                Text(
                    text = "${job.savedCount} saved · ${job.failedCount} failed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun JobBadge(job: DownloadJob, isError: Boolean = false) {
    val thumbnail = remember(job.thumbnailPath) {
        job.thumbnailPath?.let { path -> BitmapFactory.decodeFile(path)?.asImageBitmap() }
    }
    if (thumbnail != null) {
        Image(
            bitmap = thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
    } else {
        FormatBadge(job.request.format, isError)
    }
}

@Composable
private fun FormatBadge(format: OutputFormat, isError: Boolean = false) {
    val isAudio = format == OutputFormat.MP3
    val background = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isAudio -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val tint = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isAudio -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    IconBadge(
        iconRes = if (isAudio) R.drawable.ic_music else R.drawable.ic_movie,
        background = background,
        tint = tint,
    )
}

@Composable
private fun IconBadge(iconRes: Int, background: Color, tint: Color) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun SettingsSection(modifier: Modifier = Modifier, versionName: String) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeading(
            title = "Settings",
            subtitle = "Preferences and saved file locations",
        )
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    iconRes = R.drawable.ic_settings,
                    background = MaterialTheme.colorScheme.primaryContainer,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("More settings coming soon", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Download and playback options will live here later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            text = "Saved files",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        SettingsCard {
            SavedFolderRow(
                iconRes = R.drawable.ic_movie,
                title = "Videos",
                path = "Movies/PhoneThis",
                background = MaterialTheme.colorScheme.primaryContainer,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            SavedFolderRow(
                iconRes = R.drawable.ic_music,
                title = "Audio",
                path = "Music/PhoneThis",
                background = MaterialTheme.colorScheme.secondaryContainer,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Text(
            text = "About",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        SettingsCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "PhoneThis",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = "Version $versionName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Personal LAN downloader. Saves files on this phone and works only on your home Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun SavedFolderRow(
    iconRes: Int,
    title: String,
    path: String,
    background: Color,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(iconRes = iconRes, background = background, tint = tint)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun openSavedMedia(context: Context, job: DownloadJob) {
    val mediaUri = job.mediaUri?.takeIf { it.isNotBlank() }
    if (mediaUri == null) {
        Toast.makeText(
            context,
            "Saved location is unavailable. Open the file from your files app.",
            Toast.LENGTH_LONG,
        ).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(
            Uri.parse(mediaUri),
            SaverRules.mimeTypeFor(job.fileName.orEmpty(), job.request.format),
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app on this phone can play this file.", Toast.LENGTH_SHORT).show()
    }
}

private fun appVersion(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: "0.1.0"

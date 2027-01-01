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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.phonethis.jobs.DownloadJob
import dev.phonethis.jobs.Formatting
import dev.phonethis.jobs.JobStatus
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.SaverRules
import dev.phonethis.jobs.StartupTiming
import dev.phonethis.jobs.VideoQuality
import dev.phonethis.net.PairedDevices
import dev.phonethis.service.ReceiverService
import dev.phonethis.service.ReceiverState
import dev.phonethis.updates.AppUpdates
import kotlinx.coroutines.launch

private enum class AppTab(val label: String, val icon: Int, val subtitle: String) {
    VIDEOS("Videos", R.drawable.ic_movie, "Save videos for offline watching"),
    AUDIO("Audio", R.drawable.ic_music, "Save music for offline listening"),
    SETTINGS("Settings", R.drawable.ic_settings, "Connection and storage"),
}

@Composable
fun HomeScreen(incoming: Intent?, onHandled: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PhoneThisApp
    val graph = app.graph
    val update by app.updates.state.collectAsStateWithLifecycle()
    val state by graph.receiverState.collectAsStateWithLifecycle()
    val relayCode by graph.relayCode.collectAsStateWithLifecycle()
    val jobs by graph.jobStore.jobs.collectAsStateWithLifecycle()
    val lastStartup by graph.lastStartup.collectAsStateWithLifecycle()
    var selectedIndex by rememberSaveable { mutableIntStateOf(AppTab.VIDEOS.ordinal) }
    val selectedTab = AppTab.entries[selectedIndex]

    var sharedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var shareQuality by rememberSaveable { mutableStateOf(VideoQuality.BEST) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(incoming) {
        if (incoming == null) return@LaunchedEffect
        when (incoming.action) {
            Intent.ACTION_SEND -> {
                shareQuality = VideoQuality.BEST
                sharedUrl = incoming.sharedUrl()
                if (sharedUrl == null) {
                    Toast.makeText(context, "Share one public video or audio link.", Toast.LENGTH_LONG).show()
                }
            }
            AppUpdates.OPEN_UPDATES -> {
                sharedUrl = null
                selectedIndex = AppTab.SETTINGS.ordinal
            }
        }
        onHandled()
    }

    sharedUrl?.let { url ->
        ShareDownloadSheet(
            url = url,
            quality = shareQuality,
            onQualityChange = { shareQuality = it },
            onDismiss = { if (sharedUrl == url) sharedUrl = null },
            onDownload = { request ->
                if (sharedUrl == url && context.enqueueOnPhone(request)) {
                    sharedUrl = null
                    selectedIndex = when (request.format) {
                        OutputFormat.MP4 -> AppTab.VIDEOS.ordinal
                        OutputFormat.MP3 -> AppTab.AUDIO.ordinal
                    }
                    scope.launch { scroll.scrollTo(0) }
                }
            },
        )
    }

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
            context.startService(Intent(context, ReceiverService::class.java).setAction(ReceiverService.ACTION_STOP))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PhoneThisHeader(selectedTab) },
        bottomBar = {
            PhoneThisNavigationBar(
                selectedIndex = selectedIndex,
                updateAvailable = update.release != null,
                onSelect = { selectedIndex = it },
            )
        },
    ) { padding ->
        when (selectedTab) {
            AppTab.VIDEOS, AppTab.AUDIO -> DownloadsSection(
                tab = selectedTab,
                scroll = scroll,
                format = if (selectedTab == AppTab.VIDEOS) OutputFormat.MP4 else OutputFormat.MP3,
                state = state,
                jobs = jobs,
                remote = relayCode.isNotEmpty(),
                onToggleReceiver = onReceiverToggle,
                modifier = Modifier.padding(padding),
            )
            AppTab.SETTINGS -> SettingsSection(
                lastStartup = lastStartup,
                relayCode = relayCode,
                editable = state is ReceiverState.Stopped || state is ReceiverState.Error,
                saveCode = graph::saveRelayCode,
                resetLanKey = graph::resetLanKey,
                pairedDevices = graph.pairedDevices,
                startReceiving = {
                    selectedIndex = AppTab.VIDEOS.ordinal
                    onReceiverToggle(true)
                },
                modifier = Modifier.padding(padding),
                updateAvailable = update.release != null,
                unfinished = jobs.any { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED || it.status == JobStatus.PAUSED },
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
private fun PhoneThisNavigationBar(selectedIndex: Int, updateAvailable: Boolean, onSelect: (Int) -> Unit) {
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
                        BadgedBox(badge = {
                            if (updateAvailable && tab == AppTab.SETTINGS) Badge()
                        }) {
                            Icon(
                                painter = painterResource(tab.icon),
                                contentDescription = null,
                            )
                        }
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
    scroll: ScrollState,
    tab: AppTab,
    format: OutputFormat,
    state: ReceiverState,
    jobs: List<DownloadJob>,
    remote: Boolean,
    onToggleReceiver: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val graph = (context.applicationContext as PhoneThisApp).graph
    val visibleJobs = jobs
        .filter { it.request.format == format }
        .sortedWith(
            compareBy<DownloadJob> {
                when (it.status) {
                    JobStatus.RUNNING -> 0
                    JobStatus.QUEUED -> 1
                    JobStatus.PAUSED -> 2
                    JobStatus.DONE, JobStatus.FAILED -> 3
                }
            }.thenByDescending { it.id },
        )
    val folder = if (format == OutputFormat.MP3) "Music/PhoneThis" else "Movies/PhoneThis"
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LinkDownload(format)
        ReceiverCard(state = state, remote = remote, onToggleReceiver = onToggleReceiver)
        SectionHeading(
            title = tab.label,
            subtitle = "Saved to $folder · tap a finished card to play",
            count = visibleJobs.size,
        )
        if (visibleJobs.isEmpty()) {
            EmptyDownloads(format)
        } else {
            visibleJobs.forEach { job ->
                DownloadCard(
                    job = job,
                    controlsEnabled = job.fromPhone || state is ReceiverState.Ready,
                    onOpen = { openSavedMedia(context, job) },
                    onControl = {
                        val changed = when {
                            job.canPause -> graph.downloads?.pause(job.id) ?: graph.jobStore.pause(job.id)
                            job.fromPhone -> {
                                context.queueOnPhone { store, limit -> store.requeue(job.id, limit) }
                                return@DownloadCard
                            }
                            else -> graph.downloads?.requeue(job.id)
                        }
                        if (changed != true) {
                            val message = if (job.canRetry) "Queue full. Try again later." else "Download status changed."
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ReceiverCard(
    state: ReceiverState,
    remote: Boolean,
    onToggleReceiver: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val checked = state is ReceiverState.Starting || state is ReceiverState.Ready
    val title = when (state) {
        ReceiverState.Stopped -> "Receiver off"
        ReceiverState.Starting -> "Starting receiver"
        is ReceiverState.Ready -> if (state.retry == null) "Ready to receive" else "Reconnecting to relay"
        is ReceiverState.Error -> "Couldn't start receiver"
    }
    val status = when (state) {
        ReceiverState.Stopped -> "Off"
        ReceiverState.Starting -> "Starting…"
        is ReceiverState.Ready -> state.status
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
                            is ReceiverState.Ready -> if (state.retry == null) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error
                            is ReceiverState.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Switch(checked = checked, onCheckedChange = onToggleReceiver)
            }
            when (val current = state) {
                ReceiverState.Stopped -> Text(
                    text = if (remote) "Turn on to collect links from the relay. Downloads may use mobile data."
                        else "Scan a QR code in Settings for internet pairing, or turn on to receive over local Wi-Fi.",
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
                    if (current.retry != null) {
                        Text(
                            text = "Your pairing is saved. PhoneThis will keep trying to collect queued links.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = current.retry, modifier = Modifier.fillMaxWidth()) {
                            Text("Retry now")
                        }
                        return@Column
                    }
                    Text(
                        text = "On your computer, right-click a video link and choose Send to phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (current.code == PairedDevices.SECURE) {
                        Text(
                            text = "Encrypted relay · Manage computers in Settings",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        val code = current.code
                        var revealed by remember(code) { mutableStateOf(false) }
                        val displayCode = if (revealed) code.replace("#", "#\n")
                            else code.substringBefore('#') + "#••••••"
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
                                Column {
                                    Text(
                                        text = displayCode,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    TextButton(onClick = { revealed = !revealed }) {
                                        Text(if (revealed) "Hide code" else "Show code")
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("PhoneThis pairing code", code)
                                clip.description.extras = android.os.PersistableBundle().apply {
                                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                                }
                                clipboard.setPrimaryClip(clip)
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
                            text = if (remote) "Use this private code in the extension to send links over the internet."
                                else "Paste it into the extension. Both devices must be on the same Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                    "Paste a link above to save an MP3, or send audio from your computer."
                } else {
                    "Paste a link above to save an MP4, or send a video from your computer."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DownloadCard(
    job: DownloadJob,
    controlsEnabled: Boolean,
    onOpen: () -> Unit,
    onControl: () -> Unit,
) {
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
                    JobStatus.RUNNING, JobStatus.PAUSED -> RunningJob(job)
                    JobStatus.FAILED -> FailedJobRow(job)
                    JobStatus.DONE -> DoneJobRow(job)
                }
                val action = when {
                    job.canPause -> "Pause"
                    job.status == JobStatus.PAUSED -> "Resume"
                    job.canRetry && job.savedCount > 0 -> "Retry remaining"
                    job.canRetry -> "Retry"
                    else -> null
                }
                if (action != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (controlsEnabled) job.request.url else "Turn on Ready to receive first.",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OutlinedButton(onClick = onControl, enabled = controlsEnabled) {
                            Text(action)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningJob(job: DownloadJob) {
    val paused = job.status == JobStatus.PAUSED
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
                    text = when {
                        paused -> "Paused"
                        isPlaylist && job.itemIndex != null -> "${job.itemIndex} of ${job.itemCount} · ${job.request.label}"
                        isPlaylist -> "Checking playlist…"
                        else -> "Downloading"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = if (paused && progress?.percent == null) "" else Formatting.percentLabel(progress?.percent),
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
        if (!paused || progress?.percent != null) JobProgressBar(progress?.percent)
        val detail = when {
            !paused -> Formatting.runningDetail(progress, job.stage)
            isPlaylist -> "${job.savedCount} saved · ${job.failedCount} failed"
            else -> Formatting.progressDetails(progress?.copy(speedBytesPerSec = null, etaSeconds = null))
        }
        if (detail.isNotEmpty()) Text(
            text = detail,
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
        job.thumbnailPath?.let { path ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            if (options.outWidth !in 1..8192 || options.outHeight !in 1..8192) return@let null
            options.inSampleSize = 1
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 256) {
                options.inSampleSize *= 2
            }
            BitmapFactory.decodeFile(path, options)?.asImageBitmap()
        }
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
private fun SettingsSection(
    lastStartup: StartupTiming?,
    relayCode: String,
    editable: Boolean,
    saveCode: (String) -> Unit,
    resetLanKey: () -> Boolean,
    pairedDevices: PairedDevices,
    startReceiving: () -> Unit,
    modifier: Modifier = Modifier,
    updateAvailable: Boolean,
    unfinished: Boolean,
) {
    // Keep the controls under the user's finger when a manual check finds an update.
    val updatesFirst = rememberSaveable { updateAvailable }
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
        if (updatesFirst) SettingsCard { UpdateSettings(editable, unfinished) }
        SettingsCard {
            PairingSettings(relayCode, editable, pairedDevices, saveCode, startReceiving, resetLanKey)
        }
        lastStartup?.let { timing ->
            fun seconds(ms: Long) = "%.1f s".format(ms / 1000.0)
            Text("Last download startup", style = MaterialTheme.typography.titleMedium)
            SettingsCard {
                Text("${seconds(timing.totalMs)} to first media data", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Host check ${seconds(timing.hostMs)} · Downloader ${seconds(timing.launchMs)}\n" +
                        "Checking video ${seconds(timing.extractMs)} · Preparing ${seconds(timing.prepareMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val mode = if (timing.standardLaunch) "Standard launch" else "Reusable downloader"
                Text(if (timing.attempts > 1) "$mode · Retried" else mode, style = MaterialTheme.typography.labelMedium)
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
        if (!updatesFirst) SettingsCard { UpdateSettings(editable, unfinished) }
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
    val type = SaverRules.mimeTypeFor(job.fileName.orEmpty())
    if (mediaUri == null || type == null) {
        Toast.makeText(
            context,
            "Saved location is unavailable. Open the file from your files app.",
            Toast.LENGTH_LONG,
        ).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(mediaUri), type)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app on this phone can play this file.", Toast.LENGTH_SHORT).show()
    }
}

package dev.phonethis.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.phonethis.PhoneThisApp
import dev.phonethis.jobs.DownloadCoordinator
import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.JobStore
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import dev.phonethis.jobs.pastedLink
import dev.phonethis.net.MAX_URL_LENGTH
import dev.phonethis.service.ReceiverService

// The URL stays in the in-memory queue. Starting the worker does not start a listener.
internal fun Context.queueOnPhone(add: (JobStore, Int) -> Boolean): Boolean {
    val store = (applicationContext as PhoneThisApp).graph.jobStore
    val started = runCatching {
        ContextCompat.startForegroundService(
            this, Intent(this, ReceiverService::class.java).setAction(ReceiverService.ACTION_DOWNLOAD),
        )
    }.getOrNull()
    val error = when {
        started == null -> "Couldn’t start the downloader. Try again."
        !add(store, DownloadCoordinator.DEFAULT_MAX_ACTIVE) -> "Queue full or download status changed."
        else -> return true
    }
    Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
    return false
}

internal fun Context.enqueueOnPhone(request: DownloadRequest) = queueOnPhone { store, limit ->
    store.enqueue(request, limit, fromPhone = true) != null
}

@Composable
internal fun LinkDownload(format: OutputFormat) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var quality by rememberSaveable { mutableStateOf(VideoQuality.BEST) }
    var playlist by rememberSaveable { mutableStateOf(false) }
    var pasteError by remember { mutableStateOf<String?>(null) }
    val request = remember(text, format, quality, playlist) { pastedLink(text, format, quality, playlist) }
    val invalid = text.isNotEmpty() && request == null
    val video = format == OutputFormat.MP4

    fun edit(value: String) {
        // Reject oversized clipboard contents before saving activity state. Never download a truncated URL.
        pasteError = if (value.length > MAX_URL_LENGTH) "Use a link up to $MAX_URL_LENGTH characters." else null
        text = if (pasteError == null) value else ""
        if (text.isBlank()) playlist = false
    }

    fun reset() {
        edit("")
        focus.clearFocus()
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = ::edit,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            singleLine = true,
            label = { Text(if (video) "Video link" else "Audio link") },
            placeholder = { Text("https://…") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            isError = invalid || pasteError != null,
            trailingIcon = {
                if (text.isNotEmpty()) {
                    TextButton(onClick = { reset() }) { Text("Clear") }
                } else {
                    TextButton(onClick = {
                        // Only read on an explicit tap. Never open a clipboard content URI.
                        val pasted = runCatching {
                            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                            val item = clip?.takeIf { it.itemCount == 1 }?.getItemAt(0)
                            (item?.text ?: item?.uri)?.toString()?.trim()
                        }.getOrNull().orEmpty()
                        edit(pasted)
                        if (pasted.isEmpty()) pasteError = "Copy one link first, then tap Paste."
                        focus.clearFocus()
                    }) { Text("Paste") }
                }
            },
        )
        if (invalid || pasteError != null) {
            Text(
                pasteError ?: "Enter one public link starting with https:// or http://.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (request != null) {
            if (video) {
                VideoQualityPicker(quality) { quality = it }
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(playlist, role = Role.Checkbox, onValueChange = { playlist = it }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(checked = playlist, onCheckedChange = null)
                Text("Full playlist", style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    if (text.isEmpty()) return@Button
                    if (context.enqueueOnPhone(request)) reset()
                },
            ) {
                Text(if (video) "Download MP4" else "Download MP3")
            }
        }
    }
}

@Composable
internal fun VideoQualityPicker(quality: VideoQuality, onSelect: (VideoQuality) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoQuality.entries.forEach { option ->
            FilterChip(
                selected = quality == option,
                onClick = { onSelect(option) },
                label = { Text(option.label) },
            )
        }
    }
}

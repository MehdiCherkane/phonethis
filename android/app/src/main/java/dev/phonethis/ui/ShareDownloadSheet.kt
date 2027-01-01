package dev.phonethis.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.phonethis.R
import dev.phonethis.jobs.DownloadRequest
import dev.phonethis.jobs.OutputFormat
import dev.phonethis.jobs.VideoQuality
import dev.phonethis.jobs.sharedLink

internal fun Intent.sharedUrl(): String? {
    if (action != Intent.ACTION_SEND || type != "text/plain") return null
    // Read only the text. Never open a share's attachment or follow a content URI.
    return runCatching { sharedLink(getCharSequenceExtra(Intent.EXTRA_TEXT)) }.getOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareDownloadSheet(
    url: String,
    quality: VideoQuality,
    onQualityChange: (VideoQuality) -> Unit,
    onDismiss: () -> Unit,
    onDownload: (DownloadRequest) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Save to this phone", style = MaterialTheme.typography.headlineSmall)
            Text(
                url,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Column {
                Text("Video quality", style = MaterialTheme.typography.labelLarge)
                VideoQualityPicker(quality, onQualityChange)
            }
            val button = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            val shape = RoundedCornerShape(16.dp)
            Button(
                onClick = { onDownload(DownloadRequest(url, OutputFormat.MP4, quality)) },
                modifier = button,
                shape = shape,
            ) {
                Icon(painterResource(R.drawable.ic_movie), contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Download MP4")
            }
            OutlinedButton(
                onClick = { onDownload(DownloadRequest(url, OutputFormat.MP3, VideoQuality.BEST)) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = button,
                shape = shape,
            ) {
                Icon(painterResource(R.drawable.ic_music), contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Download MP3")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

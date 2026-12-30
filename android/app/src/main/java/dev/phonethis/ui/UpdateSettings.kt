package dev.phonethis.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phonethis.PhoneThisApp
import dev.phonethis.updates.Action

@Composable
internal fun UpdateSettings(receiverOff: Boolean, unfinished: Boolean) {
    val context = LocalContext.current
    val updates = (context.applicationContext as PhoneThisApp).updates
    val state by updates.state.collectAsStateWithLifecycle()
    var enablingAuto by rememberSaveable { mutableStateOf(false) }

    fun installOrEnable() {
        if (enablingAuto) updates.setAutomatic(true) else updates.request(Action.INSTALL)
    }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) installOrEnable()
        else Toast.makeText(context, "Allow PhoneThis to install its updates to continue.", Toast.LENGTH_LONG).show()
    }
    fun requestAccess(auto: Boolean) {
        enablingAuto = auto
        if (context.packageManager.canRequestPackageInstalls()) installOrEnable()
        else runCatching {
            access.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }.onFailure {
            Toast.makeText(context, "Open Android settings and allow installs from PhoneThis.", Toast.LENGTH_LONG).show()
        }
    }

    val release = state.release
    Text("App updates", style = MaterialTheme.typography.titleMedium)
    Text("PhoneThis ${state.installed}", style = MaterialTheme.typography.bodySmall)
    if (release != null) {
        val size = "%.1f MiB".format(release.bytes / 1048576.0)
        Text("Version ${release.version} · $size", color = MaterialTheme.colorScheme.primary)
    }
    val message = state.message ?: when {
        release == null -> "Checks GitHub daily for new versions."
        !state.ready && state.wifi -> "Waiting for unmetered Wi-Fi. Download now to use your current network."
        !state.ready -> "Download on your current network. Mobile data charges may apply."
        unfinished -> "Finish queued and paused downloads before installing."
        !receiverOff -> "Turn off Ready to receive before installing. Your pairing will stay saved."
        else -> "Verified and ready to install. Android may ask for confirmation."
    }
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (release != null) {
        Button(
            onClick = { if (state.ready) requestAccess(false) else updates.request(Action.DOWNLOAD) },
            enabled = !state.busy && (!state.ready || (receiverOff && !unfinished)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.ready) "Update now" else "Download now")
        }
    }
    UpdateToggle("Download automatically", "Only on unmetered Wi-Fi.",
        state.wifi, updates::setWifi)
    if (Build.VERSION.SDK_INT >= 31 && state.wifi) {
        UpdateToggle("Install automatically", "When the app is in the background and the receiver is off. Android may ask for approval.",
            state.automatic) { if (it) requestAccess(true) else updates.setAutomatic(false) }
    }
    TextButton(enabled = !state.busy, onClick = { updates.request(Action.CHECK) }) {
        Text("Check for updates")
    }
}

@Composable
private fun UpdateToggle(title: String, hint: String, checked: Boolean, toggle: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, toggle, modifier = Modifier.semantics { contentDescription = title })
    }
}

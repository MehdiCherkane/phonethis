package dev.phonethis.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dev.phonethis.net.PairedDevices
import dev.phonethis.net.RelayError
import dev.phonethis.net.RelayReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PairingSettings(
    relayCode: String,
    editable: Boolean,
    paired: PairedDevices,
    saveCode: (String) -> Unit,
    startReceiving: () -> Unit,
    resetLanKey: () -> Boolean,
) {
    val devices by paired.devices.collectAsStateWithLifecycle()
    val secure = relayCode == PairedDevices.SECURE
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var draft by remember(relayCode) { mutableStateOf(if (secure) "" else relayCode) }
    val scanEnabled = !busy && (editable || secure)

    LaunchedEffect(paired) {
        try {
            paired.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Couldn’t refresh computers. Showing saved pairings."
        }
    }

    fun runAction(action: suspend () -> Unit) {
        busy = true
        message = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RelayError) {
                message = e.message
            } catch (_: Exception) {
                message = "Couldn’t reach the relay. Check your connection and try again."
            } finally {
                busy = false
            }
        }
    }

    fun pair(code: String) = runAction {
        if (code.startsWith("pt2:")) {
            paired.pair(code)
            saveCode(PairedDevices.SECURE)
            message = "Computer paired. Send a link from your browser."
        } else if (editable && RelayReceiver.verifyCode(code.lowercase())) {
            saveCode(code.lowercase())
            message = "Original relay connected."
        } else {
            throw RelayError("invalid_request")
        }
        manual = false
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (scanEnabled) result.contents?.let { pair(it.trim()) }
    }

    Text("Internet relay", style = MaterialTheme.typography.titleMedium)
    Text(
        text = when {
            !editable && !secure -> "Turn off the receiver to change the connection."
            secure && devices.isNotEmpty() -> "Each computer has its own encryption key."
            else -> "Open the PhoneThis extension on your computer, then scan its QR code here."
        },
        style = MaterialTheme.typography.bodySmall,
    )
    Button(
        modifier = Modifier.fillMaxWidth(),
        enabled = scanEnabled,
        onClick = {
            scanner.launch(
                ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setOrientationLocked(false)
                    .setBeepEnabled(false)
                    .setPrompt("Scan the QR code in the PhoneThis extension"),
            )
        },
    ) {
        Text(if (busy) "Connecting…" else "Scan QR code")
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    if (secure && editable && devices.isNotEmpty()) {
        OutlinedButton(onClick = startReceiving, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Turn on Ready to receive")
        }
    }
    if (devices.isNotEmpty()) {
        Text("Paired computers", style = MaterialTheme.typography.titleSmall)
        devices.sorted().forEach { id ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Computer · " + id.take(6), modifier = Modifier.weight(1f))
                TextButton(onClick = { removing = id }, enabled = !busy) { Text("Unpair") }
            }
        }
        if (!secure && editable) {
            OutlinedButton(onClick = { saveCode(PairedDevices.SECURE) }, enabled = !busy) {
                Text("Use paired computers")
            }
        }
    }
    if (editable && relayCode.isNotEmpty()) {
        TextButton(onClick = { saveCode(""); message = null }, enabled = !busy) { Text("Use local Wi-Fi") }
    }
    if (editable && relayCode.isEmpty()) {
        TextButton(onClick = { confirmReset = true }, enabled = !busy) { Text("Reset Wi-Fi code") }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text("Reset Wi-Fi code?") },
                text = { Text("All computers using this code will lose local Wi-Fi access. QR relay pairings stay connected.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmReset = false
                        message = if (resetLanKey()) {
                            "Wi-Fi code reset. Turn on Ready to receive to copy your new code."
                        } else {
                            "Turn off Ready to receive before resetting your code."
                        }
                    }) { Text("Reset code") }
                },
                dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
            )
        }
    }
    if (editable && !secure) {
        TextButton(onClick = { manual = !manual }) {
            Text(if (manual) "Hide code entry" else "Use an existing relay code")
        }
        if (manual) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.trim() },
                label = { Text("Original relay code") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
            )
            OutlinedButton(onClick = { pair(draft) }, enabled = !busy && draft.isNotEmpty()) {
                Text("Save relay code")
            }
        }
    }
    removing?.let { id ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Unpair computer · " + id.take(6) + "?") },
            text = { Text("This removes its queued links. Pair again with a new QR code to restore access.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    runAction {
                        paired.remove(id)
                        message = "Computer unpaired."
                    }
                }) { Text("Unpair") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

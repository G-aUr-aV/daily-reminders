package dev.gaurav.dailyrhythm

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class PendingBackupExport : ViewModel() {
    private var password by mutableStateOf<CharArray?>(null)
    val choosingLocation get() = password != null

    fun hold(secret: CharArray) {
        clear()
        password = secret
    }

    fun take(): CharArray? = password.also { password = null }

    fun clear() { take()?.fill('\u0000') }

    override fun onCleared() { clear() }
}

@Composable
internal fun BackupSettings(onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingExport = viewModel { PendingBackupExport() }
    var showExportPrompt by rememberSaveable { mutableStateOf(false) }
    var restoreDocument by rememberSaveable { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var readError by remember { mutableStateOf<String?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var repeatPassphrase by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<LocalBackup.Staged?>(null) }

    DisposableEffect(Unit) {
        onDispose { preview?.close() }
    }

    fun closePrompt() {
        showExportPrompt = false
        restoreDocument = null
        passphrase = ""
        repeatPassphrase = ""
        readError = null
    }

    fun export(document: Uri, password: CharArray) {
        busy = true
        status = "Writing encrypted backup…"
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(document, "w")).use { stream ->
                        LocalBackup.export(context, stream, password)
                    }
                }
                status = "Encrypted backup saved."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = "Couldn’t write the backup. Try a different location."
            } finally {
                password.fill('\u0000')
                busy = false
            }
        }
    }

    val saveDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { document ->
        val password = pendingExport.take()
        if (document != null && password != null) export(document, password)
        else {
            password?.fill('\u0000')
            if (document != null) status = "Backup export was interrupted. Start a new export."
        }
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        restoreDocument = it
        if (it != null) status = null
    }

    fun review(document: Uri, password: CharArray) {
        passphrase = ""
        readError = null
        busy = true
        status = "Checking backup…"
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var staged: LocalBackup.Staged? = null
            try {
                withContext(Dispatchers.IO) {
                    staged = requireNotNull(context.contentResolver.openInputStream(document)).use { stream ->
                        LocalBackup.read(context, stream, password)
                    }
                }
                closePrompt()
                status = null
                preview = checkNotNull(staged)
                staged = null
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = null
                readError = "Couldn’t read this backup. Check the password and backup file."
            } finally {
                password.fill('\u0000')
                withContext(NonCancellable + Dispatchers.IO) { staged?.close() }
                busy = false
            }
        }
    }

    fun restore(staged: LocalBackup.Staged) {
        preview = null
        busy = true
        status = "Restoring backup…"
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val alarmsReady = staged.use {
                    withContext(Dispatchers.Main.immediate) { it.restore(context) }
                }
                onRestored()
                status = if (alarmsReady) "Backup restored." else "Backup restored. Reopen the app to refresh alarm scheduling."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = "Couldn’t restore this backup. Check that there’s enough storage and try again."
            } finally {
                busy = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AutomaticBackupSettings()
        Column {
            val locked = busy || pendingExport.choosingLocation
            SettingsRow("Export encrypted file", "Include imported sounds", enabled = !locked) {
                status = null
                showExportPrompt = true
            }
            SettingsRow("Restore from file", "Unlock and review before replacing local data", enabled = !locked) {
                try {
                    openDocument.launch(arrayOf("application/octet-stream", "application/gzip", "*/*"))
                } catch (_: android.content.ActivityNotFoundException) {
                    status = "Couldn’t open Android’s file picker."
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        RecoveredBackup(onRestored = onRestored, inSettings = true)
    }

    val document = restoreDocument
    if (!busy && (showExportPrompt || document != null)) {
        val exporting = showExportPrompt
        ReminderDialog(if (exporting) "Encrypt backup" else "Unlock backup",
            onDismiss = ::closePrompt, footer = {
                TextButton(onClick = ::closePrompt) { Text("Cancel") }
                Button(enabled = passphrase.length >= 8 && (!exporting || passphrase == repeatPassphrase), onClick = {
                    val password = passphrase.toCharArray()
                    if (exporting) {
                        pendingExport.hold(password)
                        closePrompt()
                        try {
                            saveDocument.launch("DailyReminders_Backup_${LocalDate.now()}.drbackup")
                        } catch (_: android.content.ActivityNotFoundException) {
                            pendingExport.clear()
                            status = "Couldn’t open Android’s file picker."
                        }
                    } else review(checkNotNull(document), password)
                }) { Text(if (exporting) "Choose location" else "Review backup") }
            }) {
            Text(if (exporting) "Use at least 8 characters. You’ll need this password to restore your reminders, history, and imported sounds."
                else "Enter the password you used when saving this encrypted backup.")
            if (exporting) Text("Choose a local folder or Drive from Android’s file picker.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(passphrase, { passphrase = it.take(128); readError = null }, label = { Text("Backup password") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
                    imeAction = if (exporting) ImeAction.Next else ImeAction.Done))
            if (exporting) OutlinedTextField(repeatPassphrase, { repeatPassphrase = it.take(128) },
                label = { Text("Confirm password") }, visualTransformation = PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done))
            readError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }

    preview?.let { staged ->
        BackupPreviewDialog(staged, onDismiss = {
            preview = null
            staged.close()
        }, onRestore = { restore(staged) })
    }
}

@Composable
internal fun BackupPreviewDialog(staged: LocalBackup.Staged, onDismiss: () -> Unit, onRestore: () -> Unit) {
    val summary = staged.summary
    ReminderDialog("Review backup", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(onClick = onRestore) { Text("Replace and restore") }
    }) {
        EditorPanel {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                LabeledRow("Reminders", summary.reminders.toString())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LabeledRow("History records", summary.reports.toString())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LabeledRow("Imported sounds", summary.sounds.toString())
            }
        }
        Text("Restoring replaces this device’s reminders, history, and backed-up app settings. Existing imported sound files are kept.")
        Text("Android permissions and calendar connections stay with this device.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

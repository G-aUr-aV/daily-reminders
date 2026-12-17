package dev.gaurav.dailyrhythm

import android.content.Intent
import android.provider.Settings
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AutomaticBackupSettings() {
    if (!AndroidCloudBackup.isSupported()) {
        LabeledRow("Automatic encrypted backup", "Requires Android 9 or later")
        return
    }
    val context = LocalContext.current
    val storageContext = context.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var askToEnable by remember { mutableStateOf(false) }
    var askToDisable by remember { mutableStateOf(false) }
    var enableError by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val androidBackup = remember(context) {
        systemActivity(context, Intent("android.settings.BACKUP_SETTINGS"))
            ?: systemActivity(context, Intent("com.android.settings.action.BACKUP_SETTINGS"))
    }
    val androidSettings = remember(context, androidBackup) {
        if (androidBackup == null) systemActivity(context, Intent(Settings.ACTION_SETTINGS)) else null
    }

    LaunchedEffect(lifecycle, busy) {
        if (busy) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val state = withContext(Dispatchers.IO) { runCatching { AndroidCloudBackup.isEnabled(storageContext) } }
            state.onSuccess { enabled = it }.onFailure { status = "Couldn’t check automatic backup status." }
        }
    }

    val availability = when (enabled) {
        true -> "On for this app"
        false -> "Off"
        null -> null
    }
    Column {
        SettingsRow("Automatic encrypted backup", availability, enabled = !busy) { showDetails = true }
        if (busy && !askToEnable) LinearProgressIndicator(Modifier.fillMaxWidth())
        status?.let { BackupStatus(it) }
    }
    if (showDetails) ReminderDialog("Automatic backup", onDismiss = { showDetails = false }, footer = {
        TextButton(onClick = { showDetails = false }) { Text("Cancel") }
        Button(enabled = !busy && enabled != null, onClick = {
            showDetails = false
            if (enabled == true) askToDisable = true
            else {
                enableError = null
                askToEnable = true
            }
        }) { Text(if (enabled == true) "Turn off automatic backup" else "Turn on automatic backup") }
    }) {
        availability?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text("With Google Backup and a screen lock enabled, Android can save an encrypted copy of reminders, history and settings. " +
            "Android decides when backups run and when they’re offered during device setup. Export a backup file to include imported sounds.",
            style = MaterialTheme.typography.bodyMedium)
        if (androidBackup != null) {
            LabeledRow("Android backup settings", onClick = { openSystem(context, androidBackup) })
        } else if (androidSettings != null) {
            LabeledRow("Open Android settings", onClick = { openSystem(context, androidSettings) })
        }
    }

    if (askToEnable) {
        AutomaticBackupPasswordDialog(
            title = "Turn on automatic backup",
            description = "Create a password with at least 8 characters. Keep it somewhere safe. " +
                "You’ll need it to open a backup on a new installation.",
            action = "Turn on backup", confirmPassword = true, busy = busy, error = enableError,
            onDismiss = { askToEnable = false },
            onSubmit = { password ->
                busy = true
                enableError = null
                status = null
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        withContext(Dispatchers.IO) { AndroidCloudBackup.enable(storageContext, password) }
                        enabled = true
                        askToEnable = false
                        status = "Automatic backup is on. Check that device backup is enabled in Android settings."
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        enableError = "Couldn’t turn on automatic backup. Try again."
                    } finally {
                        password.fill('\u0000')
                        busy = false
                    }
                }
            }
        )
    }

    if (askToDisable) {
        ReminderDialog("Turn off automatic backup?", onDismiss = { askToDisable = false }, footer = {
            TextButton(onClick = { askToDisable = false }) { Text("Cancel") }
            Button(onClick = {
                askToDisable = false
                busy = true
                status = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { AndroidCloudBackup.disable(storageContext) }
                        enabled = false
                        status = "Automatic backup is off."
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        status = "Couldn’t turn off automatic backup. Try again."
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Turn off backup") }
        }) {
            Text("This removes the backup password saved on this device and stops this app’s future backups. " +
                "Android manages copies it already backed up.")
        }
    }
}

private class RecoveredBackupPreview(val archive: LocalBackup.Staged, val approved: CompletableDeferred<Boolean>)

@Composable
internal fun RecoveredBackup(onRestored: () -> Unit, inSettings: Boolean = false) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val restored by rememberUpdatedState(onRestored)
    var available by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var askingPassword by remember { mutableStateOf(false) }
    var askingDiscard by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<RecoveredBackupPreview?>(null) }

    LaunchedEffect(lifecycle, busy) {
        if (busy) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val pending = withContext(Dispatchers.IO) { runCatching { AndroidCloudBackup.hasRecovery(context) }.getOrNull() }
            if (pending != null) available = pending
        }
    }

    if (available && !busy) {
        val requestReview = {
            passwordError = null
            status = null
            askingPassword = true
        }
        if (inSettings) SettingsRow("Review recovered backup", "Encrypted copy from Android device recovery", onClick = requestReview)
        else SetupAction("An encrypted Android backup is ready to review.", "Restore recovered backup", requestReview)
    }
    if (busy && !askingPassword && preview == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    status?.let { BackupStatus(it) }

    if (askingPassword) {
        AutomaticBackupPasswordDialog(
            title = "Open recovered backup",
            description = "Enter the password you set when you turned on automatic backup. You can review what’s inside before replacing your reminders.",
            action = "Review backup", confirmPassword = false, busy = busy, error = passwordError,
            onDismiss = { askingPassword = false },
            onDiscard = {
                askingPassword = false
                askingDiscard = true
            },
            onSubmit = { password ->
                busy = true
                passwordError = null
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    var opened: LocalBackup.Staged? = null
                    var restoring = false
                    try {
                        try {
                            withContext(Dispatchers.IO) { opened = AndroidCloudBackup.openRecovery(context, password) }
                        } finally {
                            password.fill('\u0000')
                        }
                        val archive = checkNotNull(opened)
                        val decision = CompletableDeferred<Boolean>()
                        preview = RecoveredBackupPreview(archive, decision)
                        askingPassword = false
                        if (!decision.await()) return@launch

                        restoring = true
                        withContext(NonCancellable) {
                            // Keep state replacement and alarm reconciliation on the app thread, as in manual restore.
                            val alarmsReady = archive.restore(context)
                            val consumed = withContext(Dispatchers.IO) {
                                runCatching {
                                    AndroidCloudBackup.discardRecovery(context)
                                    !AndroidCloudBackup.hasRecovery(context)
                                }.getOrDefault(false)
                            }
                            available = !consumed
                            status = when {
                                !consumed -> "Backup restored. The recovered copy couldn’t be cleared."
                                !alarmsReady -> "Backup restored. Reopen the app to refresh alarm scheduling."
                                else -> "Backup restored."
                            }
                            restored()
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        if (restoring) status = "Couldn’t restore the backup. You can review it again."
                        else passwordError = "Couldn’t open this backup. Check the password and try again."
                    } finally {
                        preview = null
                        withContext(NonCancellable + Dispatchers.IO) { opened?.close() }
                        busy = false
                    }
                }
            }
        )
    }

    if (askingDiscard) {
        val cancel = {
            askingDiscard = false
            askingPassword = true
        }
        ReminderDialog("Discard recovered backup?", onDismiss = cancel, footer = {
            TextButton(onClick = cancel) { Text("Cancel") }
            Button(onClick = {
                askingDiscard = false
                busy = true
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        val removed = withContext(NonCancellable + Dispatchers.IO) {
                            AndroidCloudBackup.discardRecovery(context)
                            !AndroidCloudBackup.hasRecovery(context)
                        }
                        if (removed) {
                            available = false
                            status = "Recovered backup discarded."
                        } else {
                            status = "Couldn’t discard the recovered backup. Try again."
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        status = "Couldn’t discard the recovered backup. Try again."
                    } finally {
                        busy = false
                    }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError)) { Text("Discard backup") }
        }) {
            Text("This removes the recovered copy on this phone. Your current reminders, history and settings stay in place.")
        }
    }

    preview?.let { review ->
        BackupPreviewDialog(review.archive,
            onDismiss = {
                preview = null
                review.approved.complete(false)
            },
            onRestore = {
                preview = null
                review.approved.complete(true)
            })
    }
}

@Composable
private fun AutomaticBackupPasswordDialog(
    title: String, description: String, action: String, confirmPassword: Boolean, busy: Boolean, error: String?,
    onDismiss: () -> Unit, onSubmit: (CharArray) -> Unit, onDiscard: (() -> Unit)? = null
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val canSubmit = !busy && password.length >= 8 && (!confirmPassword || password == confirmation)

    ReminderDialog(title, onDismiss = { if (!busy) onDismiss() }, footer = {
        TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        Button(enabled = canSubmit, onClick = {
            val chars = password.toCharArray()
            password = ""
            confirmation = ""
            onSubmit(chars)
        }) { Text(action) }
    }) {
        Text(description, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(password, { password = it.take(128) }, label = { Text("Backup password") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
                imeAction = if (confirmPassword) ImeAction.Next else ImeAction.Done))
        if (confirmPassword) {
            OutlinedTextField(confirmation, { confirmation = it.take(128) }, label = { Text("Confirm password") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { BackupStatus(it, error = true) }
        if (onDiscard != null) TextButton(enabled = !busy, onClick = onDiscard) { Text("Discard recovered backup") }
    }
}

@Composable
private fun BackupStatus(message: String, error: Boolean = false) {
    Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

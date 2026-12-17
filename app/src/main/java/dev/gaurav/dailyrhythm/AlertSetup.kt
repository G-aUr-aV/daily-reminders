package dev.gaurav.dailyrhythm

import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.app.NotificationManagerCompat
import java.util.Locale
import kotlinx.coroutines.launch

internal class AlertAccessState(
    val notificationsAllowed: Boolean,
    val exactAllowed: Boolean,
    val requestNotifications: () -> Unit
)

@Composable
internal fun ReminderSession.rememberAlertAccess(): AlertAccessState {
    val notificationsAllowed = remember(revision) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exactAllowed = remember(revision) { bridge.exactAllowed() }
    val notificationPromptShown = rememberSaveable { mutableStateOf(false) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationPromptShown.value = true
        mutate { }
    }
    fun allowNotifications() {
        if (notificationsAllowed) return
        if (Build.VERSION.SDK_INT >= 33 && !notificationPromptShown.value) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openSystem(context, notificationSettingsIntent(context, null))
    }

    return AlertAccessState(notificationsAllowed, exactAllowed, ::allowNotifications)
}

@Composable
internal fun ReminderSession.activeSchedules(): List<Pair<PlanItem, PlanVersion>> {
    return remember(revision, localToday) {
        planner.state.items.values.filter { it.id !in planner.state.deleted }.mapNotNull { item ->
            (item.at(localToday) ?: item.versions.minByOrNull { it.from })?.let { item to it }
        }.sortedBy { it.second.title.lowercase(Locale.getDefault()) }
    }
}

@Composable
internal fun ReminderSession.AlertSetup(access: AlertAccessState, items: List<Pair<PlanItem, PlanVersion>>) {
    val manager = remember { context.getSystemService(android.app.NotificationManager::class.java) }
    val alertItems = items.filter { (item, version) ->
        !planner.isArchived(item, version) && (version.rule.oneDate?.let { it >= localToday } ?: true) && live.configs[item.id]?.enabled == true
    }
    val blockedChannel = remember(revision, alertItems) {
        alertItems.firstNotNullOfOrNull { (item, _) ->
            val channel = AndroidLivePlatform.channel(item.id)
            channel.takeIf { manager.getNotificationChannel(it)?.importance == android.app.NotificationManager.IMPORTANCE_NONE }
                ?: if (live.configs[item.id]?.ringing == true) RingingService.mutedChannel(context) else null
        }
    }

    if (alertItems.isEmpty()) return
    when {
        !legacyStore.remindersEnabled -> SetupAction("Alerts are paused", "Resume alerts") { mutate { legacyStore.remindersEnabled = true } }
        !access.notificationsAllowed -> SetupAction("Allow notifications to receive reminders", "Allow notifications", access.requestNotifications)
        alertItems.any { live.configs[it.first.id]?.precise == true } && !access.exactAllowed ->
            SetupAction("Alarms need permission", "Allow exact alarms") { openAlarmAccess(context) }
        blockedChannel != null -> SetupAction("An alert is muted in Android settings", "Open settings") {
            openSystem(context, notificationSettingsIntent(context, blockedChannel))
        }
    }
}

internal fun openAlarmAccess(context: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 31) openSystem(context, systemActivity(context,
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())))
}

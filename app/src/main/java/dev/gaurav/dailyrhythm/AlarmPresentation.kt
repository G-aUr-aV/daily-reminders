package dev.gaurav.dailyrhythm

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.util.Date

internal fun alarmAccessIntent(context: Context, action: String): Intent? =
    systemActivity(context, Intent(action, Uri.parse("package:${context.packageName}")))
        ?: systemActivity(context, Intent(action))

internal fun alarmPresentationAllowed(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    if ((manager.getNotificationChannel(RingingService.CHANNEL)?.importance
            ?: NotificationManager.IMPORTANCE_NONE) < NotificationManager.IMPORTANCE_HIGH) return false
    return when (manager.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE -> false
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> Build.VERSION.SDK_INT >= 30 &&
            runCatching {
                manager.consolidatedNotificationPolicy.priorityCategories and
                    NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
            }.getOrDefault(false)
        else -> true
    }
}

internal fun lockedForAlarm(context: Context) =
    context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
        !context.getSystemService(PowerManager::class.java).isInteractive

internal object AlarmTitlePrivacy {
    const val KEY = "alarm.showLockScreenTitle"

    fun showOnLockScreen(storage: KeyValue): Boolean = (storage.get(KEY) ?: "true") == "true"

    fun setShowOnLockScreen(storage: KeyValue, enabled: Boolean) {
        storage.put(KEY, enabled.toString())
    }
}

internal fun alarmTimeLabel(context: Context, trigger: Instant): String =
    DateFormat.getTimeFormat(context).format(Date.from(trigger))

internal object ForegroundAlarmPresence {
    private val resumed = mutableSetOf<Lifecycle>()
    val visible: Boolean get() = resumed.isNotEmpty()
    var externalAlertToken by mutableStateOf<String?>(null)

    fun update(lifecycle: Lifecycle, visible: Boolean) {
        if (visible) resumed.add(lifecycle) else resumed.remove(lifecycle)
    }
}

private const val AUTOMATIC_ALARM_PRESENTATION = "dev.gaurav.dailyrhythm.AUTOMATIC_ALARM_PRESENTATION"
private const val OPEN_ALARM_PRESENTATION = "dev.gaurav.dailyrhythm.OPEN_ALARM_PRESENTATION"

internal fun alarmActivityPendingIntent(context: Context, session: String, alert: LiveAlert, automatic: Boolean): PendingIntent {
    val target = Intent(context, AlarmActivity::class.java)
        .setAction(if (automatic) AUTOMATIC_ALARM_PRESENTATION else OPEN_ALARM_PRESENTATION)
        .setData(Uri.Builder().scheme("dailyrhythm").authority("ringing")
            .appendPath(session).appendPath(alert.token).build())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    if (automatic) target.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    val options = if (automatic && Build.VERSION.SDK_INT >= 35) ActivityOptions.makeBasic()
        .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        .toBundle() else null
    return PendingIntent.getActivity(context, 0, target, PendingIntent.FLAG_IMMUTABLE, options)
}

private fun ringingAlert(session: String, snapshot: RingingSnapshot?, automatic: Boolean): LiveAlert? =
    snapshot?.takeIf { it.sessionToken == session }?.alerts?.firstOrNull()?.takeIf {
        RingingService.accepts(it, session) && (!automatic || RingingService.usesFullScreen(it))
    }

internal data class AlarmDisplay(val token: String, val title: String, val time: String, val queued: Int,
                                 val canComplete: Boolean, val category: ReminderCategory?, val steps: List<String>)

internal class AlarmPanel(private val context: Context, private val session: String,
                          private val live: LiveReminders = LiveReminders(context),
                          private val automatic: Boolean = true) {
    private val preferences = Preferences(context)
    private var current: LiveAlert? = null
    var display by mutableStateOf<AlarmDisplay?>(null)
        private set

    @Composable
    fun Content() {
        display?.let { data ->
            key(data.token, data.canComplete) {
                AlarmScreen(data, onAction = ::perform, onSnooze = ::snooze)
            }
        }
    }

    fun refresh(snapshot: RingingSnapshot?, private: Boolean): Boolean {
        val alert = ringingAlert(session, snapshot, automatic) ?: return false
        val queued = requireNotNull(snapshot).alerts.size - 1
        val revealTitle = !private || AlarmTitlePrivacy.showOnLockScreen(preferences)
        if (current?.token != alert.token || showingPrivate != private || showingTitle != revealTitle) {
            val row = live.ringing(alert)?.first ?: return false
            display = AlarmDisplay(alert.token, if (revealTitle) row.title else "Daily Reminders alarm",
                alarmTimeLabel(context, alert.trigger), queued,
                row.version.kind == ItemKind.ROUTINE, row.version.category.takeUnless { private },
                if (private) emptyList() else row.version.checklist.take(3))
            showingPrivate = private
            showingTitle = revealTitle
            current = alert
        } else if (display?.queued != queued) {
            display = display?.copy(queued = queued)
        }
        return true
    }

    private var showingPrivate = false
    private var showingTitle = false

    fun perform(operation: String) {
        val alert = current ?: return
        if (operation == "done" && display?.canComplete != true) return
        runCatching { live.sessionAction(alert.id, alert.token, session, operation) }.onFailure(::showError)
    }

    private fun snooze(until: Instant) {
        val alert = current ?: return
        runCatching { live.snooze(alert, until, session) }.onFailure(::showError)
    }

    private fun showError(error: Throwable) {
        android.widget.Toast.makeText(context, error.message ?: "Couldn’t change this alarm.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun ForegroundAlarmOverlay() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState == Lifecycle.State.RESUMED) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState == Lifecycle.State.RESUMED
            ForegroundAlarmPresence.update(lifecycle, resumed)
        }
        lifecycle.addObserver(observer)
        ForegroundAlarmPresence.update(lifecycle, resumed)
        onDispose {
            lifecycle.removeObserver(observer)
            ForegroundAlarmPresence.update(lifecycle, false)
        }
    }
    val snapshot by RingingService.presentation.collectAsStateWithLifecycle()
    val session = snapshot?.sessionToken ?: return
    val alert = ringingAlert(session, snapshot, automatic = true) ?: return
    var dismissedToken by rememberSaveable { mutableStateOf<String?>(null) }
    if (!resumed || !RingingService.presentsInApp(alert) ||
        dismissedToken == alert.token || ForegroundAlarmPresence.externalAlertToken == alert.token ||
        lockedForAlarm(context) || !alarmPresentationAllowed(context)) return
    val panel = remember(session) { AlarmPanel(context, session) }
    LaunchedEffect(panel, snapshot) { panel.refresh(snapshot, private = false) }
    if (panel.display?.token == alert.token) {
        Dialog(onDismissRequest = { dismissedToken = alert.token },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
                dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn)) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            val lightBars = MaterialTheme.colorScheme.background.luminance() >= .35f
            SideEffect {
                if (window != null) WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            panel.Content()
        }
    }
}

@Composable
internal fun AlarmWindowContent(window: android.view.Window, panel: AlarmPanel?) {
    val context = LocalContext.current
    val preferences = remember(context) { Preferences(context) }
    val revision by preferences.changes.collectAsStateWithLifecycle()
    val appearance = remember(revision) { runCatching { Appearance.read(preferences) }.getOrDefault(Appearance.SYSTEM) }
    val edition = remember(revision) { runCatching { Edition.read(preferences) }.getOrDefault(Edition.ROOFTOPS) }
    val dark = appearance.isDark(isSystemInDarkTheme())
    val pureBlack = appearance.usesPureBlack(dark, preferences)
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    AgendaTheme(dark = dark, pureBlack = pureBlack, edition = edition) { panel?.Content() }
}

/** Opened by the current ringing notification. Automatic alarms may appear over keyguard. */
class AlarmActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var panel by mutableStateOf<AlarmPanel?>(null)
    private var automatic = false
    private var locked by mutableStateOf(false)
    private val update = object : Runnable {
        override fun run() {
            val activity = this@AlarmActivity
            locked = lockedForAlarm(activity)
            if ((!automatic || alarmPresentationAllowed(activity)) &&
                runCatching { panel?.refresh(RingingService.snapshot(), locked) }.getOrNull() == true) {
                panel?.display?.token?.let { ForegroundAlarmPresence.externalAlertToken = it }
                handler.postDelayed(this, 250)
            } else finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!bind(intent)) {
            finish()
            return
        }
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        setContent { AlarmWindowContent(window, panel) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (bind(intent)) setIntent(intent)
    }

    private fun bind(intent: Intent): Boolean {
        val automatic = when (intent.action) {
            AUTOMATIC_ALARM_PRESENTATION -> true
            OPEN_ALARM_PRESENTATION -> false
            else -> return false
        }
        val data = intent.data ?: return false
        if (data.scheme != "dailyrhythm" || data.authority != "ringing" || data.pathSegments.size != 2) return false
        val (session, token) = data.pathSegments
        val snapshot = RingingService.snapshot()
        if (ringingAlert(session, snapshot, automatic)?.token != token) return false
        if (automatic && !alarmPresentationAllowed(this)) return false
        if (panel?.display?.token == token && this.automatic == automatic) return true
        locked = lockedForAlarm(this)
        val next = AlarmPanel(this, session, automatic = automatic)
        if (!next.refresh(snapshot, locked)) return false
        this.automatic = automatic
        panel = next
        ForegroundAlarmPresence.externalAlertToken = token
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(automatic)
            setTurnScreenOn(automatic)
        } else {
            @Suppress("DEPRECATION") val flags =
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (automatic) window.addFlags(flags) else window.clearFlags(flags)
        }
        return true
    }

    override fun onStart() {
        super.onStart()
        handler.post(update)
    }

    override fun onStop() {
        handler.removeCallbacks(update)
        super.onStop()
    }
}

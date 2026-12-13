package dev.gaurav.dailyrhythm

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private fun canDrawAlarm(context: Context) = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

@Composable
internal fun AlarmOverlayAccessRow(grouped: Boolean = false) {
    val context = LocalContext.current
    var allowed by remember(context) { mutableStateOf(canDrawAlarm(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = canDrawAlarm(context) }
    SettingsRow("Display over other apps", if (allowed) "Allowed for all full-screen alarms"
        else "Optional for full-screen alarms. Without access, you’ll see a banner.", grouped = grouped) {
        openSystem(context, alarmAccessIntent(context, Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
    }
}

/** Owned by the service. Only a newly ringing occurrence may open a window. */
internal class AlarmOverlay(private val context: Context) {
    private var dialog: ComponentDialog? = null
    private var panel: AlarmPanel? = null

    fun show(snapshot: RingingSnapshot, live: LiveReminders): Boolean {
        if (!canDrawAlarm(context)) return false
        return runCatching {
            val ui = if (Build.VERSION.SDK_INT >= 30) {
                val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                context.createDisplayContext(display).createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else context
            val alarm = AlarmPanel(ui, snapshot.sessionToken, live)
            if (lockedForAlarm(context) || !alarm.refresh(snapshot, private = false)) return false
            val next = ComponentDialog(ui, R.style.AlarmTheme)
            dialog = next
            panel = alarm
            val window = requireNotNull(next.window)
            window.setType(LayoutParams.TYPE_APPLICATION_OVERLAY)
            window.addFlags(LayoutParams.FLAG_SECURE or LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            next.setContentView(ComposeView(next.context).apply {
                setContent { AlarmWindowContent(window, alarm) }
            })
            next.show()
            next.isShowing
        }.getOrDefault(false).also { if (!it) hide() }
    }

    fun refresh(snapshot: RingingSnapshot?) {
        val alarm = panel ?: return
        val keep = runCatching {
            dialog?.isShowing == true && !lockedForAlarm(context) && canDrawAlarm(context) &&
                alarmPresentationAllowed(context) && alarm.refresh(snapshot, private = false)
        }.getOrDefault(false)
        if (!keep) hide()
    }

    fun hide() {
        runCatching { dialog?.dismiss() }
        dialog = null
        panel = null
    }
}

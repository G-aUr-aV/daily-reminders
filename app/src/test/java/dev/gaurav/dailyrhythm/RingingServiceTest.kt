package dev.gaurav.dailyrhythm

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.*
import android.os.PowerManager
import android.os.Looper
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.android.controller.ServiceController
import java.time.*
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33])
class RingingServiceTest {
    companion object { lateinit var supplied:LiveReminders; var starts=0;var closes=0;var fail=false;var end:(()->Unit)?=null }
    class ProbeService:RingingService() {
        override fun reminders()=supplied
        override fun output(problem:(String)->Unit, ended:()->Unit):AudioOutput {
            assertNotNull(Shadows.shadowOf(this).lastForegroundNotification)
            end=ended
            return object:AudioOutput {
                override fun play(sound:String,loop:Boolean) {starts++;if(fail){problem("Focus rejected");ended()}}
                override fun close(){closes++}
            }
        }
    }
    private class Platform:LivePlatform {
        var exact=true;var denied:String?=null
        override fun exactAllowed()=exact
        override fun blocked(item:String)=denied
        override fun exists(alert:LiveAlert)=true
        override fun arm(alert:LiveAlert){}
        override fun cancel(alert:LiveAlert){}
        override fun show(alert:LiveAlert,title:String,late:Boolean){}
        override fun ring(alert:LiveAlert,title:String){}
        override fun dismiss(id:String){RingingService.cancel(id)}
    }
    private lateinit var app:Application
    private lateinit var kv:Preferences
    private lateinit var controller:ServiceController<ProbeService>
    private val platform=Platform()
    private var now=Instant.parse("2026-11-09T06:59:00Z")
    @Before fun setup(){
        app=RuntimeEnvironment.getApplication();app.getSharedPreferences("rhythm_v1",Context.MODE_PRIVATE).edit().clear().commit()
        kv=Preferences(app);RhythmStore(kv).remindersEnabled=true
        supplied=LiveReminders(app,{now},{ZoneOffset.UTC},platform);starts=0;closes=0;fail=false;end=null
        controller=Robolectric.buildService(ProbeService::class.java).create()
    }
    @After fun cleanup(){controller.destroy();Shadows.shadowOf(Looper.getMainLooper()).idle()}
    private fun alert(item:String="pack",sound:String="default", fullScreen:Boolean=true):LiveAlert {
        supplied.configure(item,GentleConfig(true,true,true,sound, fullScreen=fullScreen))
        val a=supplied.state().pending.values.first {FlexiblePlanner.parts(it.id).first==item}
        now=a.trigger.plusSeconds(1);supplied.handle(AndroidLivePlatform.intent(app,a,"fire"));return a
    }
    private fun start(a:LiveAlert,token:String=a.token):Int=controller.get().onStartCommand(Intent(app,ProbeService::class.java).putExtra("occurrence",a.id).putExtra("token",token),0,1)
    @Test fun privateServiceIsNonStickyForegroundBeforeAudioAndTokenValidated(){val a=alert();assertEquals(Service.START_NOT_STICKY,start(a,"forged"));assertEquals(0,starts);assertEquals(Service.START_NOT_STICKY,start(a));assertEquals(1,starts);assertNotNull(RingingService.sessionToken(a))}
    @Test fun notificationStopSilencesAlarmAndKeepsTheOutcomeUnreported() {
        val a = alert()
        start(a)
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        assertEquals(listOf("Done", "Snooze 5 min", "Stop"), notification.actions.map { it.title.toString() })
        val publicVersion = requireNotNull(notification.publicVersion)
        assertEquals("Daily Reminders alarm", publicVersion.extras.getCharSequence(android.app.Notification.EXTRA_TITLE))
        assertEquals(listOf("Done", "Snooze 5 min", "Stop"), publicVersion.actions.map { it.title.toString() })
        val stop = publicVersion.actions.single { it.title == "Stop" }
        assertEquals("Stop", stop.title.toString())
        assertTrue(stop.actionIntent.isImmutable)
        val intent = Shadows.shadowOf(stop.actionIntent).savedIntent
        supplied.handle(intent)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, closes)
        assertFalse(RingingService.contains(a.token))
        assertEquals(Entry(), FlexiblePlanner(kv) { a.day }.entry(a.id))
        assertTrue(LiveReminders(app).state().events.any { it.id == a.id && it.status == "DISMISSED" })
    }
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun lockedAlarmCompletesOnlyItsRoutineAndKeepsItsDetailsPrivate() {
        AlarmTitlePrivacy.setShowOnLockScreen(kv, false)
        val alert = alert()
        start(alert)
        val snapshot = requireNotNull(RingingService.snapshot())
        val panel = AlarmPanel(app, snapshot.sessionToken, supplied)
        assertTrue(panel.refresh(snapshot, private = true))
        assertEquals("Daily Reminders alarm", panel.display?.title)
        assertTrue(requireNotNull(panel.display).steps.isEmpty())
        assertNull(requireNotNull(panel.display).category)
        Shadows.shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        assertTrue(requireNotNull(panel.display).canComplete)
        panel.perform("done")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Entry(Outcome.DONE, loggedAt = now), FlexiblePlanner(kv) { alert.day }.entry(alert.id))
        assertFalse(RingingService.contains(alert.token))
    }

    @Test fun lockScreenTitlePreferenceUpdatesThePanelAndKeepsTheAndroidPublicVersionRedacted() {
        val alert = alert()
        start(alert)
        val snapshot = requireNotNull(RingingService.snapshot())
        val panel = AlarmPanel(app, snapshot.sessionToken, supplied)
        val title = requireNotNull(supplied.ringing(alert)).first.title
        assertTrue(AlarmTitlePrivacy.showOnLockScreen(kv))
        assertTrue(panel.refresh(snapshot, private = true))
        assertEquals(title, panel.display?.title)
        assertTrue(requireNotNull(panel.display).steps.isEmpty())
        assertNull(panel.display?.category)

        AlarmTitlePrivacy.setShowOnLockScreen(kv, false)
        assertTrue(panel.refresh(snapshot, private = true))
        assertEquals("Daily Reminders alarm", panel.display?.title)
        assertTrue(panel.refresh(snapshot, private = false))
        assertEquals(title, panel.display?.title)
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("Daily Reminders alarm", notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE))
    }

    @Test fun notificationModeOpensTheCurrentAlarmOnTapWithoutRequestingAutomaticPresentation() {
        allowAutomaticPresentation()
        val alert = alert(fullScreen = false)
        start(alert)
        val snapshot = requireNotNull(RingingService.snapshot())
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        assertNull(notification.fullScreenIntent)
        assertEquals(Notification.GROUP_ALERT_ALL, notification.groupAlertBehavior)
        assertEquals(snapshot, RingingService.presentation.value)
        assertFalse(AlarmPanel(app, snapshot.sessionToken, supplied).refresh(snapshot, private = false))
        assertTrue(AlarmPanel(app, snapshot.sessionToken, supplied, automatic = false).refresh(snapshot, private = false))
        val tap = notification.contentIntent
        assertTrue(tap.isImmutable)
        val intent = Shadows.shadowOf(tap).savedIntent
        assertEquals(AlarmActivity::class.java.name, intent.component?.className)
        assertEquals(listOf(snapshot.sessionToken, alert.token), intent.data?.pathSegments)
        val stale = Intent(intent).setData(requireNotNull(intent.data).buildUpon().clearQuery()
            .path("/${snapshot.sessionToken}/stale").build())
        val rejected = Robolectric.buildActivity(AlarmActivity::class.java, stale).create()
        assertTrue(rejected.get().isFinishing)
        rejected.destroy()
    }

    @Test fun fullScreenModeRequestsAndroidPresentationWithAnOccurrenceScopedIntent() {
        allowAutomaticPresentation()
        val alert = alert()
        start(alert)
        val snapshot = requireNotNull(RingingService.snapshot())
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        val intent = Shadows.shadowOf(requireNotNull(notification.fullScreenIntent)).savedIntent
        assertEquals(AlarmActivity::class.java.name, intent.component?.className)
        assertEquals(listOf(snapshot.sessionToken, alert.token), intent.data?.pathSegments)
        assertNotEquals(Shadows.shadowOf(notification.contentIntent).savedIntent.action, intent.action)
    }

    @Test fun fullScreenModeUsesOnlyTheInAppRouteWhenTheAppIsVisibleAndUnlocked() {
        allowAutomaticPresentation()
        Shadows.shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        ForegroundAlarmPresence.update(owner.lifecycle, true)
        try {
            val alert = alert()
            start(alert)
            val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
            assertNull(notification.fullScreenIntent)
            assertEquals(Notification.GROUP_ALERT_SUMMARY, notification.groupAlertBehavior)
            assertTrue(RingingService.presentsInApp(alert))
            assertEquals(alert.token, RingingService.presentation.value?.alerts?.firstOrNull()?.token)
        } finally {
            ForegroundAlarmPresence.update(owner.lifecycle, false)
        }
    }

    @Test fun queuedAlarmKeepsItsOwnPresentationModeWhenItStartsRinging() {
        allowAutomaticPresentation()
        val first = alert(fullScreen = false)
        start(first)
        val second = alert("depart")
        start(second)
        val queued = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        assertEquals("Alarm at ${alarmTimeLabel(app, first.trigger)} · 1 more queued",
            queued.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNull(queued.fullScreenIntent)

        supplied.action(first.id, "stop")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val manager = Shadows.shadowOf(app.getSystemService(NotificationManager::class.java))
        val promoted = requireNotNull(manager.getNotification(RingingService.NOTIFICATION))
        assertEquals("Alarm at ${alarmTimeLabel(app, second.trigger)}",
            promoted.extras.getCharSequence(Notification.EXTRA_TEXT))
        val open = Shadows.shadowOf(promoted.contentIntent).savedIntent
        assertEquals(second.token, open.data?.lastPathSegment)
        val automatic = Shadows.shadowOf(requireNotNull(promoted.fullScreenIntent)).savedIntent
        assertEquals(second.token, automatic.data?.lastPathSegment)
    }

    private fun allowAutomaticPresentation() {
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(RingingService.CHANNEL, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH)
        )
    }
    @Test fun redactedDoneCompletesTheDisplayedOccurrenceOnlyEvenWhenTappedTwice() {
        val first = alert()
        start(first)
        val second = alert("depart")
        start(second)
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        val done = notification.publicVersion.actions.single { it.title == "Done" }.actionIntent
        assertTrue(done.isImmutable)
        val intent = Shadows.shadowOf(done).savedIntent
        supplied.handle(intent)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        supplied.handle(intent)
        val plan = FlexiblePlanner(kv) { first.day }
        assertEquals(Outcome.DONE, plan.entry(first.id).outcome)
        assertEquals(Entry(), plan.entry(second.id))
        assertTrue(RingingService.contains(second.token))
    }
    @Test fun fixedDeadlineDoesNotExtendForConcurrentAlertAndRecordsBothUnanswered(){
        val a=alert();start(a)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(4,TimeUnit.MINUTES)
        val b=alert("depart");start(b);assertEquals(1,starts)
        assertTrue(supplied.state().events.any {it.id==b.id && it.status=="RING_QUEUED"})
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.MINUTES)
        assertFalse(RingingService.contains(a.token));assertFalse(RingingService.contains(b.token));assertEquals(1,closes)
        for(x in listOf(a,b)){assertTrue(supplied.state().events.any {it.id==x.id && it.status=="UNANSWERED"});assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(x.id))}
    }
    @Test fun focusOrMediaFailureStopsAllWithoutResurrection(){val a=alert();fail=true;start(a);assertTrue(supplied.state().active.isEmpty());assertFalse(RingingService.contains(a.token));assertEquals(1,closes);start(a);assertEquals(1,starts)}
    @Test fun staleSessionActionCannotSnoozeOrComplete(){val a=alert();start(a);supplied.handle(AndroidLivePlatform.intent(app,a,"snooze5").putExtra("ring_session","old"));assertEquals(a,supplied.state().active[a.id]);assertFalse(supplied.state().pending[a.id]?.snooze==true);assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id))}
    @Test fun stopOnlyCurrentAlertAndNextQueuedSharesSessionDeadline(){val a=alert();start(a);val b=alert("depart");start(b);val session=RingingService.sessionToken(a);supplied.action(a.id,"stop");Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,starts);assertFalse(a.id in supplied.state().active);assertEquals(session,RingingService.sessionToken(b));assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id))}
    @Test fun snoozeIsOccurrenceAndSessionScopedAndShowsTheNewTime() {
        val alert = alert()
        start(alert)
        supplied.action(alert.id, "snooze5")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val next = supplied.state().pending.getValue(alert.id)
        assertTrue(next.snooze)
        assertTrue(next.alarmClock)
        assertNotEquals(alert.token, next.token)
        assertFalse(RingingService.contains(alert.token))
        supplied.handle(AndroidLivePlatform.intent(app, alert, "snooze10").putExtra("ring_session", "stale"))
        assertEquals(Entry(), FlexiblePlanner(kv) { alert.day }.entry(alert.id))

        now = next.trigger.plusSeconds(1)
        supplied.handle(AndroidLivePlatform.intent(app, next, "fire"))
        start(next)
        val snapshot = requireNotNull(RingingService.snapshot())
        val panel = AlarmPanel(app, snapshot.sessionToken, supplied)
        assertTrue(panel.refresh(snapshot, private = false))
        val time = alarmTimeLabel(app, next.trigger)
        assertNotEquals(alarmTimeLabel(app, alert.trigger), time)
        assertEquals(time, panel.display?.time)
        val notification = requireNotNull(Shadows.shadowOf(controller.get()).lastForegroundNotification)
        assertEquals("Snoozed alarm at $time", notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(R.drawable.ic_agenda_sun, notification.smallIcon.resId)
    }
    @Test fun exactRevocationStopsAndDoesNotReportRoutineFailure(){val a=alert();start(a);platform.exact=false;Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS);assertFalse(RingingService.contains(a.token));assertFalse(a.id in supplied.state().active);assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id))}
    @Test fun affectedSkipCancelsOnlyItsSessionMember(){val a=alert();start(a);val b=alert("depart");start(b);FlexiblePlanner(kv){a.day}.skip(b.id);supplied.sync();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(RingingService.contains(a.token));assertFalse(RingingService.contains(b.token));assertEquals(1,starts)}
    @Test fun restartAndRebuildNeverResumePlayback(){val a=alert();supplied.recoverInterruptedRinging();assertFalse(a.id in supplied.state().active);assertEquals(0,starts);start(a);assertEquals(0,starts);supplied.sync(AlarmSync.REBUILD);assertEquals(0,starts)}
    @Test fun serviceDestroyAndFocusLossReleaseAll(){val a=alert();start(a);end!!.invoke();assertEquals(1,closes);assertFalse(RingingService.contains(a.token));assertTrue(supplied.state().active.isEmpty())}
    @Test fun revisionChangedBetweenReceiverAndServiceCannotPlay(){val a=alert();FlexiblePlanner(kv){a.day}.move(a.id,a.day.plusDays(1),LocalTime.NOON);start(a);assertEquals(0,starts);assertFalse(a.id in supplied.state().active)}
    @Test fun notificationRevocationFailsClosedAtServiceRecheck(){val a=alert();start(a);platform.denied="Notifications blocked";Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS);assertFalse(RingingService.contains(a.token));assertEquals(1,closes);assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id))}
    @Test fun officeCancellationStopsOnlyLinkedSessionAndPersonalQueuedAlertSurvives(){val a=alert();start(a);val b=alert("bed");start(b);FlexiblePlanner(kv){a.day}.changeOffice(a.day,a.day,OfficeChoice.OFF,"Leave");supplied.sync();Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(RingingService.contains(a.token));assertTrue(RingingService.contains(b.token));assertEquals(2,starts)}
    @Test fun explicitVibrationAndWakelockReleasedOnStop(){
        val a=alert();supplied.configure("pack",GentleConfig(true,true,true,vibrate=true))
        val newer=supplied.state().pending.values.first {FlexiblePlanner.parts(it.id).first=="pack"};now=newer.trigger.plusSeconds(1);supplied.handle(AndroidLivePlatform.intent(app,newer,"fire"));start(newer)
        val lock=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock();assertNotNull(lock);assertTrue(lock.isHeld)
        @Suppress("DEPRECATION") val v=app.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
        assertTrue(Shadows.shadowOf(v).isVibrating)
        supplied.action(newer.id,"stop");Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(lock.isHeld);assertFalse(Shadows.shadowOf(v).isVibrating)
    }

    @Test fun postedCancellationCannotStopNewTokenForSameOccurrence(){
        val old=alert();start(old);RingingService.cancel(old.id)
        val replacement=old.copy(token="replacement-token")
        val state=supplied.state();LiveStore(kv).save(state.copy(active=state.active+(old.id to replacement)))
        start(replacement);Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(RingingService.contains(replacement.token));assertFalse(RingingService.contains(old.token));assertEquals(2,starts)
    }

    @Test fun staleAudioCallbackCannotStopNextQueuedAlert(){
        val a=alert();start(a);val oldEnd=end!!;val b=alert("depart");start(b)
        supplied.action(a.id,"stop");Shadows.shadowOf(Looper.getMainLooper()).idle();oldEnd.invoke()
        assertTrue(RingingService.contains(b.token));assertFalse(RingingService.contains(a.token));assertEquals(2,starts)
    }

    private fun imported():String {
        val id=java.util.UUID.randomUUID().toString();val root=PrivateSounds(app).directory()
        app.resources.openRawResource(R.raw.alarm_fallback).use {input->java.io.File(root,"$id.wav").outputStream().use {input.copyTo(it)}}
        return id
    }
    @Test fun activeAndQueuedPrivateSoundsRemainPinnedUntilSessionCleanup(){
        val one=imported();val two=imported();val a=alert("pack","private:$one");start(a);val b=alert("depart","private:$two");start(b)
        val state=supplied.state();LiveStore(kv).save(state.copy(configs=state.configs.mapValues {it.value.copy(sound="default")}))
        val library=SoundLibrary(app);assertThrows(IllegalStateException::class.java){library.remove(one)};assertThrows(IllegalStateException::class.java){library.remove(two)}
        end!!.invoke();assertFalse(PrivateSounds.pinned(one));assertFalse(PrivateSounds.pinned(two));library.remove(one);library.remove(two)
        assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id));assertEquals(Entry(),FlexiblePlanner(kv){b.day}.entry(b.id))
    }
    @Test fun sessionScreenActionsRequireCapturedSessionAndOccurrenceTokens(){
        val a=alert();start(a);val view=RingingService.snapshot()!!
        supplied.sessionAction(a.id,"stale",view.sessionToken,"stop");supplied.sessionAction(a.id,a.token,"stale","snooze5")
        assertEquals(a,supplied.state().active[a.id]);assertFalse(supplied.state().pending[a.id]?.snooze==true)
        supplied.sessionAction(a.id,a.token,view.sessionToken,"stop");Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(a.id in supplied.state().active);assertEquals(Entry(),FlexiblePlanner(kv){a.day}.entry(a.id))
    }
    @Test fun cosmeticRenameDoesNotResetLiveSessionOrItsDeadline(){
        val one=imported();val a=alert("pack","private:$one");start(a);val b=alert("depart");start(b)
        val before=RingingService.snapshot()!!;val raw=kv.get(LiveStore.KEY);SoundLibrary(app).rename(one,"Ocean at night")
        val after=RingingService.snapshot()!!;assertEquals(before,after);assertEquals(raw,kv.get(LiveStore.KEY));assertEquals(1,starts)
        val rows=AlarmPresentation.rows(after,supplied.state()){it.id};assertEquals(listOf("Current alert","Queued alert"),rows.map {it.status})
    }

    @Test fun fullScreenPendingIntentIsPrivateImmutableAndCurrentSessionBound() {
        RingingService.blocked(app)
        val a = alert()
        start(a)
        val notification = Shadows.shadowOf(controller.get()).lastForegroundNotification
        val launch = requireNotNull(notification.fullScreenIntent)
        assertTrue(launch.isImmutable)
        val intent = Shadows.shadowOf(launch).savedIntent
        assertEquals(AlarmActivity::class.java.name, intent.component?.className)
        val session = requireNotNull(RingingService.sessionToken(a))
        assertEquals(listOf(session, a.token), intent.data?.pathSegments)
        supplied.action(a.id, "stop")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Robolectric.buildActivity(AlarmActivity::class.java, intent).setup().use { activity ->
            assertTrue(activity.get().isFinishing)
        }
    }

    @Test fun deletingRingingReminderCancelsSnoozesAndStopsAnActiveSession() {
        val a = alert()
        start(a)
        val snoozing = alert("depart")
        start(snoozing)
        supplied.action(snoozing.id, "snooze5")
        val planner = FlexiblePlanner(kv) { a.day }
        planner.report(a.id, Entry(Outcome.DONE, LocalTime.NOON))
        planner.delete(FlexiblePlanner.parts(a.id).first)
        planner.delete(FlexiblePlanner.parts(snoozing.id).first)
        supplied.sync()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(supplied.state().active.isEmpty())
        assertTrue(supplied.state().pending.values.none { FlexiblePlanner.parts(it.id).first in setOf("pack", "depart") })
        assertEquals(Outcome.DONE, planner.entry(a.id).outcome)
    }

    @Test fun notificationOnlyAlarmKeepsControlsAndDoesNotRequestFullScreen() {
        RingingService.blocked(app)
        val a = alert()
        val item = FlexiblePlanner.parts(a.id).first
        val state = supplied.state()
        LiveStore(kv).save(state.copy(configs = state.configs + (item to supplied.config(item).copy(fullScreen = false))))
        start(a)
        val notification = Shadows.shadowOf(controller.get()).lastForegroundNotification
        assertNull(notification.fullScreenIntent)
        assertEquals(listOf("Done", "Snooze 5 min", "Stop"), notification.actions.map { it.title.toString() })
        assertFalse(RingingService.usesFullScreen(a))
        assertEquals(1, starts)
    }

}

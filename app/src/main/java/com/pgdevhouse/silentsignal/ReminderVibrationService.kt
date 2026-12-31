package com.pgdevhouse.silentsignal

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat

/** All calls run on the main thread. The motor always uses a finite alarm
 * waveform, including if Android declines the background service request. */
internal object ReminderVibration {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var cycle: ReminderCycle? = null
    private var service: ReminderVibrationService? = null
    val active get() = cycle != null
    val activeToken get() = cycle?.primary?.token

    fun start(context: Context, delivered: List<NoteReminder>) {
        if (!BuildConfig.PRO_ENABLED || delivered.isEmpty() || SignalService.deadlineElapsed != 0L) return
        val app = context.applicationContext
        if (active) finish(app)
        val store = SignalStore(app)
        val duration = try {
            SignalEngine.vibrate(app, store.effectiveReminderPattern, fullDuration = true, seconds = store.effectiveReminderSeconds, pulsePercent = store.effectiveReminderPulse)
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Could not vibrate for a note reminder", e)
            0L
        }
        if (duration <= 0) {
            runCatching { NoteReminders(store).endVibration(delivered, null) }
            return
        }
        val next = ReminderCycle(delivered)
        cycle = next
        handler.postAtTime({ if (cycle === next) finish(app) }, next,
            android.os.SystemClock.uptimeMillis() + duration)
        try {
            ContextCompat.startForegroundService(app, Intent(app, ReminderVibrationService::class.java))
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Using bounded reminder vibration without a foreground service", e)
        }
    }

    fun attach(owner: ReminderVibrationService) {
        val current = cycle
        if (current == null || !BuildConfig.PRO_ENABLED) {
            owner.stopSelf()
            return
        }
        try {
            owner.promote(current.primary)
            service = owner
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Could not keep the reminder in the foreground", e)
            owner.stopSelf()
        }
    }

    fun detached(owner: ReminderVibrationService) {
        if (service === owner) service = null
    }

    fun silence(context: Context, token: String, remove: Boolean = false) {
        if (cycle?.contains(token) == true) finish(context, if (remove) token else null)
    }

    fun stopForAlarm(context: Context) {
        if (active) finish(context)
    }

    private fun finish(context: Context, removedToken: String? = null) {
        val current = cycle ?: return
        cycle = null
        handler.removeCallbacksAndMessages(current)
        runCatching { SignalEngine.vibrator(context).cancel() }
        val owner = service
        service = null
        runCatching { owner?.release() }
            .onFailure { Log.w("SilentSignal", "Could not detach reminder service", it) }
        // Restore quiet notes on timeout, on an incoming alarm, or after Stop.
        // Tapping or swiping a notification must never cause it to reappear.
        runCatching {
            NoteReminders(SignalStore(context)).endVibration(current.items, removedToken)
        }.onFailure { Log.w("SilentSignal", "Could not refresh reminder controls", it) }
    }
}

/** Holds the same private notification while the phone is locked. The alarm
 * service keeps its own queue, snooze policy, notification and audio. */
class ReminderVibrationService : Service() {
    private var wake: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ReminderVibration.attach(this)
        return START_NOT_STICKY
    }

    internal fun promote(item: NoteReminder) {
        val store = SignalStore(this)
        startForeground(item.notificationId, NoteReminders(store).notification(item, vibrating = true))
        if (wake?.isHeld != true) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentSignal:NoteReminder").apply {
                    setReferenceCounted(false)
                    acquire(VibrationPatterns.MAX_ALERT_SECONDS * 1000L + 5000L)
                }
        }
    }

    internal fun release() {
        stopForeground(STOP_FOREGROUND_DETACH)
        releaseWake()
        stopSelf()
    }

    private fun releaseWake() {
        wake?.let { if (it.isHeld) it.release() }
        wake = null
    }

    override fun onDestroy() {
        ReminderVibration.detached(this)
        releaseWake()
        super.onDestroy()
    }
}

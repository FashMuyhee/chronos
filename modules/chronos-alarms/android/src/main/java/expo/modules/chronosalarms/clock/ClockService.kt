package expo.modules.chronosalarms.clock

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import expo.modules.chronosalarms.data.AlarmStore
import expo.modules.chronosalarms.ringing.AlarmSound

/**
 * Keeps the running timers and stopwatch alive in the background and owns their notifications.
 * When a timer reaches zero it also plays the alarm sound and vibrates until every ringing timer
 * is stopped.
 *
 * A foreground service holds one notification. It anchors on a timer (a ringing one first) when
 * there is one and on the stopwatch otherwise; the rest are posted as normal notifications.
 */
class ClockService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var player: MediaPlayer? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var anchorId = 0

  /** Live Update progress bars don't animate on their own; nudge the running timers' once a second. */
  private val progressTick = object : Runnable {
    override fun run() {
      val running = ClockEngine.timers.value.filter { it.status == TimerStatus.RUNNING }
      if (running.isEmpty()) return
      notifyTimers(running)
      handler.postDelayed(this, 1_000)
    }
  }

  private val ringLimit = Runnable { ClockEngine.expireRings(this) }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    instance = this
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ClockEngine.load(this)
    refresh()
    return START_STICKY
  }

  /** Brings sound and notifications in line with [ClockEngine]. Main thread only. */
  fun refresh() {
    val timers = ClockEngine.timers.value
    val stopwatch = ClockEngine.stopwatch.value
    val ringing = timers.filter { it.status == TimerStatus.RINGING }
    if (ringing.isNotEmpty()) startRinging(ringing) else stopRinging()

    val nm = getSystemService(NotificationManager::class.java)
    // A dismissed notification stays dismissed; a ring always shows. The service has to post
    // something once when it first starts, though, so a fresh start shows the first timer regardless.
    val fresh = anchorId == 0
    val shown = timers.filterIndexed { i, t ->
      t.status == TimerStatus.RINGING || !ClockEngine.timerDismissed(t.id) || (fresh && i == 0)
    }
    // Ringing timers first, so the foreground anchor is the loudest one.
    val ordered = shown.sortedByDescending { it.status == TimerStatus.RINGING }
    val timerNotes = ordered.map { t -> notificationId(t) to ClockNotifications.timer(this, t) }
    val showStopwatch = stopwatch.active && (!ClockEngine.stopwatchDismissed || (fresh && timerNotes.isEmpty()))
    val stopwatchNotification = if (showStopwatch) ClockNotifications.stopwatch(this, stopwatch) else null

    when {
      timerNotes.isNotEmpty() -> {
        val (anchor, note) = timerNotes.first()
        promote(anchor, note)
        timerNotes.drop(1).forEach { (id, n) -> nm.notify(id, n) }
        if (stopwatchNotification != null) nm.notify(ClockNotifications.ID_STOPWATCH, stopwatchNotification)
        else if (!stopwatch.active) nm.cancel(ClockNotifications.ID_STOPWATCH)
      }
      stopwatchNotification != null -> promote(ClockNotifications.ID_STOPWATCH, stopwatchNotification)
      // Running, but the user dismissed what was showing: keep running quietly.
      timers.isNotEmpty() || stopwatch.active -> Unit
      else -> {
        // Started for a change that was undone before we ran: Android still requires one
        // startForeground call before the service may stop.
        if (anchorId == 0) {
          promote(ClockNotifications.ID_STOPWATCH, ClockNotifications.stopwatch(this, StopwatchState(StopwatchStatus.PAUSED)))
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
    }
    // Clear every timer notification that no longer applies: ended, dismissed, or running vs. ringing.
    val keep = timerNotes.map { it.first }.toSet()
    (ClockNotifications.allTimerIds() + ClockNotifications.LEGACY_TIMER_IDS).filterNot { it in keep }.forEach(nm::cancel)

    handler.removeCallbacks(progressTick)
    if (ClockNotifications.liveUpdates && shown.any { it.status == TimerStatus.RUNNING }) handler.postDelayed(progressTick, 1_000)
  }

  private fun notificationId(t: TimerState) =
    if (t.status == TimerStatus.RINGING) ClockNotifications.ringId(t) else ClockNotifications.timerId(t)

  private fun notifyTimers(running: List<TimerState>) {
    val nm = getSystemService(NotificationManager::class.java)
    running.filterNot { ClockEngine.timerDismissed(it.id) }.forEach { nm.notify(ClockNotifications.timerId(it), ClockNotifications.timer(this, it)) }
  }

  private fun promote(id: Int, notification: Notification) {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
    } else {
      0
    }
    ServiceCompat.startForeground(this, id, notification, type)
    anchorId = id
  }

  /** One sound for however many timers are ringing; each ring still stops on its own limit. */
  private fun startRinging(ringing: List<TimerState>) {
    handler.removeCallbacks(ringLimit)
    val oldest = ringing.minOf { it.endAt }
    val left = ClockEngine.RING_LIMIT_MS - (System.currentTimeMillis() - oldest)
    handler.postDelayed(ringLimit, left.coerceAtLeast(1_000))
    if (player != null) return
    acquireWakeLock()
    val settings = AlarmStore.get(this).settings()
    player = AlarmSound.player(this, AlarmSound.resolve(this, settings.defaultSoundUri))?.apply { start() }
    AlarmSound.vibrate(this)
  }

  private fun stopRinging() {
    handler.removeCallbacks(ringLimit)
    if (player == null && wakeLock == null) return
    AlarmSound.release(player)
    player = null
    AlarmSound.stopVibrating(this)
    wakeLock?.let { if (it.isHeld) it.release() }
    wakeLock = null
  }

  private fun acquireWakeLock() {
    if (wakeLock?.isHeld == true) return
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "chronos:timer").apply {
      setReferenceCounted(false)
      acquire(ClockEngine.RING_LIMIT_MS + 60_000)
    }
  }

  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null)
    stopRinging()
    if (instance === this) instance = null
    super.onDestroy()
  }

  companion object {
    private const val TAG = "ChronosClockService"

    @Volatile private var instance: ClockService? = null
    private val main = Handler(Looper.getMainLooper())

    /** Applies the current state: refreshes a running service, or starts one if needed. */
    fun sync(context: Context) {
      val running = instance
      if (running != null) {
        main.post { running.refresh() }
        return
      }
      if (!ClockEngine.anyActive()) return
      val app = context.applicationContext
      try {
        ContextCompat.startForegroundService(app, Intent(app, ClockService::class.java))
      } catch (e: Exception) {
        // Android 12+ refuses some background starts; the exact alarm still rings the timer.
        Log.w(TAG, "could not start the clock service", e)
      }
    }
  }
}

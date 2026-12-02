package expo.modules.chronosalarms.clock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * The single owner of timer and stopwatch state. Every change is persisted, mirrored to the
 * foreground service's notifications, and reported to JS; JS only renders.
 */
object ClockEngine {
  private const val TAG = "ChronosClock"
  private const val MINUTE = 60_000L
  /** A timer left ringing this long stops on its own. */
  const val RING_LIMIT_MS = 10 * MINUTE
  /** One per style: each live timer owns a distinct look. */
  const val MAX_TIMERS = 6
  private const val TIMER_REQUEST_CODE = 11

  private val _timers = MutableStateFlow<List<TimerState>>(emptyList())
  private val _stopwatch = MutableStateFlow(StopwatchState())
  /** Live timers in the order they were started. Stopped or cancelled timers are removed. */
  val timers: StateFlow<List<TimerState>> = _timers.asStateFlow()
  val stopwatch: StateFlow<StopwatchState> = _stopwatch.asStateFlow()

  @Volatile private var loaded = false

  /** Called with "timer" or "stopwatch" after a change; the JS module forwards it as an event. */
  @Volatile var listener: ((String) -> Unit)? = null

  /**
   * Timers whose notification the user swiped away, by id, and the stopwatch's. A dismissed
   * notification stays gone (Live Update rules: don't repost a dismissed notification) until that
   * clock starts over or the timer rings.
   */
  private val dismissedTimers = java.util.Collections.synchronizedSet(mutableSetOf<String>())
  @Volatile var stopwatchDismissed = false

  fun timerDismissed(id: String) = id in dismissedTimers

  fun notificationDismissed(kind: String, timerId: String? = null) {
    if (kind == "timer") timerId?.let(dismissedTimers::add) else stopwatchDismissed = true
  }

  /** Reads the saved state once per process. Safe to call from any entry point. */
  @Synchronized
  fun load(context: Context) {
    if (loaded) return
    val store = ClockStore.get(context)
    val now = System.currentTimeMillis()
    val saved = store.timers()
    // A ring from before the process died that nobody stopped is long over.
    val kept = saved.filterNot { it.status == TimerStatus.RINGING && now - it.endAt > RING_LIMIT_MS }
    if (kept != saved) store.saveTimers(kept) else if (saved.isNotEmpty()) store.saveTimers(saved)
    _timers.value = kept
    _stopwatch.value = store.stopwatch()
    loaded = true
  }

  /** After app start, boot or a time change: re-arm the timer alarms and the ongoing notification. */
  fun restore(context: Context) {
    load(context)
    scheduleTimerAlarms(context, _timers.value)
    if (anyActive()) ClockService.sync(context)
  }

  fun anyActive(): Boolean = _timers.value.isNotEmpty() || _stopwatch.value.active

  fun timer(id: String): TimerState? = _timers.value.firstOrNull { it.id == id }

  // region Timer

  /** Adds a countdown with the first free style. Returns null when every style is taken. */
  fun startTimer(context: Context, durationMs: Long): TimerState? {
    load(context)
    val ms = durationMs.coerceIn(1_000L, 100 * 60 * MINUTE)
    val now = System.currentTimeMillis()
    var added: TimerState? = null
    updateTimers(context) { list ->
      val used = list.map { it.style }.toSet()
      val style = (0 until MAX_TIMERS).firstOrNull { it !in used } ?: return@updateTimers null
      val t = TimerState(
        id = UUID.randomUUID().toString(),
        style = style,
        status = TimerStatus.RUNNING,
        totalMs = ms,
        endAt = now + ms,
        lastMs = ms
      )
      added = t
      list + t
    }
    return added
  }

  fun pauseTimer(context: Context, id: String) = updateTimer(context, id) { t ->
    if (t.status != TimerStatus.RUNNING) null
    else t.copy(status = TimerStatus.PAUSED, remainingMs = t.remaining().coerceAtLeast(0))
  }

  fun resumeTimer(context: Context, id: String) = updateTimer(context, id) { t ->
    if (t.status != TimerStatus.PAUSED) null
    else t.copy(status = TimerStatus.RUNNING, endAt = System.currentTimeMillis() + t.remainingMs)
  }

  /** "+1 min". While ringing it starts a fresh one-minute countdown, like the system clock. */
  fun addMinute(context: Context, id: String) = updateTimer(context, id) { t ->
    when (t.status) {
      TimerStatus.RUNNING -> t.copy(endAt = t.endAt + MINUTE, totalMs = t.totalMs + MINUTE)
      TimerStatus.PAUSED -> t.copy(remainingMs = t.remainingMs + MINUTE, totalMs = t.totalMs + MINUTE)
      TimerStatus.RINGING -> t.copy(status = TimerStatus.RUNNING, endAt = System.currentTimeMillis() + MINUTE, totalMs = MINUTE)
      TimerStatus.IDLE -> null
    }
  }

  /** Cancel while counting, or Stop while ringing: the timer is removed. */
  fun resetTimer(context: Context, id: String) = updateTimers(context) { list ->
    if (list.none { it.id == id }) null else list.filterNot { it.id == id }
  }

  /** Stops every timer that is ringing, e.g. from the voice "stop the timer". */
  fun stopRinging(context: Context) = updateTimers(context) { list ->
    if (list.none { it.status == TimerStatus.RINGING }) null else list.filterNot { it.status == TimerStatus.RINGING }
  }

  /** Removes rings that have gone on for [RING_LIMIT_MS]. */
  fun expireRings(context: Context) = updateTimers(context) { list ->
    val now = System.currentTimeMillis()
    val kept = list.filterNot { it.status == TimerStatus.RINGING && now - it.endAt >= RING_LIMIT_MS - 1_000 }
    if (kept.size == list.size) null else kept
  }

  /** An exact alarm fired: every countdown that really is over starts ringing. */
  fun fireTimers(context: Context) = updateTimers(context) { list ->
    val now = System.currentTimeMillis()
    // Fired early, e.g. after the clock changed, leaves a timer to wait for its real end.
    val next = list.map { t -> if (t.status == TimerStatus.RUNNING && t.remaining(now) <= 1_000) t.copy(status = TimerStatus.RINGING) else t }
    if (next == list) {
      // Nothing changed, but re-arm in case the alarm fired early.
      scheduleTimerAlarms(context, list)
      null
    } else next
  }

  private fun updateTimer(context: Context, id: String, transform: (TimerState) -> TimerState?) =
    updateTimers(context) { list ->
      val i = list.indexOfFirst { it.id == id }
      if (i < 0) return@updateTimers null
      val next = transform(list[i]) ?: return@updateTimers null
      list.toMutableList().also { it[i] = next }
    }

  private fun updateTimers(context: Context, transform: (List<TimerState>) -> List<TimerState>?) {
    load(context)
    val next = synchronized(this) {
      val before = _timers.value
      val next = transform(before) ?: return
      // A new countdown, a ring or an end brings that timer's notification back.
      val beforeById = before.associateBy { it.id }
      next.forEach { t ->
        val was = beforeById[t.id]
        if (was == null || t.status == TimerStatus.RINGING || was.status == TimerStatus.RINGING) dismissedTimers.remove(t.id)
      }
      dismissedTimers.retainAll(next.map { it.id }.toSet())
      _timers.value = next
      ClockStore.get(context).saveTimers(next)
      next
    }
    scheduleTimerAlarms(context, next)
    ClockService.sync(context)
    listener?.let { runCatching { it("timer") } }
  }

  /** One exact alarm per style slot, for the running timer in it. */
  private fun scheduleTimerAlarms(context: Context, timers: List<TimerState>) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    for (slot in 0 until MAX_TIMERS) {
      val pi = timerPendingIntent(context, slot)
      val t = timers.firstOrNull { it.style == slot && it.status == TimerStatus.RUNNING }
      if (t == null) {
        am.cancel(pi)
        continue
      }
      try {
        // Exact and allowed in Doze, without taking over the lock screen's "next alarm".
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.endAt, pi)
      } catch (e: SecurityException) {
        Log.w(TAG, "exact alarm not permitted, falling back", e)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.endAt, pi)
      }
    }
  }

  private fun timerPendingIntent(context: Context, slot: Int): PendingIntent {
    val intent = Intent(context, ClockActionReceiver::class.java).setAction(ClockActionReceiver.TIMER_FIRE)
    // Slot 0 keeps the request code the single timer used, so an alarm armed before the update is replaced.
    return PendingIntent.getBroadcast(
      context,
      TIMER_REQUEST_CODE + slot * 100,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }

  // endregion

  // region Stopwatch

  fun startStopwatch(context: Context) = updateStopwatch(context) { s ->
    if (s.status == StopwatchStatus.RUNNING) null
    else s.copy(status = StopwatchStatus.RUNNING, startedAt = System.currentTimeMillis())
  }

  fun pauseStopwatch(context: Context) = updateStopwatch(context) { s ->
    if (s.status != StopwatchStatus.RUNNING) null
    else s.copy(status = StopwatchStatus.PAUSED, accumulatedMs = s.elapsed(), startedAt = 0)
  }

  fun lapStopwatch(context: Context) = updateStopwatch(context) { s ->
    if (s.status != StopwatchStatus.RUNNING || s.laps.size >= MAX_LAPS) null
    else s.copy(laps = s.laps + s.elapsed())
  }

  fun resetStopwatch(context: Context) = updateStopwatch(context) { s ->
    if (s.status == StopwatchStatus.IDLE) null else StopwatchState()
  }

  private fun updateStopwatch(context: Context, transform: (StopwatchState) -> StopwatchState?) {
    load(context)
    synchronized(this) {
      val next = transform(_stopwatch.value) ?: return
      if (_stopwatch.value.status == StopwatchStatus.IDLE || next.status == StopwatchStatus.IDLE) stopwatchDismissed = false
      _stopwatch.value = next
      ClockStore.get(context).saveStopwatch(next)
    }
    ClockService.sync(context)
    listener?.let { runCatching { it("stopwatch") } }
  }

  private const val MAX_LAPS = 999

  // endregion
}

package expo.modules.chronosalarms.voice

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import expo.modules.chronosalarms.clock.ClockEngine
import expo.modules.chronosalarms.clock.StopwatchStatus
import expo.modules.chronosalarms.clock.TimerState
import expo.modules.chronosalarms.clock.TimerStatus
import expo.modules.chronosalarms.data.Alarm
import expo.modules.chronosalarms.data.AlarmKind
import expo.modules.chronosalarms.data.AlarmStore
import expo.modules.chronosalarms.ringing.Notifications
import expo.modules.chronosalarms.ringing.RingingService
import expo.modules.chronosalarms.ringing.RingingState
import expo.modules.chronosalarms.schedule.AlarmScheduler
import expo.modules.chronosalarms.schedule.ChronosEvents
import java.util.Calendar

/**
 * What a voice, Assistant or shortcut request did. [message] is shown as a toast (null: say
 * nothing), [open] is a chronos:// path to show afterwards (null: stay in the background).
 */
data class Outcome(val message: String?, val open: String? = null)

/**
 * The clock commands other apps can send Chronos, applied straight to the native stores so they
 * work without starting React. Each one mirrors what the matching button in the app does.
 */
object ClockCommands {
  private const val MAX_TIMER_SECONDS = 100 * 60 * 60

  // region Alarms

  data class AlarmRequest(
    val hour: Int,
    val minute: Int,
    val label: String?,
    /** Monday = bit 0 … Sunday = bit 6, or 0 for a one-time alarm. */
    val days: Int,
    val soundUri: String?,
    val vibrate: Boolean?
  )

  /**
   * Creates the alarm, or turns on an identical one rather than adding a duplicate (asking twice
   * for "7 AM" should leave one 7 AM alarm).
   */
  fun setAlarm(context: Context, req: AlarmRequest): Pair<Alarm, Long?> {
    val store = AlarmStore.get(context)
    val kind = if (req.days != 0) AlarmKind.REPEAT else AlarmKind.ONCE
    val label = req.label?.trim().orEmpty()
    val existing = store.alarms().firstOrNull {
      it.hour == req.hour && it.minute == req.minute && it.kind == kind &&
        (kind != AlarmKind.REPEAT || it.days == req.days) &&
        it.label.equals(label, ignoreCase = true)
    }
    val soundTitle = req.soundUri?.let { soundTitle(context, it) }
    val draft = (existing ?: Alarm(id = java.util.UUID.randomUUID().toString(), hour = req.hour, minute = req.minute))
      .copy(
        label = label,
        kind = kind,
        days = req.days,
        date = null,
        enabled = true,
        soundUri = req.soundUri ?: existing?.soundUri,
        soundTitle = soundTitle ?: existing?.soundTitle,
        vibrate = req.vibrate ?: existing?.vibrate ?: true
      )
    val saved = store.upsert(draft)
    AlarmScheduler.cancelSnooze(context, saved)
    store.removePendingRing(saved.id)
    Notifications.cancelSnoozed(context, saved.id)
    val at = AlarmScheduler.schedule(context, saved)
    ChronosEvents.emitAlarmsChanged()
    return saved to at
  }

  /** Which alarms a "dismiss" request names. */
  sealed interface AlarmQuery {
    data object Next : AlarmQuery
    data object All : AlarmQuery
    /** [pm] is null when the caller did not say AM or PM. */
    data class Time(val hour: Int, val minute: Int, val pm: Boolean?) : AlarmQuery
    data class Label(val label: String) : AlarmQuery
  }

  /**
   * "Turn off my alarm". A ringing alarm is only stopped here when it has no wake-up check;
   * otherwise its ringing screen comes up, because skipping the check by voice would defeat it.
   * For upcoming alarms: a snooze is cancelled, and one-time alarms are turned off. Repeating
   * alarms are turned off only when named by time or label, never by "next" or "all".
   */
  fun dismissAlarm(context: Context, query: AlarmQuery): Outcome {
    RingingState.session.value?.let { session ->
      val challenge = session.challenge
      if (challenge == expo.modules.chronosalarms.data.Challenge.OFF) {
        RingingService.send(context, RingingService.ACTION_DISMISS)
        return Outcome("Alarm stopped")
      }
      return Outcome("Finish the wake-up check to stop this alarm", open = RINGING)
    }

    val store = AlarmStore.get(context)
    val snoozed = store.pendingRings().map { it.alarmId }.toSet()
    val enabled = store.alarms().filter { it.enabled || it.id in snoozed }
    val targets: List<Alarm> = when (query) {
      AlarmQuery.Next -> listOfNotNull(AlarmScheduler.nextUpcoming(context)?.first)
      AlarmQuery.All -> enabled
      is AlarmQuery.Time -> enabled.filter { it.minute == query.minute && hourMatches(it.hour, query.hour, query.pm) }
      is AlarmQuery.Label -> enabled.filter { it.label.isNotBlank() && it.label.contains(query.label.trim(), ignoreCase = true) }
    }
    if (targets.isEmpty()) return Outcome("No matching alarm", open = ALARMS)

    val named = query is AlarmQuery.Time || query is AlarmQuery.Label
    var changed = 0
    var keptRepeating = 0
    for (alarm in targets) {
      if (alarm.id in snoozed) {
        AlarmScheduler.cancelSnooze(context, alarm)
        store.removePendingRing(alarm.id)
        Notifications.cancelSnoozed(context, alarm.id)
        changed++
        // A snoozed one-time alarm is finished once its snooze is gone.
        if (alarm.kind == AlarmKind.REPEAT) continue
      }
      if (alarm.kind == AlarmKind.REPEAT && !named) {
        keptRepeating++
        continue
      }
      if (alarm.enabled) {
        val off = store.upsert(alarm.copy(enabled = false))
        AlarmScheduler.cancel(context, off)
        changed++
      }
    }
    if (changed > 0) ChronosEvents.emitAlarmsChanged()
    return when {
      changed == 0 -> Outcome("Repeating alarms stay on. Turn them off in Chronos.", open = ALARMS)
      keptRepeating > 0 -> Outcome("Turned off $changed alarm${plural(changed)}. Repeating alarms stay on.")
      else -> Outcome("Turned off $changed alarm${plural(changed)}")
    }
  }

  /** Snoozes the ringing alarm, within the snooze limit set in Chronos. */
  fun snoozeAlarm(context: Context, minutes: Int?): Outcome {
    val session = RingingState.session.value ?: return Outcome("No alarm is ringing")
    if (session.snoozesLeft <= 0) return Outcome("No snoozes left", open = RINGING)
    RingingService.send(context, RingingService.ACTION_SNOOZE) {
      putExtra(RingingService.EXTRA_MINUTES, minutes ?: -1)
    }
    val m = (minutes ?: session.snoozeMinutes).coerceIn(1, 60)
    return Outcome("Snoozed for $m min")
  }

  // endregion

  // region Timer and stopwatch

  /** Adds a countdown beside any already running. */
  fun startTimer(context: Context, seconds: Int): Outcome {
    val s = seconds.coerceIn(1, MAX_TIMER_SECONDS)
    val t = ClockEngine.startTimer(context, s * 1000L)
      ?: return Outcome("You already have ${ClockEngine.MAX_TIMERS} timers", TIMER)
    return Outcome("${t.name()} set for ${formatDuration(s)}")
  }

  /** Stops every ringing timer; with none ringing, cancels the most recent countdown. */
  fun dismissTimer(context: Context): Outcome {
    ClockEngine.load(context)
    val timers = ClockEngine.timers.value
    val ringing = timers.count { it.status == TimerStatus.RINGING }
    if (ringing > 0) {
      ClockEngine.stopRinging(context)
      return Outcome(if (ringing == 1) "Timer stopped" else "$ringing timers stopped")
    }
    val last = timers.lastOrNull() ?: return Outcome("No timer is running")
    ClockEngine.resetTimer(context, last.id)
    return Outcome("${last.name()} cancelled")
  }

  /** The timer a bare "pause/resume/add a minute" means: ringing first, then the newest that fits. */
  private fun targetTimer(accept: (TimerState) -> Boolean): TimerState? {
    val timers = ClockEngine.timers.value.filter(accept)
    return timers.firstOrNull { it.status == TimerStatus.RINGING } ?: timers.lastOrNull()
  }

  /** In-app features reachable from App Actions ("open stopwatch in Chronos") and shortcuts. */
  fun feature(context: Context, id: String): Outcome {
    ClockEngine.load(context)
    val sw = ClockEngine.stopwatch.value
    return when (id) {
      "alarms" -> Outcome(null, ALARMS)
      "new_alarm" -> Outcome(null, "alarm/new")
      "timer" -> Outcome(null, TIMER)
      "stopwatch" -> Outcome(null, STOPWATCH)
      "settings" -> Outcome(null, "settings")
      "start_stopwatch" -> {
        if (sw.status == StopwatchStatus.RUNNING) Outcome("Stopwatch is already running", STOPWATCH)
        else { ClockEngine.startStopwatch(context); Outcome(null, STOPWATCH) }
      }
      "pause_stopwatch" -> {
        if (sw.status != StopwatchStatus.RUNNING) Outcome("Stopwatch isn't running", STOPWATCH)
        else { ClockEngine.pauseStopwatch(context); Outcome(null, STOPWATCH) }
      }
      "lap_stopwatch" -> {
        if (sw.status != StopwatchStatus.RUNNING) Outcome("Stopwatch isn't running", STOPWATCH)
        else { ClockEngine.lapStopwatch(context); Outcome("Lap ${sw.laps.size + 1}", STOPWATCH) }
      }
      "reset_stopwatch" -> {
        ClockEngine.resetStopwatch(context)
        Outcome(null, STOPWATCH)
      }
      "pause_timer" -> {
        val t = targetTimer { it.status == TimerStatus.RUNNING }
        if (t == null) Outcome("No timer is running", TIMER)
        else { ClockEngine.pauseTimer(context, t.id); Outcome(null, TIMER) }
      }
      "resume_timer" -> {
        val t = targetTimer { it.status == TimerStatus.PAUSED }
        if (t == null) Outcome("No timer is paused", TIMER)
        else { ClockEngine.resumeTimer(context, t.id); Outcome(null, TIMER) }
      }
      "add_timer_minute" -> {
        val t = targetTimer { true }
        if (t == null) Outcome("No timer is running", TIMER)
        else { ClockEngine.addMinute(context, t.id); Outcome("Added 1 minute", TIMER) }
      }
      "cancel_timer" -> dismissTimer(context).copy(open = TIMER)
      else -> Outcome(null, ALARMS)
    }
  }

  // endregion

  // region Helpers

  const val ALARMS = "alarms"
  const val TIMER = "timer"
  const val STOPWATCH = "stopwatch"
  /** Not a route: the activity opens the native ringing screen for it. */
  const val RINGING = "#ringing"

  /** Calendar.SUNDAY … SATURDAY, as AlarmClock.EXTRA_DAYS sends them, to Chronos's Monday-first mask. */
  fun daysMask(calendarDays: Collection<Int>?): Int =
    calendarDays.orEmpty()
      .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
      .fold(0) { mask, d -> mask or (1 shl ((d + 5) % 7)) }

  private fun hourMatches(alarmHour: Int, hour: Int, pm: Boolean?): Boolean = when (pm) {
    null -> alarmHour == hour || (hour in 1..12 && alarmHour % 12 == hour % 12)
    true -> alarmHour == (hour % 12) + 12
    false -> alarmHour == hour % 12
  }

  private fun soundTitle(context: Context, uri: String): String? =
    runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()

  fun formatDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return listOfNotNull(
      h.takeIf { it > 0 }?.let { "$it hr" },
      m.takeIf { it > 0 }?.let { "$it min" },
      s.takeIf { it > 0 || (h == 0 && m == 0) }?.let { "$it sec" }
    ).joinToString(" ")
  }

  private fun plural(n: Int) = if (n == 1) "" else "s"

  // endregion
}

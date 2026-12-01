package expo.modules.chronosalarms.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.util.Log
import android.widget.Toast
import expo.modules.chronosalarms.clock.ClockNotifications
import expo.modules.chronosalarms.ui.RingingActivity
import expo.modules.chronosalarms.voice.ClockCommands.AlarmQuery

/**
 * Entry point for clock requests from other apps: Google Assistant ("set an alarm for 7"),
 * Gemini, launchers, automation apps, and Chronos's own App Actions and shortcuts.
 *
 * It has no UI (Theme.NoDisplay): it applies the request to the native stores, shows a toast,
 * opens Chronos only when the caller wants UI, and finishes in the same frame. Callers need the
 * SET_ALARM permission, as Android's AlarmClock contract requires.
 */
class ClockIntentActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val outcome = runCatching { handle(intent) }
      .onFailure { Log.e(TAG, "could not handle ${intent?.action}", it) }
      .getOrDefault(Outcome("Chronos couldn't do that"))
    outcome.message?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show() }
    outcome.open?.let(::open)
    finish()
  }

  private fun handle(intent: Intent?): Outcome {
    intent ?: return Outcome(null)
    // Sent by the "Default clock app" screen only to bring up the chooser: nothing to do.
    if (intent.getBooleanExtra(DefaultClock.EXTRA_CHOOSE_DEFAULT, false)) return Outcome(null)
    val skipUi = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
    // With SKIP_UI the caller (usually Assistant) confirms by voice and expects no screen.
    fun maybe(path: String) = if (skipUi) null else path

    return when (intent.action) {
      AlarmClock.ACTION_SET_ALARM -> {
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
        if (hour !in 0..23) return Outcome(null, "alarm/new")
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0).coerceIn(0, 59)
        val ringtone = intent.getStringExtra(AlarmClock.EXTRA_RINGTONE)
        val req = ClockCommands.AlarmRequest(
          hour = hour,
          minute = minute,
          label = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE),
          days = ClockCommands.daysMask(intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)),
          // A silent alarm can't wake anyone, so "silent" keeps the usual sound.
          soundUri = ringtone?.takeIf { it.isNotBlank() && it != AlarmClock.VALUE_RINGTONE_SILENT },
          vibrate = if (intent.hasExtra(AlarmClock.EXTRA_VIBRATE)) intent.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, true) else null
        )
        val (_, at) = ClockCommands.setAlarm(this, req)
        val message = at?.let { "Alarm set for ${timeUntil(it)} from now" } ?: "Alarm saved"
        Outcome(message, maybe(ClockCommands.ALARMS))
      }

      AlarmClock.ACTION_SET_TIMER -> {
        val seconds = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1)
        if (seconds <= 0) return Outcome(null, ClockCommands.TIMER)
        ClockCommands.startTimer(this, seconds).copy(open = maybe(ClockCommands.TIMER))
      }

      AlarmClock.ACTION_SHOW_ALARMS -> Outcome(null, ClockCommands.ALARMS)
      AlarmClock.ACTION_SHOW_TIMERS -> Outcome(null, ClockCommands.TIMER)

      AlarmClock.ACTION_DISMISS_ALARM -> {
        val query = when (intent.getStringExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE)) {
          AlarmClock.ALARM_SEARCH_MODE_NEXT -> AlarmQuery.Next
          AlarmClock.ALARM_SEARCH_MODE_ALL -> AlarmQuery.All
          AlarmClock.ALARM_SEARCH_MODE_TIME -> AlarmQuery.Time(
            hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1),
            minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0),
            pm = if (intent.hasExtra(AlarmClock.EXTRA_IS_PM)) intent.getBooleanExtra(AlarmClock.EXTRA_IS_PM, false) else null
          )
          AlarmClock.ALARM_SEARCH_MODE_LABEL ->
            intent.getStringExtra(AlarmClock.EXTRA_MESSAGE)?.takeIf { it.isNotBlank() }?.let { AlarmQuery.Label(it) }
          // No search mode: a ringing alarm if there is one, else let the user pick.
          else -> if (expo.modules.chronosalarms.ringing.RingingState.session.value != null) AlarmQuery.Next else null
        } ?: return Outcome(null, ClockCommands.ALARMS)
        ClockCommands.dismissAlarm(this, query)
      }

      AlarmClock.ACTION_SNOOZE_ALARM -> {
        val minutes = intent.getIntExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, -1).takeIf { it > 0 }
        ClockCommands.snoozeAlarm(this, minutes)
      }

      AlarmClock.ACTION_DISMISS_TIMER -> ClockCommands.dismissTimer(this)

      ACTION_FEATURE -> {
        val feature = intent.getStringExtra(EXTRA_FEATURE)
          ?: intent.data?.lastPathSegment
          ?: return Outcome(null, ClockCommands.ALARMS)
        // App Actions sends the matched inventory shortcut id ("feature_start_stopwatch"), or the
        // spoken words ("start stopwatch") when nothing matched; both name the same feature.
        val id = feature.trim().lowercase().removePrefix("feature_").replace(Regex("\\s+"), "_")
        ClockCommands.feature(this, id)
      }

      else -> Outcome(null)
    }
  }

  private fun open(path: String) {
    runCatching {
      if (path == ClockCommands.RINGING) {
        startActivity(Intent(this, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return
      }
      // Home reads ?tab= from these, same as the launcher shortcuts and notifications.
      startActivity(
        ClockNotifications.deepLink(this, path)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      )
    }.onFailure { Log.w(TAG, "could not open $path", it) }
  }

  /** "7 hr 5 min", like the system clock's confirmation. */
  private fun timeUntil(at: Long): String {
    val minutes = ((at - System.currentTimeMillis() + 59_999) / 60_000).toInt().coerceAtLeast(1)
    return ClockCommands.formatDuration(minutes * 60)
  }

  companion object {
    private const val TAG = "ChronosIntents"

    /** Chronos's own action for App Actions (OPEN_APP_FEATURE) and launcher shortcuts. */
    const val ACTION_FEATURE = "app.chronos.action.FEATURE"
    const val EXTRA_FEATURE = "feature"
  }
}

package expo.modules.chronosalarms.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The timers' exact alarms, and the buttons on the timer and stopwatch notifications. */
class ClockActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val id = intent.getStringExtra(EXTRA_TIMER_ID)
    when (intent.action) {
      TIMER_FIRE -> ClockEngine.fireTimers(context)
      TIMER_PAUSE -> id?.let { ClockEngine.pauseTimer(context, it) }
      TIMER_RESUME -> id?.let { ClockEngine.resumeTimer(context, it) }
      TIMER_ADD -> id?.let { ClockEngine.addMinute(context, it) }
      TIMER_RESET -> id?.let { ClockEngine.resetTimer(context, it) }
      STOPWATCH_START -> ClockEngine.startStopwatch(context)
      STOPWATCH_PAUSE -> ClockEngine.pauseStopwatch(context)
      STOPWATCH_LAP -> ClockEngine.lapStopwatch(context)
      STOPWATCH_RESET -> ClockEngine.resetStopwatch(context)
      TIMER_DISMISSED -> ClockEngine.notificationDismissed("timer", id)
      STOPWATCH_DISMISSED -> ClockEngine.notificationDismissed("stopwatch")
    }
  }

  companion object {
    private const val P = "expo.modules.chronosalarms.clock."
    /** Which timer a notification button acts on. */
    const val EXTRA_TIMER_ID = P + "TIMER_ID"
    const val TIMER_FIRE = P + "TIMER_FIRE"
    const val TIMER_PAUSE = P + "TIMER_PAUSE"
    const val TIMER_RESUME = P + "TIMER_RESUME"
    const val TIMER_ADD = P + "TIMER_ADD"
    const val TIMER_RESET = P + "TIMER_RESET"
    const val STOPWATCH_START = P + "STOPWATCH_START"
    const val STOPWATCH_PAUSE = P + "STOPWATCH_PAUSE"
    const val STOPWATCH_LAP = P + "STOPWATCH_LAP"
    const val STOPWATCH_RESET = P + "STOPWATCH_RESET"
    const val TIMER_DISMISSED = P + "TIMER_DISMISSED"
    const val STOPWATCH_DISMISSED = P + "STOPWATCH_DISMISSED"
  }
}

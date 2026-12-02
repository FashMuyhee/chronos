package expo.modules.chronosalarms.clock

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Timer and stopwatch persistence, in device-protected storage like AlarmStore. */
class ClockStore private constructor(context: Context) {
  private val prefs: SharedPreferences =
    context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  @Synchronized
  fun timers(): List<TimerState> {
    prefs.getString(KEY_TIMERS, null)?.let { raw ->
      return runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { TimerState.fromJson(arr.getJSONObject(it)) }.filter { it.active && it.id.isNotEmpty() }
      }.getOrDefault(emptyList())
    }
    // Before 1.2 there was one timer under KEY_TIMER: carry a live one over as the first slot.
    val legacy = prefs.getString(KEY_TIMER, null)
      ?.let { runCatching { TimerState.fromJson(JSONObject(it)) }.getOrNull() }
      ?.takeIf { it.active }
      ?.copy(id = UUID.randomUUID().toString(), style = 0)
    return listOfNotNull(legacy)
  }

  @Synchronized
  fun saveTimers(timers: List<TimerState>) {
    val arr = JSONArray().apply { timers.forEach { put(it.toJson()) } }
    prefs.edit().putString(KEY_TIMERS, arr.toString()).remove(KEY_TIMER).apply()
  }

  @Synchronized
  fun stopwatch(): StopwatchState =
    prefs.getString(KEY_STOPWATCH, null)?.let { runCatching { StopwatchState.fromJson(JSONObject(it)) }.getOrNull() }
      ?: StopwatchState()

  @Synchronized
  fun saveStopwatch(state: StopwatchState) {
    prefs.edit().putString(KEY_STOPWATCH, state.toJson().toString()).apply()
  }

  companion object {
    private const val PREFS = "chronos_clock"
    private const val KEY_TIMER = "timer"
    private const val KEY_TIMERS = "timers"
    private const val KEY_STOPWATCH = "stopwatch"

    @Volatile private var instance: ClockStore? = null

    fun get(context: Context): ClockStore =
      instance ?: synchronized(this) {
        instance ?: ClockStore(context.applicationContext).also { instance = it }
      }
  }
}

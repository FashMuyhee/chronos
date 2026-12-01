package expo.modules.chronosalarms.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings

/**
 * Android has no "default clock app" role (RoleManager covers browser, dialer, SMS, home, notes
 * and so on, but not clocks). Instead, each clock intent has its own preferred app: the one the
 * user picked with "Always" in the system chooser. Being the default clock means holding that
 * choice for every action below.
 */
object DefaultClock {
  /** The actions that matter, most important first: Assistant sends the first two. */
  val ACTIONS = listOf(
    AlarmClock.ACTION_SET_ALARM,
    AlarmClock.ACTION_SET_TIMER,
    AlarmClock.ACTION_SHOW_ALARMS,
    AlarmClock.ACTION_DISMISS_ALARM,
    AlarmClock.ACTION_SNOOZE_ALARM,
    AlarmClock.ACTION_DISMISS_TIMER
  )

  /**
   * Marks a request sent only to make the system chooser appear. ClockIntentActivity finishes
   * without acting on it, so picking Chronos there changes nothing but the default.
   */
  const val EXTRA_CHOOSE_DEFAULT = "app.chronos.extra.CHOOSE_DEFAULT"

  /** "chronos": Chronos opens it. "ask": the chooser appears. "other": another app always opens it. */
  fun status(context: Context): List<Map<String, Any?>> {
    val pm = context.packageManager
    val own = context.packageName
    return ACTIONS.map { action ->
      val intent = Intent(action)
      val handlers = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo.packageName }
        .toSet()
      val resolved = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
      // With no preference set, resolveActivity returns the system chooser, whose package
      // ("android", or com.android.intentresolver on newer releases) is not a handler.
      val holder = when {
        resolved == own -> "chronos"
        resolved != null && resolved in handlers -> "other"
        else -> "ask"
      }
      mapOf(
        "action" to action,
        "holder" to holder,
        "appPackage" to if (holder == "other") resolved else null,
        "appName" to if (holder == "other") resolved?.let { label(pm, it) } else null
      )
    }
  }

  /**
   * Sends [action] the way another app would, so Android shows its chooser where the user can
   * pick Chronos and "Always". Returns false if nothing could be opened.
   */
  fun request(activity: Activity, action: String): Boolean = runCatching {
    activity.startActivity(Intent(action).putExtra(EXTRA_CHOOSE_DEFAULT, true))
    true
  }.getOrDefault(false)

  /** App info for the app that holds a default, where the user can clear it. */
  fun openAppInfo(activity: Activity, pkg: String): Boolean = runCatching {
    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    true
  }.getOrDefault(false)

  private fun label(pm: PackageManager, pkg: String): String =
    runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
}

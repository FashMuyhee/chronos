package expo.modules.chronosalarms.clock

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import expo.modules.chronosalarms.R
import expo.modules.chronosalarms.voice.ClockIntentActivity

/**
 * Long-press launcher shortcuts: New alarm, Timer and Stopwatch open an Expo Router deep link, so
 * JS decides what to show. Start stopwatch acts first, through [ClockIntentActivity], so it is
 * counting before the app has drawn.
 */
object AppShortcuts {
  private const val TAG = "ChronosShortcuts"

  /** [path] is a deep link to open; [feature] is a ClockCommands feature to run instead. */
  private data class Entry(
    val id: String,
    val label: String,
    val longLabel: String,
    val icon: Int,
    val path: String? = null,
    val feature: String? = null
  )

  private val entries = listOf(
    Entry("new_alarm", "New alarm", "Add an alarm", R.drawable.chronos_ic_add, path = "alarm/new"),
    Entry("timer", "Timer", "Start a timer", R.drawable.chronos_ic_hourglass_top, path = "timer"),
    Entry("stopwatch", "Stopwatch", "Open the stopwatch", R.drawable.chronos_ic_timer, path = "stopwatch"),
    Entry("start_stopwatch", "Start stopwatch", "Start the stopwatch", R.drawable.chronos_ic_play_arrow, feature = "start_stopwatch")
  )

  private fun intentFor(context: Context, e: Entry): Intent =
    if (e.feature != null) {
      Intent(context, ClockIntentActivity::class.java)
        .setAction(ClockIntentActivity.ACTION_FEATURE)
        .putExtra(ClockIntentActivity.EXTRA_FEATURE, e.feature)
    } else {
      ClockNotifications.deepLink(context, e.path ?: "")
    }

  fun publish(context: Context) {
    runCatching {
      // Launchers show at most getMaxShortcutCountPerActivity (usually 4 or 5); keep the first ones.
      val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(1)
      val shortcuts = entries.take(max).mapIndexed { rank, e ->
        ShortcutInfoCompat.Builder(context, e.id)
          .setShortLabel(e.label)
          .setLongLabel(e.longLabel)
          .setIcon(icon(context, e.icon))
          .setIntent(intentFor(context, e))
          .setRank(rank)
          .build()
      }
      ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }.onFailure { Log.w(TAG, "could not publish shortcuts", it) }
  }

  /** An adaptive icon: the glyph in onPrimaryContainer on a primaryContainer field. */
  private fun icon(context: Context, res: Int): IconCompat {
    // Adaptive icons are 108dp with the visible 72dp in the middle; draw at 4x.
    val size = 432
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(0xFFFFDADB.toInt())
    val glyph = ContextCompat.getDrawable(context, res)!!.mutate()
    glyph.setTint(0xFF3F0010.toInt())
    val g = (size * 0.4f).toInt()
    val inset = (size - g) / 2
    glyph.setBounds(inset, inset, inset + g, inset + g)
    glyph.draw(canvas)
    return IconCompat.createWithAdaptiveBitmap(bitmap)
  }
}

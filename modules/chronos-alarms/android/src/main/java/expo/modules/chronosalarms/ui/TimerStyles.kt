@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package expo.modules.chronosalarms.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.Color
import androidx.graphics.shapes.RoundedPolygon

/**
 * How each concurrent timer looks. A timer's style index is also its slot, so two live timers
 * never share one. Shape and color both change, so they stay apart without relying on color.
 *
 * Style 0 is the app's own primary palette (the single-timer look). Keep the colors of styles
 * 1-5 and the shapes in sync with src/features/clock/lib/timerStyles.ts.
 */
data class TimerStyle(
  val name: String,
  val shape: RoundedPolygon,
  /** Light and dark: accent, container, on-container. Null uses the theme's primary roles. */
  val light: Triple<Long, Long, Long>?,
  val dark: Triple<Long, Long, Long>?
)

object TimerStyles {
  val all: List<TimerStyle> by lazy {
    listOf(
      TimerStyle("Burgundy", MaterialShapes.Cookie12Sided, null, null),
      TimerStyle("Blue", MaterialShapes.Clover4Leaf, Triple(0xFF315DA8, 0xFFD8E2FF, 0xFF001A41), Triple(0xFFADC6FF, 0xFF144492, 0xFFD8E2FF)),
      TimerStyle("Green", MaterialShapes.SoftBurst, Triple(0xFF3B6939, 0xFFBCF0B4, 0xFF002105), Triple(0xFFA1D39A, 0xFF235024, 0xFFBCF0B4)),
      TimerStyle("Purple", MaterialShapes.Pentagon, Triple(0xFF6750A4, 0xFFE9DDFF, 0xFF22005D), Triple(0xFFCFBCFF, 0xFF4F378A, 0xFFE9DDFF)),
      TimerStyle("Teal", MaterialShapes.PuffyDiamond, Triple(0xFF006A6A, 0xFF9CF1F0, 0xFF002020), Triple(0xFF80D5D4, 0xFF004F4F, 0xFF9CF1F0)),
      TimerStyle("Orange", MaterialShapes.Cookie6Sided, Triple(0xFF8B5000, 0xFFFFDCBE, 0xFF2C1600), Triple(0xFFFFB871, 0xFF6A3C00, 0xFFFFDCBE))
    )
  }

  fun of(style: Int): TimerStyle = all[style.coerceIn(0, all.size - 1)]

  /** The notification accent: the light-theme accent, burgundy for style 0. */
  fun notificationAccent(style: Int): Int = ((of(style).light?.first ?: 0xFF8C1D30)).toInt()

  /** Accent, container, on-container for a style, falling back to the given theme roles. */
  fun colors(style: Int, dark: Boolean, primary: Color, container: Color, onContainer: Color): Triple<Color, Color, Color> {
    val c = (if (dark) of(style).dark else of(style).light) ?: return Triple(primary, container, onContainer)
    return Triple(Color(c.first), Color(c.second), Color(c.third))
  }
}

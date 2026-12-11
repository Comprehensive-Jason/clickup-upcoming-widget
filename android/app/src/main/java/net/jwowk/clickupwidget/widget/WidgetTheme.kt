package net.jwowk.clickupwidget.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceTheme
import androidx.glance.unit.ColorProvider
import net.jwowk.clickupwidget.R
import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.ThemeMode
import net.jwowk.clickupwidget.data.model.WidgetConfig
import net.jwowk.clickupwidget.style.Palettes
import net.jwowk.clickupwidget.style.RawPalette
import androidx.glance.color.ColorProvider as DayNight

/** Resolved widget colors for one config. */
internal class WidgetColors(
  val background: ColorProvider,
  /** Header band: the theme background at full opacity, whatever the opacity setting or background image. */
  val headerBackground: ColorProvider,
  val text: ColorProvider,
  val muted: ColorProvider,
  /** Unselected chip label / dot. */
  val faded: ColorProvider,
  val accent: ColorProvider,
  val divider: ColorProvider,
  val rowDivider: ColorProvider,
  val overdue: ColorProvider,
  val today: ColorProvider,
  val tomorrow: ColorProvider,
  val soon: ColorProvider,
  val ok: ColorProvider,
  val error: ColorProvider,
  val toastBackground: ColorProvider,
  val toastText: ColorProvider,
  val toastAction: ColorProvider,
  /** Ring color, or null for the thin gray ring. */
  val ring: (Priority) -> ColorProvider?,
  /** Badge behind a status in one of ClickUp's plain grays. Opaque: RemoteViews drops the alpha of a background tint. */
  val plainBadge: ColorProvider,
  /** A color from ClickUp (status, tag), adjusted to read as text on this background. */
  val ink: (Long) -> ColorProvider,
  /** Like [ink], but closer to the original: icons need less contrast than text. */
  val iconInk: (Long) -> ColorProvider,
)

private val BG_RES = intArrayOf(
  R.color.w_bg_00, R.color.w_bg_10, R.color.w_bg_20, R.color.w_bg_30, R.color.w_bg_40, R.color.w_bg_50,
  R.color.w_bg_60, R.color.w_bg_70, R.color.w_bg_80, R.color.w_bg_90, R.color.w_bg_100,
)

private fun argb(v: Long) = Color(v)

/** Opaque mix of [a] toward [b] by [t]. */
private fun mix(a: Long, b: Long, t: Float): Long {
  fun ch(v: Long, s: Int) = ((v shr s) and 0xFF).toFloat()
  fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * t + 0.5f).toLong().coerceIn(0, 255) shl s
  return 0xFF000000 or m(16) or m(8) or m(0)
}

/** A see-through widget's header: a second layer over the background would be less see-through than the rest. */
private val CLEAR = ColorProvider(Color.Transparent)

/** WCAG's contrast for icons. */
private const val ICON_CONTRAST = 3.0

/** Colors for [config]: Material You via GlanceTheme for SYSTEM, fixed (or day/night) palettes otherwise. */
@Composable
internal fun widgetColors(config: WidgetConfig): WidgetColors {
  val opacity = config.backgroundOpacity.coerceIn(0, 100) / 100f
  val light = Palettes.ClickUpLight
  val dark = Palettes.ClickUpDark
  if (config.theme == ThemeMode.SYSTEM) {
    val c = GlanceTheme.colors
    val q = WidgetMath.quantizeOpacity(config.backgroundOpacity)
    fun pair(f: (RawPalette) -> Long) = DayNight(day = argb(f(light)), night = argb(f(dark)))
    return WidgetColors(
      background = if (q == 100) c.widgetBackground else ColorProvider(BG_RES[q / 10]),
      headerBackground = if (q == 100) c.widgetBackground else CLEAR,
      text = c.onSurface,
      muted = c.onSurfaceVariant,
      faded = c.onSurfaceVariant,
      accent = c.primary,
      // Not c.outline: at full strength the lines compete with the tasks.
      divider = pair { Palettes.withAlpha(it.text, 0.22f) },
      rowDivider = pair { Palettes.withAlpha(it.text, 0.14f) },
      overdue = pair { it.overdue },
      today = pair { it.today },
      tomorrow = pair { it.tomorrow },
      soon = pair { it.soon },
      ok = pair { it.ok },
      error = pair { it.error },
      toastBackground = c.inverseSurface,
      toastText = c.inverseOnSurface,
      toastAction = c.inversePrimary,
      ring = { p -> Palettes.priorityRing(p, onDark = true)?.let { night -> DayNight(day = argb(Palettes.priorityRing(p, onDark = false)!!), night = argb(night)) } },
      plainBadge = pair { mix(it.background, it.text, 0.16f) },
      ink = { v -> pair { Palettes.legible(v, it.background) } },
      iconInk = { v -> pair { Palettes.legible(v, it.background, ICON_CONTRAST) } },
    )
  }
  val day = Palettes.forConfig(config, nightMode = false)!!
  val night = Palettes.forConfig(config, nightMode = true)!!
  fun pick(f: (RawPalette) -> Long): ColorProvider = DayNight(day = argb(f(day)), night = argb(f(night)))
  return WidgetColors(
    background = pick { Palettes.withAlpha(it.background, opacity) },
    headerBackground = if (opacity == 1f) pick { it.header } else CLEAR,
    text = pick { it.text },
    muted = pick { it.muted },
    faded = pick { Palettes.withAlpha(it.text, 0.40f) },
    accent = pick { it.accent },
    divider = pick { it.divider },
    rowDivider = pick { it.divider },
    overdue = pick { it.overdue },
    today = pick { it.today },
    tomorrow = pick { it.tomorrow },
    soon = pick { it.soon },
    ok = pick { it.ok },
    error = pick { it.error },
    toastBackground = pick { mix(it.background, it.text, 0.14f) },
    toastText = pick { it.text },
    toastAction = pick { it.accent },
    ring = { p -> Palettes.priorityRing(p, onDark = true)?.let { pick { pal -> Palettes.priorityRing(p, pal.isDark)!! } } },
    plainBadge = pick { mix(it.background, it.text, 0.16f) },
    ink = { v -> pick { Palettes.legible(v, it.background) } },
    iconInk = { v -> pick { Palettes.legible(v, it.background, ICON_CONTRAST) } },
  )
}

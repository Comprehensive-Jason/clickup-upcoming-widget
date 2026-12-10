package net.jwowk.clickupwidget.style

import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.ThemeMode
import net.jwowk.clickupwidget.data.model.WidgetConfig

/**
 * Raw ARGB colors for the non-dynamic themes, shared by the Glance widget and the Compose screens
 * (detail sheet, config preview) so both look the same. Derived tones are computed by consumers:
 * muted text = [text] at ~55–60% alpha, dividers = [text] at ~10%, chip fill = color at ~15–18%.
 * SYSTEM theme does not use these — it uses Material You dynamic colors.
 */
data class RawPalette(
  val background: Long,
  val text: Long,
  val accent: Long,
  /** Due chip: overdue. */
  val overdue: Long,
  /** Due chip: today. */
  val today: Long,
  /** Due date: within a week. */
  val soon: Long,
  /** "All clear" check icon. */
  val ok: Long,
  /** Error text/icon. */
  val error: Long,
  val isDark: Boolean,
  /** Due date: tomorrow. */
  val tomorrow: Long = soon,
  /** Header band. */
  val header: Long = background,
  val divider: Long = Palettes.withAlpha(text, if (isDark) 0.14f else 0.12f),
  val muted: Long = Palettes.withAlpha(text, 0.58f),
)

object Palettes {
  /** Read off Todoist's dark widget, except the accent: ClickUp's purple, to tell the two widgets apart. */
  val TodoistDark = RawPalette(
    background = 0xFF1F1F1F, header = 0xFF262626, divider = 0xFF363636,
    text = 0xFFFFFFFF, muted = 0xFFCCCCCC, accent = 0xFF9283F8,
    overdue = 0xFFFF7066, today = 0xFF25B84C, tomorrow = 0xFFFF9A14, soon = 0xFFA970FF,
    ok = 0xFF25B84C, error = 0xFFFF7066, isDark = true,
  )

  /** Todoist's light colors. */
  val TodoistLight = RawPalette(
    background = 0xFFFFFFFF, header = 0xFFFAFAFA, divider = 0xFFE6E6E6,
    text = 0xFF202020, muted = 0xFF666666, accent = 0xFF6B5BE6,
    overdue = 0xFFD1453B, today = 0xFF058527, tomorrow = 0xFFAD6200, soon = 0xFF692EC2,
    ok = 0xFF058527, error = 0xFFD1453B, isDark = false,
  )

  /** The iCUE widget defaults (ClickUpTasks.css). */
  val ClickUpDark = RawPalette(
    background = 0xFF15161C, text = 0xFFFFFFFF, accent = 0xFF9F8FFF,
    overdue = 0xFFF87171, today = 0xFFFB7185, soon = 0xFFFBBF24, ok = 0xFF4ADE80, error = 0xFFF87171,
    isDark = true,
  )

  /** Light twin of [ClickUpDark] with contrast-adjusted chips. */
  val ClickUpLight = RawPalette(
    background = 0xFFF6F6FA, text = 0xFF1B1C22, accent = 0xFF6B5BE6,
    overdue = 0xFFDC2626, today = 0xFFE11D48, soon = 0xFFB45309, ok = 0xFF16A34A, error = 0xFFDC2626,
    isDark = false,
  )

  /** Palette from the user's custom colors; due-chip colors pick the dark/light set by background luminance. */
  fun custom(config: WidgetConfig): RawPalette {
    val dark = isDark(config.backgroundColor)
    val base = if (dark) ClickUpDark else ClickUpLight
    return base.copy(
      background = config.backgroundColor,
      text = config.textColor,
      accent = config.accentColor,
      isDark = dark,
    )
  }

  /**
   * Fixed palette for a non-SYSTEM theme. For CLICKUP_AUTO returns the [nightMode] variant.
   * Returns null for SYSTEM (caller uses dynamic colors).
   */
  fun forConfig(config: WidgetConfig, nightMode: Boolean): RawPalette? = when (config.theme) {
    ThemeMode.SYSTEM -> null
    ThemeMode.TODOIST -> if (nightMode) TodoistDark else TodoistLight
    ThemeMode.CLICKUP_DARK -> ClickUpDark
    ThemeMode.CLICKUP_LIGHT -> ClickUpLight
    ThemeMode.CLICKUP_AUTO -> if (nightMode) ClickUpDark else ClickUpLight
    ThemeMode.CUSTOM -> custom(config)
  }

  /** Ring color of a task with [priority], as Todoist colors its four levels; null for the thin gray ring. */
  fun priorityRing(priority: Priority, onDark: Boolean): Long? = when (priority) {
    Priority.URGENT -> if (onDark) 0xFFFF7066 else 0xFFD1453B
    Priority.HIGH -> if (onDark) 0xFFFF9A14 else 0xFFEB8909
    Priority.NORMAL -> if (onDark) 0xFF5297FF else 0xFF246FE0
    Priority.LOW, Priority.NONE -> null
  }

  private val LIST_COLORS = longArrayOf(
    0xFF5C91FF, 0xFFAF38EB, 0xFF369307, 0xFFE05194, 0xFF158FAD, 0xFFFF9933, 0xFF6ACCBC, 0xFFDC4C3E, 0xFFFAD000, 0xFF884DFF,
  )

  /** A list's "#" color. ClickUp doesn't send list colors with tasks, so each list gets a fixed one from its id. */
  fun listColor(listId: String?): Long = LIST_COLORS[(listId.orEmpty().hashCode() and Int.MAX_VALUE) % LIST_COLORS.size]

  /**
   * ClickUp's two stock grays. It shows a status in either as a faint gray badge, so "to do" recedes, and fills
   * the badge with any other color.
   */
  fun isPlainStatus(argb: Long): Boolean = argb == 0xFF87909E || argb == 0xFFD3D3D3

  /** [argb] moved toward white (or black, on a light background) until it reads as small text on [background]. */
  fun legible(argb: Long, background: Long): Long {
    val target = if (isDark(background)) 0xFFL else 0x00L
    for (step in 0..10) {
      fun ch(shift: Int): Long { val c = (argb shr shift) and 0xFF; return (c + (target - c) * step / 10) shl shift }
      val mixed = 0xFF000000 or ch(16) or ch(8) or ch(0)
      val (a, b) = luminance(mixed) to luminance(background)
      if ((maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5) return mixed
    }
    return 0xFF000000 or (target shl 16) or (target shl 8) or target
  }

  /** Relative luminance < 0.5 → dark. */
  fun isDark(argb: Long): Boolean = luminance(argb) < 0.5

  private fun luminance(argb: Long): Double {
    fun ch(shift: Int): Double {
      val c = ((argb shr shift) and 0xFF) / 255.0
      return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
  }

  /** [argb] with its alpha replaced by [alpha] (0..1). */
  fun withAlpha(argb: Long, alpha: Float): Long {
    val a = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toLong()
    return (a shl 24) or (argb and 0x00FFFFFF)
  }
}

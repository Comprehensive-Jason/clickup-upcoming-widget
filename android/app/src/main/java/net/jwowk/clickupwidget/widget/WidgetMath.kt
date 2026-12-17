package net.jwowk.clickupwidget.widget

/** Pure sizing/layout helpers for the widget (no Android or Glance types; unit-tested on the JVM). */
internal object WidgetMath {
  /** Below this width (dp) rows drop the description preview. */
  const val NARROW_DP = 200f
  /** Below this height (dp) the subtitle is hidden. */
  const val SHORT_DP = 140f
  /** RemoteViews containers misbehave past ~10 children; never put more chips than this in one row. */
  const val MAX_CHIPS_PER_ROW = 8
  /** Chip chrome in dp: dot 6 + gap 5 + horizontal padding 2×8 + trailing spacer 4. */
  const val CHIP_CHROME_DP = 31f
  /** Glyph width estimate as a fraction of the font size. */
  const val GLYPH_EM = 0.6f

  /** Responsive flags derived from the widget's current size. */
  data class Breakpoints(val narrow: Boolean, val short: Boolean)

  fun breakpoints(widthDp: Float, heightDp: Float): Breakpoints =
    Breakpoints(narrow = widthDp < NARROW_DP, short = heightDp < SHORT_DP)

  /** Multiplier for the base text sizes: config.textScale (80..140 %). The same at every width, as in Todoist. */
  fun textScale(textScalePercent: Int): Float = textScalePercent.coerceIn(80, 140) / 100f

  /**
   * Which parts of a line fit in [roomDp]: those with the lowest [ranks] first, each whole or not at all, so a
   * part that doesn't fit leaves its room to smaller ones. Returns indexes into [widths], in line order.
   */
  fun fitParts(widths: List<Float>, ranks: List<Int>, roomDp: Float): List<Int> {
    var room = roomDp
    return widths.indices.sortedBy { ranks[it] }
      .filter { i -> (widths[i] <= room).also { fits -> if (fits) room -= widths[i] } }
      .sorted()
  }

  /**
   * Pixels for a fixed size of [dp], rounded as Android rounds it: to the nearest pixel, and at least 1 unless
   * [dp] is 0. Todoist's widget gets its sizes this way (Resources.getDimensionPixelSize), and so do the fixed
   * widths and heights Glance sets.
   */
  fun sizePx(dp: Float, density: Float): Int {
    val px = (dp * density + 0.5f).toInt()
    return if (px == 0 && dp != 0f) 1 else px
  }

  /**
   * A padding in dp that Glance draws as exactly [px] pixels. Glance cuts dp × density down to a whole pixel,
   * so fractional paddings tuned at one screen density come out a pixel off at another; aiming at the middle
   * of the pixel lands on it at every density.
   */
  fun paddingDp(px: Int, density: Float): Float = (px + 0.5f) / density

  /** Room above and below a task row's circle box, or a heading's title, in pixels. */
  data class Insets(val top: Int, val bottom: Int)

  /**
   * Todoist's task row: [padDp] above the 48 dp circle box and twice that below, rounded to whole pixels before
   * the doubling. Its sizes Small, Normal and Large use 0, 2 and 4 dp. The divider is drawn over the bottom edge.
   */
  fun rowInsets(density: Float, padDp: Float): Insets {
    val pad = sizePx(padDp, density)
    return Insets(top = pad, bottom = 2 * pad)
  }

  /** Todoist's day heading: [SECTION_PAD_DP] above and below its title, the divider drawn over the bottom edge. */
  fun sectionInsets(density: Float): Insets {
    val pad = sizePx(SECTION_PAD_DP, density)
    return Insets(top = pad, bottom = pad)
  }

  /** One line of text as a TextView with font padding lays it out: pixels above and below the baseline. */
  data class LinePx(val above: Int, val below: Int) {
    val height get() = above + below
  }

  /**
   * Todoist's Overdue heading. Its title has [SECTION_PAD_DP] above and below, and its Reschedule button
   * ([button], with [BUTTON_PAD_DP] above and below) sits on the title's baseline. The button is taller than the
   * heading, so the heading takes the button's bottom as its own, and its gravity then centers the title and button
   * together, moving the title down. Returns the room above and below the title; the divider is drawn over the bottom edge.
   */
  fun overdueInsets(density: Float, title: LinePx, button: LinePx): Insets {
    val pad = sizePx(SECTION_PAD_DP, density)
    val buttonPad = sizePx(BUTTON_PAD_DP, density)
    val titleBottom = 2 * pad + title.height
    val buttonTop = pad + title.above - (buttonPad + button.above)
    val buttonBottom = buttonTop + 2 * buttonPad + button.height
    val height = maxOf(titleBottom, buttonBottom)
    val top = minOf(0, buttonTop)
    val content = height - top
    // Where Gravity.apply puts the content's top, with Android's integer division, less where it was.
    val shift = (height - content) / 2 - top
    val textTop = shift + pad
    return Insets(top = textTop, bottom = height - textTop - title.height)
  }

  /**
   * Room above and below the header's 48 dp buttons that makes the header as tall as Todoist's: its tallest icon,
   * the 25 dp "+", with [HEADER_ICON_PAD_DP] above and below, each rounded to whole pixels on its own.
   */
  fun headerInsets(density: Float, buttonDp: Float): Insets {
    val extra = (sizePx(25f, density) + 2 * sizePx(HEADER_ICON_PAD_DP, density) - sizePx(buttonDp, density)).coerceAtLeast(0)
    return Insets(top = extra / 2, bottom = extra - extra / 2)
  }

  /** Todoist's appwidget_section_padding_vertical. */
  const val SECTION_PAD_DP = 8f
  /** Todoist's appwidget_section_button_padding_vertical, above and below Reschedule. */
  const val BUTTON_PAD_DP = 22f
  /** Todoist's appwidget_toolbar_icon_padding_vertical. */
  const val HEADER_ICON_PAD_DP = 12f

  /** Background opacity 0..100 rounded to the nearest 10 (matches the shipped `w_bg_NN` colors). */
  fun quantizeOpacity(opacity: Int): Int = (opacity.coerceIn(0, 100) + 5) / 10 * 10

  /** Which header parts fit; the title (with chevron and filter dot) always keeps its room. */
  data class HeaderLayout(val showTasksWord: Boolean, val showCount: Boolean, val showRefresh: Boolean, val buttonDp: Int, val showLogo: Boolean = true)

  /**
   * Decides the header parts from [contentWidthDp] (thresholds grow with [textScale] above 1): the "tasks" word
   * needs >= 290dp, the count number >= 200dp, the Refresh button >= 160dp; "+" is always kept.
   * Buttons shrink to 32dp when [compact] (short or narrow).
   */
  fun headerLayout(contentWidthDp: Float, textScale: Float, showCount: Boolean, compact: Boolean = false): HeaderLayout {
    val k = maxOf(1f, textScale)
    val count = showCount && contentWidthDp >= 200f * k
    return HeaderLayout(
      showTasksWord = count && contentWidthDp >= 290f * k,
      showCount = count,
      showRefresh = contentWidthDp >= 160f * k,
      buttonDp = if (compact) 32 else 48,
    )
  }

  /**
   * Whether the logo and Refresh keep their places in a header with [roomDp] for them and the title: they give
   * way, the logo first, until the title has [titleDp]. [refreshDp] is null when Refresh is already left out.
   */
  fun headerExtras(roomDp: Float, titleDp: Float, logoDp: Float, refreshDp: Float?): Pair<Boolean, Boolean> {
    var logo = true
    var refresh = refreshDp != null
    fun fits() = titleDp + (if (logo) logoDp else 0f) + (if (refresh) refreshDp!! else 0f) <= roomDp
    if (!fits()) logo = false
    if (!fits()) refresh = false
    return logo to refresh
  }

  /** Estimated rendered width of a filter chip in dp. */
  fun chipWidthDp(label: String, fontSp: Float): Float = label.length * fontSp * GLYPH_EM + CHIP_CHROME_DP

  /** Rendered width of [text] in dp at [sp]. The widget measures with the platform font; tests use [ESTIMATE]. */
  fun interface TextMeasure {
    fun widthDp(text: String, sp: Float, bold: Boolean): Float
  }

  /** Font-free estimate: [GLYPH_EM] of the font size per glyph (on the wide side for proportional fonts). */
  val ESTIMATE = TextMeasure { text, sp, _ -> textWidthDp(text.length, sp) }

  /** Estimated rendered width of plain meta text (no chrome) in dp. */
  fun textWidthDp(chars: Int, fontSp: Float): Float = chars * fontSp * GLYPH_EM

  /** [text] whole if it fits [roomDp] at [sp], else the longest ellipsized prefix that does (never under [minChars]). */
  fun fitText(text: String, roomDp: Float, sp: Float, measure: TextMeasure = ESTIMATE, minChars: Int = 6): String {
    if (measure.widthDp(text, sp, false) <= roomDp) return text
    for (max in text.length - 1 downTo minChars + 1) {
      val cut = ellipsize(text, max)
      if (measure.widthDp(cut, sp, false) <= roomDp) return cut
    }
    return ellipsize(text, minChars)
  }

  /**
   * Greedy wrap of chips with estimated [widths] into rows no wider than [availableDp] (a chip
   * wider than a whole row gets its own row). Returns index lists in input order.
   */
  fun wrapRows(widths: List<Float>, availableDp: Float, maxPerRow: Int = MAX_CHIPS_PER_ROW): List<List<Int>> {
    val rows = mutableListOf<MutableList<Int>>()
    var used = 0f
    widths.forEachIndexed { i, w ->
      val row = rows.lastOrNull()
      if (row == null || row.size >= maxPerRow || used + w > availableDp) {
        rows += mutableListOf(i)
        used = w
      } else {
        row += i
        used += w
      }
    }
    return rows
  }

  /** Stable, non-negative 64-bit lazy-list item id for [key] (FNV-1a), clear of Glance's reserved range. */
  fun stableId(key: String): Long {
    var h = -0x340d631b7bdddcdbL
    for (c in key) {
      h = h xor c.code.toLong()
      h *= 0x100000001b3L
    }
    return h and Long.MAX_VALUE
  }

  /** [text] cut to [max] chars with an ellipsis. */
  fun ellipsize(text: String, max: Int): String =
    if (text.length <= max) text else text.take((max - 1).coerceAtLeast(1)).trimEnd() + "…"

  /** Power-of-two BitmapFactory sample size so the decoded long edge is ≤ [maxEdge]. */
  fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
    var sample = 1
    val edge = maxOf(width, height)
    while (edge / sample > maxEdge) sample *= 2
    return sample
  }
}

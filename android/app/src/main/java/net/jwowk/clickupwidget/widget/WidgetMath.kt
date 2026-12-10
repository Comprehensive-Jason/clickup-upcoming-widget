package net.jwowk.clickupwidget.widget

/** Pure sizing/layout helpers for the widget (no Android or Glance types; unit-tested on the JVM). */
internal object WidgetMath {
  /** Below this width (dp) the list name is hidden and text shrinks slightly. */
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

  /** Multiplier for the base text sizes: config.textScale (80..140 %), ~8 % smaller when narrow. */
  fun textScale(textScalePercent: Int, narrow: Boolean): Float =
    textScalePercent.coerceIn(80, 140) / 100f * (if (narrow) 0.92f else 1f)

  /** Background opacity 0..100 rounded to the nearest 10 (matches the shipped `w_bg_NN` colors). */
  fun quantizeOpacity(opacity: Int): Int = (opacity.coerceIn(0, 100) + 5) / 10 * 10

  /** Which header parts fit; the title (with chevron and filter dot) always keeps its room. */
  data class HeaderLayout(val showTasksWord: Boolean, val showCount: Boolean, val showRefresh: Boolean, val buttonDp: Int)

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
      buttonDp = if (compact) 32 else 50,
    )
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

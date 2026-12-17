package net.jwowk.clickupwidget.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.LazyListScope
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import net.jwowk.clickupwidget.R
import net.jwowk.clickupwidget.data.DueClass
import net.jwowk.clickupwidget.data.TaskListView
import net.jwowk.clickupwidget.data.TaskLogic
import net.jwowk.clickupwidget.data.TaskRow
import net.jwowk.clickupwidget.data.Upcoming
import net.jwowk.clickupwidget.data.UpcomingSection
import net.jwowk.clickupwidget.data.model.DueFilter
import net.jwowk.clickupwidget.data.model.TapAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.jwowk.clickupwidget.data.model.LoadState
import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.style.Palettes
import net.jwowk.clickupwidget.data.model.WidgetConfig
import net.jwowk.clickupwidget.ui.Nav
import java.io.File

private val UPDATED_FORMAT get() = SimpleDateFormat("HH:mm", Locale.ROOT)

/** Which widget is rendering and whether clicks are live (false for previews). */
internal data class WidgetEnv(val appWidgetId: Int, val interactive: Boolean)

/**
 * Measures with the platform default font, which the widget's text views use. [SLACK] keeps a margin for
 * launchers/OEM fonts that render a little wider; an underestimate would clip the last part of a row line.
 */
private class PaintMeasure(private val fontScale: Float) : WidgetMath.TextMeasure {
  private val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT }
  private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

  override fun widthDp(text: String, sp: Float, bold: Boolean): Float {
    val paint = if (bold) this.bold else regular
    // Text size in dp units (sp × font scale), so measureText answers in dp too.
    paint.textSize = sp * fontScale
    return paint.measureText(text) * SLACK
  }

  companion object {
    const val SLACK = 1.15f
  }
}

/** Per-composition sizing derived from config + LocalSize (+ the system font scale, for text measurement). */
private class Dims(config: WidgetConfig, widthDp: Float, heightDp: Float, private val fontScale: Float, private val density: Float) {
  val bp = WidgetMath.breakpoints(widthDp, heightDp)
  val scale = WidgetMath.textScale(config.textScale)
  // Sizes and insets here and in [Gaps] are Todoist's own, read from its app (version 12364). Fractions allow
  // for Glance rounding down to whole pixels where Todoist rounds to the nearest.
  val title = 16f * scale
  val count = 24f * scale
  val task = 14f * scale
  val section = 14f * scale
  val meta = 12f * scale
  val chip = 11f * scale
  val badge = 10f * scale
  val icon = (14f * scale).dp
  val ring = (18f * scale).dp
  /** The circle's box, Todoist's at every spacing. It sets the row's height unless the text is taller. */
  val ringWidth = 48.dp
  val ringHeight = 48.dp
  // The header, headings, and rows are set in whole pixels, as Todoist's are, so they line up with its widget at
  // any screen density instead of drifting a pixel or two per row.
  /** A padding Glance draws as exactly [n] pixels. */
  private fun px(n: Int) = WidgetMath.paddingDp(n, density).dp
  private val rowInsets = WidgetMath.rowInsets(density, config.density.rowPadDp)
  val rowTop = px(rowInsets.top)
  val rowBottom = px(rowInsets.bottom)
  private val sectionInsets = WidgetMath.sectionInsets(density)
  val sectionTop = px(sectionInsets.top)
  val sectionBottom = px(sectionInsets.bottom)
  // Todoist's Overdue title sits on the baseline of its 12 sp Reschedule button, so where it lands depends on the font.
  private val overdueInsets = WidgetMath.overdueInsets(density, fontLine(section, bold = true), fontLine(12f * scale, bold = true))
  val overdueTop = px(overdueInsets.top)
  val overdueBottom = px(overdueInsets.bottom)

  /** Room above and below the header's buttons, at [buttonDp] tall. */
  fun headerPad(buttonDp: Int): Pair<Dp, Dp> =
    if (buttonDp != 48) 0.6.dp to 0.6.dp else WidgetMath.headerInsets(density, 48f).let { px(it.top) to px(it.bottom) }

  /** One line of [sp] text in the platform font, in pixels, as a TextView with font padding sizes it. */
  private fun fontLine(sp: Float, bold: Boolean): WidgetMath.LinePx {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
      textSize = sp * fontScale * density
    }
    val metrics = paint.fontMetricsInt
    return WidgetMath.LinePx(above = -metrics.top, below = metrics.bottom)
  }
  val pad = 12.dp
  val rowEnd = 12.2.dp
  val width = widthDp
  val contentWidth = widthDp - 2 * pad.value
  val showListName = config.showListName
  val showRequester = config.showRequester
  val showSnippet = config.showSnippet && !bp.narrow
  /** Estimated width of a row's text, right of the ring. */
  val textWidth = widthDp - ringWidth.value - rowEnd.value
  val measure: WidgetMath.TextMeasure = PaintMeasure(fontScale)
}

/** Spaces within a task row's second line, in dp. [planLine] adds up the same ones. */
private object Gaps {
  /** Between an icon and its own text. */
  const val ICON_TEXT = 2.2f
  /** 4 dp, and the letter spacing Todoist leaves after its last letter. Glance has none. */
  const val AFTER_TEXT = 4.5f
  const val AFTER_ICON = 2.2f
  const val AFTER_LABEL = 7f
  const val BEFORE_LIST = 6f
  const val LIST_ICON = 2.2f
}

private fun GlanceModifier.clickIf(env: WidgetEnv, action: () -> Action): GlanceModifier =
  if (env.interactive) clickable(action()) else this

private fun style(color: ColorProvider, sizeSp: Float, bold: Boolean = false, strike: Boolean = false, align: TextAlign? = null) =
  TextStyle(
    color = color,
    fontSize = sizeSp.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    textDecoration = if (strike) TextDecoration.LineThrough else null,
    textAlign = align,
  )

@Composable
private fun Icon(@DrawableRes res: Int, tint: ColorProvider, size: Dp, modifier: GlanceModifier = GlanceModifier) {
  Image(
    provider = ImageProvider(res),
    contentDescription = null,
    modifier = modifier.size(size),
    colorFilter = ColorFilter.tint(tint),
  )
}

/** The whole widget for [state]; shared by the live widget, generated previews and the config preview. */
@Composable
internal fun WidgetRoot(state: WidgetState, env: WidgetEnv) {
  val config = state.configOrDefault
  val colors = widgetColors(config)
  val size = LocalSize.current
  val resources = LocalContext.current.resources
  val dims = Dims(config, size.width.value, size.height.value, resources.configuration.fontScale, resources.displayMetrics.density)
  val corner = if (Build.VERSION.SDK_INT >= 31) {
    GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
  } else {
    GlanceModifier.cornerRadius(16.dp)
  }
  // iCUE stacks the image over the background color and fades the whole stack with the transparency
  // setting; an opaque image hides the color, so draw just the image with the opacity baked in.
  val bitmap = config.backgroundImagePath?.let { BackgroundImages.load(it, config.backgroundOpacity) }
  Box(modifier = GlanceModifier.fillMaxSize().appWidgetBackground().then(corner)) {
    if (bitmap != null) {
      Image(
        provider = ImageProvider(bitmap),
        contentDescription = null,
        modifier = GlanceModifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
    }
    // With tasks showing, the header and the list each have their own background.
    val ready = state.snapshot.loadState == LoadState.READY
    Column(modifier = GlanceModifier.fillMaxSize().let { if (bitmap == null && !ready) it.background(colors.background) else it }) {
      val padded = GlanceModifier.fillMaxSize().padding(dims.pad)
      when (state.snapshot.loadState) {
        LoadState.LOADING -> Column(padded) { Loading(colors, dims) }
        LoadState.SETUP -> Column(padded) { Setup(colors, dims, env) }
        LoadState.ERROR -> Column(padded) { ErrorState(state, colors, dims, env) }
        LoadState.READY -> Ready(state, config, colors, dims, env, overImage = bitmap != null)
      }
    }
    ToastBar(state, colors, dims, env)
  }
}

@Composable
private fun CenterMessage(modifier: GlanceModifier, content: @Composable () -> Unit) {
  Column(
    modifier = modifier.fillMaxSize(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) { content() }
}

@Composable
private fun Loading(colors: WidgetColors, dims: Dims) {
  val context = LocalContext.current
  CenterMessage(GlanceModifier) {
    CircularProgressIndicator(modifier = GlanceModifier.size(28.dp), color = colors.accent)
    Spacer(GlanceModifier.height(8.dp))
    Text(context.getString(R.string.w_loading), style = style(colors.muted, dims.meta))
  }
}

@Composable
private fun Setup(colors: WidgetColors, dims: Dims, env: WidgetEnv) {
  val context = LocalContext.current
  CenterMessage(GlanceModifier.clickIf(env) { actionStartActivity(Nav.mainIntent(context)) }) {
    Text(
      context.getString(R.string.w_setup_title),
      style = style(colors.text, dims.task, bold = true, align = TextAlign.Center),
    )
    Spacer(GlanceModifier.height(4.dp))
    Text(context.getString(R.string.w_setup_action), style = style(colors.accent, dims.meta, bold = true))
  }
}

@Composable
private fun ErrorState(state: WidgetState, colors: WidgetColors, dims: Dims, env: WidgetEnv) {
  val context = LocalContext.current
  val auth = state.snapshot.authError
  CenterMessage(
    GlanceModifier.clickIf(env) { if (auth) actionStartActivity(Nav.mainIntent(context)) else actionRunCallback<RefreshAction>() },
  ) {
    Icon(R.drawable.ic_w_warning, colors.error, (24f * dims.scale).dp)
    Spacer(GlanceModifier.height(6.dp))
    Text(context.getString(R.string.w_error_title), style = style(colors.text, dims.task, bold = true))
    state.snapshot.errorMessage?.let {
      Spacer(GlanceModifier.height(2.dp))
      Text(it, style = style(colors.muted, dims.meta, align = TextAlign.Center), maxLines = 3)
    }
    Spacer(GlanceModifier.height(4.dp))
    Text(
      when {
        state.ui.isRefreshing(System.currentTimeMillis()) -> context.getString(R.string.w_refreshing)
        auth -> context.getString(R.string.w_error_fix_token)
        else -> context.getString(R.string.w_error_retry)
      },
      style = style(colors.accent, dims.meta, bold = true),
    )
  }
}

@Composable
private fun ColumnScope.Ready(state: WidgetState, config: WidgetConfig, colors: WidgetColors, dims: Dims, env: WidgetEnv, overImage: Boolean) {
  val now = System.currentTimeMillis()
  val view = state.view(now)
  val barOpen = state.ui.filterBarOpen
  // Full width: the widget's rounded corners clip it.
  val showBand = !overImage || config.backgroundOpacity >= 100
  Column(modifier = GlanceModifier.fillMaxWidth().let { if (showBand) it.background(colors.headerBackground) else it }) {
    Header(state, config, view, barOpen, colors, dims, env)
  }
  Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight().let { if (overImage) it else it.background(colors.background) }) {
    if (view.scopedTotal == 0 && !barOpen) {
      Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) { AllClear(colors, dims) }
    } else {
      TaskList(state, config, view, now, barOpen, colors, dims, env)
    }
  }
}

/** Edge-to-edge hairline. */
@Composable
private fun Divider(colors: WidgetColors) {
  Box(GlanceModifier.fillMaxWidth().height(1.dp).background(colors.divider)) {}
}

/** [content] with a divider drawn over its bottom edge, as Todoist draws its rows' dividers: it takes no room. */
@Composable
private fun DividedBelow(colors: WidgetColors, content: @Composable () -> Unit) {
  Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
    content()
    Divider(colors)
  }
}

@Composable
private fun ColumnScope.TaskList(
  state: WidgetState,
  config: WidgetConfig,
  view: TaskListView,
  now: Long,
  barOpen: Boolean,
  colors: WidgetColors,
  dims: Dims,
  env: WidgetEnv,
) {
  val filterEmpty = view.total == 0 && view.scopedTotal > 0
  val context = LocalContext.current
  val inFlight = state.ui.pendingCompletions + state.committing
  val toastShowing = toastText(state, now, context) != null
  LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
    if (barOpen) filterBar(view, !headerLayout(config, dims, view).showRefresh, colors, dims, env, context)
    when {
      view.scopedTotal == 0 -> item(WidgetMath.stableId("__allclear")) { AllClear(colors, dims) }
      filterEmpty -> item(WidgetMath.stableId("__filterempty")) {
        Text(
          context.getString(R.string.w_filter_empty),
          modifier = GlanceModifier.fillMaxWidth().padding(vertical = 12.dp),
          style = style(colors.muted, dims.meta, align = TextAlign.Center),
        )
      }
      else -> {
        val rows = view.visible
        fun taskRows(rows: List<TaskRow>, underDay: Boolean) = rows.forEach { row ->
          item(WidgetMath.stableId(row.task.id)) {
            TaskRowView(row, Upcoming.dateLabel(row.task, now, underDay), row.task.id in inFlight, config, colors, dims, env)
          }
        }
        if (config.dueFilter == DueFilter.UPCOMING) {
          Upcoming.sections(rows, now).forEach { section ->
            item(WidgetMath.stableId("__section_${section.title}")) { SectionHeading(section, colors, dims) }
            taskRows(section.rows, underDay = section.due != DueClass.OVERDUE)
          }
        } else {
          taskRows(rows, underDay = false)
        }
        if (view.total > rows.size) {
          item(WidgetMath.stableId("__more")) {
            Text(
              context.getString(R.string.w_more, view.total - rows.size),
              modifier = GlanceModifier.fillMaxWidth().padding(vertical = 6.dp),
              style = style(colors.muted, dims.meta, align = TextAlign.Center),
            )
          }
        }
      }
    }
    if (toastShowing) item(WidgetMath.stableId("__toastspace")) { Spacer(GlanceModifier.height(48.dp)) }
  }
}

@Composable
private fun Header(
  state: WidgetState,
  config: WidgetConfig,
  view: TaskListView,
  barOpen: Boolean,
  colors: WidgetColors,
  dims: Dims,
  env: WidgetEnv,
) {
  val context = LocalContext.current
  val hl = headerLayout(config, dims, view)
  val (padTop, padBottom) = dims.headerPad(hl.buttonDp)
  Row(modifier = GlanceModifier.fillMaxWidth().padding(end = 2.2.dp, top = padTop, bottom = padBottom), verticalAlignment = Alignment.CenterVertically) {
    if (hl.showLogo) {
      Box(
        modifier = GlanceModifier.height(hl.buttonDp.dp).padding(start = 15.5.dp, end = 4.dp).clickIf(env) { actionStartActivity(Nav.clickUpHomeIntent(context)) },
        contentAlignment = Alignment.CenterStart,
      ) {
        Image(
          provider = ImageProvider(R.drawable.ic_w_clickup),
          contentDescription = context.getString(R.string.w_open_clickup),
          modifier = GlanceModifier.size((21f * dims.scale).dp),
          colorFilter = ColorFilter.tint(colors.accent),
        )
      }
    }
    // The title area toggles the filter bar; the right-hand controls have their own taps.
    Column(
      modifier = GlanceModifier.defaultWeight().padding(start = if (hl.showLogo) 11.75.dp else TITLE_ALONE_START.dp, top = 4.3.dp, bottom = 3.6.dp)
        .clickIf(env) { actionRunCallback<ToggleFilterBarAction>() },
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        // Weighted, so a long title shortens and the arrow stays on, as Todoist's does. In a row that only wraps
        // its content, the weight takes nothing from a title that fits.
        Text(headerTitle(config), modifier = GlanceModifier.defaultWeight(), style = style(colors.accent, dims.title, bold = true), maxLines = 1)
        // Stands in for the title's letter spacing in Todoist, so the arrow lines up.
        Spacer(GlanceModifier.width(1.dp))
        Icon(if (barOpen) R.drawable.ic_w_chevron_up else R.drawable.ic_w_chevron_down, colors.accent, (24f * dims.scale).dp)
        if (view.anyConstrained) {
          Spacer(GlanceModifier.width(3.dp))
          Icon(R.drawable.ic_w_dot, colors.accent, 7.dp)
        }
      }
      // With no subtitle the widget still has to say that what it shows may be out of date.
      if (state.snapshot.offline || config.showSubtitle && !dims.bp.short) {
        val sub = if (state.ui.isRefreshing(System.currentTimeMillis())) {
          context.getString(R.string.w_refreshing)
        } else {
          listOfNotNull(
            state.snapshot.workspaceName.takeIf { config.showSubtitle && it.isNotBlank() },
            context.getString(R.string.w_offline).takeIf { state.snapshot.offline },
            context.getString(R.string.w_updated, UPDATED_FORMAT.format(Date(state.snapshot.fetchedAtMs))).takeIf { state.snapshot.fetchedAtMs > 0 },
            context.getString(R.string.w_filtered).takeIf { view.anyConstrained },
          ).joinToString(" • ")
        }
        if (sub.isNotEmpty()) Text(sub, style = style(colors.muted, dims.meta), maxLines = 1)
      }
    }
    // Narrow widgets drop the count, "tasks" word, logo, and Refresh so the title keeps its room.
    if (hl.showCount) {
      Spacer(GlanceModifier.width(8.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(view.total.toString(), style = style(colors.accent, dims.count, bold = true), maxLines = 1)
        if (hl.showTasksWord) {
          Spacer(GlanceModifier.width(4.dp))
          Text(
            context.getString(if (view.total == 1) R.string.w_task_one else R.string.w_task_many),
            style = style(colors.muted, dims.meta),
          )
        }
      }
    }
    if (hl.showRefresh) {
      HeaderButton(
        R.drawable.ic_w_refresh, context.getString(R.string.w_cd_refresh),
        if (state.ui.isRefreshing(System.currentTimeMillis())) colors.muted else colors.accent, hl.buttonDp, dims, env,
      ) { actionRunCallback<RefreshAction>() }
    }
    HeaderButton(R.drawable.ic_w_plus_circle, context.getString(R.string.w_cd_new_task), colors.accent, hl.buttonDp, dims, env) {
      actionStartActivity(Nav.newTaskIntent(context, env.appWidgetId))
    }
  }
}

private fun headerTitle(config: WidgetConfig) = config.title.ifBlank { "My Tasks" }

/** Where the title starts with no logo before it: Todoist's 2 dp edge and 12 dp title padding. */
private const val TITLE_ALONE_START = 14f

private fun headerLayout(config: WidgetConfig, dims: Dims, view: TaskListView): WidgetMath.HeaderLayout {
  val base = WidgetMath.headerLayout(dims.contentWidth, dims.scale, config.showCount, dims.bp.short)
  val m = dims.measure
  val title = m.widthDp(headerTitle(config), dims.title, true) + 1f + 24f * dims.scale + (if (view.anyConstrained) 10f else 0f)
  val count = if (!base.showCount) 0f else
    8f + m.widthDp(view.total.toString(), dims.count, true) + (if (base.showTasksWord) 4f + m.widthDp("tasks", dims.meta, false) else 0f)
  val room = dims.width - 2.2f - base.buttonDp - count - TITLE_ALONE_START
  // The logo's box, less the title's smaller start padding beside it.
  val logo = 15.5f + 21f * dims.scale + 4f - (TITLE_ALONE_START - 11.75f)
  val (showLogo, showRefresh) = WidgetMath.headerExtras(room, title, logo, base.buttonDp.toFloat().takeIf { base.showRefresh })
  return base.copy(showLogo = showLogo, showRefresh = showRefresh)
}

/** A square tap target ([sizeDp]) with a centered icon, for the header's Refresh and New-task buttons. */
@Composable
private fun HeaderButton(
  @DrawableRes icon: Int,
  description: String,
  tint: ColorProvider,
  sizeDp: Int,
  dims: Dims,
  env: WidgetEnv,
  action: () -> Action,
) {
  Box(modifier = GlanceModifier.size(sizeDp.dp).clickIf(env, action), contentAlignment = Alignment.Center) {
    Image(
      provider = ImageProvider(icon),
      contentDescription = description,
      modifier = GlanceModifier.size((24f * dims.scale).dp),
      colorFilter = ColorFilter.tint(tint),
    )
  }
}

@Composable
private fun AllClear(colors: WidgetColors, dims: Dims) {
  val context = LocalContext.current
  Column(
    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(R.drawable.ic_w_check_circle, colors.ok, (32f * dims.scale).dp)
    Spacer(GlanceModifier.height(6.dp))
    Text(context.getString(R.string.w_all_clear), style = style(colors.text, dims.task, bold = true))
    Text(context.getString(R.string.w_no_matching), style = style(colors.muted, dims.meta))
  }
}

private class ChipSpec(val label: String, val argb: Long, val on: Boolean, val action: Action) {
  val color: ColorProvider get() = ColorProvider(Color(argb))
  val fadedColor: ColorProvider get() = ColorProvider(Color(argb).copy(alpha = 0.45f))
}

private fun LazyListScope.filterBar(
  view: TaskListView,
  showRefreshPill: Boolean,
  colors: WidgetColors,
  dims: Dims,
  env: WidgetEnv,
  context: Context,
) {
  fun section(key: String, label: String, chips: List<ChipSpec>) {
    if (chips.isEmpty()) return
    item(WidgetMath.stableId("__label_$key")) {
      Text(
        label,
        modifier = GlanceModifier.padding(start = dims.pad, top = 8.dp, bottom = 4.dp),
        style = style(colors.muted, dims.chip, bold = true),
      )
    }
    val widths = chips.map { WidgetMath.chipWidthDp(it.label, dims.chip) }
    WidgetMath.wrapRows(widths, dims.contentWidth).forEachIndexed { r, idx ->
      item(WidgetMath.stableId("__chips_${key}_$r")) {
        Row(modifier = GlanceModifier.fillMaxWidth().padding(start = dims.pad, end = dims.pad, bottom = 4.dp)) {
          idx.forEach { i -> Chip(chips[i], colors, dims, env) }
        }
      }
    }
  }
  // Actions first: on small widgets the chip rows push anything below them out of view.
  item(WidgetMath.stableId("__actions")) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(start = dims.pad, end = dims.pad, top = 8.dp, bottom = 2.dp)) {
      // The header drops its Refresh button when narrow; keep it reachable here.
      if (showRefreshPill) {
        ActionPill(
          R.drawable.ic_w_refresh, context.getString(R.string.w_refresh),
          colors, dims, env,
        ) { actionRunCallback<RefreshAction>() }
      }
      ActionPill(R.drawable.ic_w_settings, context.getString(R.string.w_settings), colors, dims, env) {
        actionStartActivity(Nav.configIntent(context, env.appWidgetId))
      }
      // Both pills need ~210dp; below that "Open ClickUp" would only show truncated.
      if (dims.contentWidth >= 210f) {
        ActionPill(R.drawable.ic_w_open, context.getString(R.string.w_open_clickup), colors, dims, env) {
          actionStartActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://app.clickup.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
          )
        }
      }
    }
  }
  section(
    "status", context.getString(R.string.w_status),
    view.presentStatuses.map { s ->
      ChipSpec(
        s.name, TaskLogic.parseColor(s.colorHex), s.name in view.selectedStatuses,
        actionRunCallback<ToggleStatusAction>(actionParametersOf(WidgetParams.STATUS to s.name)),
      )
    },
  )
  section(
    "priority", context.getString(R.string.w_priority),
    view.presentPriorities.map { p ->
      ChipSpec(
        p.label, p.chipColor, p.key in view.selectedPriorities,
        actionRunCallback<TogglePriorityAction>(actionParametersOf(WidgetParams.PRIORITY to p.key)),
      )
    },
  )
  item(WidgetMath.stableId("__filterbar_end")) {
    Column(GlanceModifier.fillMaxWidth().padding(top = 6.dp)) { Divider(colors) }
  }
}

@Composable
private fun Chip(chip: ChipSpec, colors: WidgetColors, dims: Dims, env: WidgetEnv) {
  Box(GlanceModifier.padding(end = 4.dp)) {
    Row(
      modifier = GlanceModifier
        .background(
          ImageProvider(if (chip.on) R.drawable.widget_chip_on else R.drawable.widget_chip_off),
          colorFilter = ColorFilter.tint(if (chip.on) chip.color else colors.faded),
        )
        .padding(horizontal = 8.dp, vertical = 3.dp)
        .clickIf(env) { chip.action },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(R.drawable.ic_w_dot, if (chip.on) chip.color else chip.fadedColor, 7.dp)
      Spacer(GlanceModifier.width(5.dp))
      Text(chip.label, style = style(if (chip.on) colors.text else colors.faded, dims.chip, bold = chip.on), maxLines = 1)
    }
  }
}

@Composable
private fun ActionPill(
  @DrawableRes icon: Int,
  label: String,
  colors: WidgetColors,
  dims: Dims,
  env: WidgetEnv,
  action: () -> Action,
) {
  Box(GlanceModifier.padding(end = 6.dp)) {
    Row(
      modifier = GlanceModifier
        .background(ImageProvider(R.drawable.widget_chip_off), colorFilter = ColorFilter.tint(colors.accent))
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .clickIf(env, action),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, colors.accent, (13f * dims.scale).dp)
      Spacer(GlanceModifier.width(4.dp))
      Text(label, style = style(colors.accent, dims.chip, bold = true), maxLines = 1)
    }
  }
}

/** "Overdue", "Thursday, Dec 10 • Today": the heading of one day. */
@Composable
private fun SectionHeading(section: UpcomingSection, colors: WidgetColors, dims: Dims) {
  // Todoist's Overdue heading is taller than its day headings, to fit a Reschedule button. Ours has no
  // button, but keeps the height so the rows below line up.
  val overdue = section.due == DueClass.OVERDUE
  DividedBelow(colors) {
    Text(
      section.title,
      modifier = GlanceModifier.fillMaxWidth().padding(start = dims.pad, end = dims.pad, top = if (overdue) dims.overdueTop else dims.sectionTop, bottom = if (overdue) dims.overdueBottom else dims.sectionBottom),
      style = style(colors.text, dims.section, bold = true),
      maxLines = 1,
    )
  }
}

/** Todoist's two-line row: ring and name; then date, details and labels, with the list at the right. */
@Composable
private fun TaskRowView(
  row: TaskRow,
  dateLabel: String?,
  inFlight: Boolean,
  config: WidgetConfig,
  colors: WidgetColors,
  dims: Dims,
  env: WidgetEnv,
) {
  val context = LocalContext.current
  val task = row.task
  DividedBelow(colors) {
    Row(
      modifier = GlanceModifier.fillMaxWidth().padding(end = dims.rowEnd, top = dims.rowTop, bottom = dims.rowBottom)
        .clickIf(env) {
          actionStartActivity(
            when (config.tapAction) {
              TapAction.CLICKUP -> Nav.clickUpIntent(context, task)
              TapAction.DETAILS -> Nav.detailIntent(context, env.appWidgetId, task)
            },
          )
        },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Ring(task, inFlight, config, colors, dims, env)
      // No room above or below, as in Todoist: a text column taller than the circle's box sets the row's height.
      Column(modifier = GlanceModifier.defaultWeight()) {
        Text(
          task.name,
          style = style(if (inFlight) colors.muted else colors.text, dims.task, strike = inFlight),
          maxLines = 1,
        )
        if (dims.showSnippet && task.snippet.isNotEmpty()) {
          Text(task.snippet, style = style(colors.muted, dims.meta), maxLines = 1)
        }
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          val plan = planLine(row, dateLabel, config, dims)
          Row(modifier = if (plan.dateCut) GlanceModifier.defaultWeight() else GlanceModifier, verticalAlignment = Alignment.CenterVertically) {
            Details(row, dateLabel, plan, config, colors, dims)
          }
          if (plan.showList) {
            // The list name takes the room the details leave, and shortens itself to fit.
            when {
              plan.listName -> Text(
                task.listName,
                modifier = GlanceModifier.padding(start = Gaps.BEFORE_LIST.dp).defaultWeight(),
                style = style(colors.muted, dims.meta, align = TextAlign.End),
                maxLines = 1,
              )
              plan.dateCut -> Spacer(GlanceModifier.width(Gaps.BEFORE_LIST.dp))
              else -> Spacer(GlanceModifier.defaultWeight())
            }
            Spacer(GlanceModifier.width(Gaps.LIST_ICON.dp))
            Icon(R.drawable.ic_w_list, task.listColorHex?.let { colors.iconInk(TaskLogic.parseColor(it)) } ?: colors.muted, dims.icon)
          }
        }
      }
    }
  }
}

/** ClickUp's status circle, in the task's priority color. A plain part of the row unless the settings let it complete the task. */
@Composable
private fun Ring(task: TaskItem, inFlight: Boolean, config: WidgetConfig, colors: WidgetColors, dims: Dims, env: WidgetEnv) {
  val context = LocalContext.current
  val priority = task.priority.takeIf { config.showPriority } ?: Priority.NONE
  val complete = GlanceModifier.clickIf(env) {
    actionRunCallback<CompleteTaskAction>(
      actionParametersOf(
        WidgetParams.TASK_ID to task.id,
        *listOfNotNull(task.listId?.let { WidgetParams.LIST_ID to it }).toTypedArray(),
      ),
    )
  }
  Box(
    modifier = GlanceModifier.size(dims.ringWidth, dims.ringHeight).then(if (config.showCheckCircle) complete else GlanceModifier),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      provider = ImageProvider(
        if (inFlight) R.drawable.ic_w_status_done else statusIcon(task),
      ),
      contentDescription = when {
        config.showCheckCircle -> context.getString(if (inFlight) R.string.w_cd_completing else R.string.w_cd_complete)
        priority != Priority.NONE -> priority.label
        else -> null
      },
      modifier = GlanceModifier.size(dims.ring),
      colorFilter = ColorFilter.tint(colors.ring(priority)),
    )
  }
}

/** Subtasks done and in all, as Todoist shows them ("0/2"), or null when there are none to show. */
private fun subtaskLabel(task: TaskItem, config: WidgetConfig): String? =
  if (config.showSubtasks && task.subtaskCount > 0) "${task.subtasksDone}/${task.subtaskCount}" else null

/** The status as ClickUp writes it, "IN PROGRESS", or null when it's not shown. */
private fun statusName(task: TaskItem, config: WidgetConfig): String? =
  task.status.takeIf { config.showStatus && it.isNotBlank() }?.uppercase()

/** The parts of a row's second line left of the list name. */
private enum class Part { SUBTASKS, DATE, DESCRIPTION, STATUS }

/** What fits on a row's second line. */
private class LinePlan(
  val parts: Set<Part>,
  /** Tags and requester, each with its ClickUp color (null for plain muted text). */
  val labels: List<Pair<String, Long?>>,
  /** The date alone is wider than the line, so it shows shortened, by itself. */
  val dateCut: Boolean,
  val showList: Boolean,
  /** The list's name fits beside the details. Its icon shows either way. */
  val listName: Boolean,
)

/** The list icon and the gaps beside it, in dp. */
private fun listIcon(dims: Dims) = dims.icon.value + Gaps.BEFORE_LIST + Gaps.LIST_ICON

/**
 * Fits a row's second line as Todoist does at any width: the date first, then the status, subtasks, and
 * description icon, each whole or not at all. Tags come next, if the list name keeps the larger share of the
 * line, and the list name gets what's left. Half a part ("b…", a sliver of badge) says nothing, so it's left out.
 * When the list's name doesn't fit, its icon goes too, as in Todoist, and the details get its room.
 */
private fun planLine(row: TaskRow, dateLabel: String?, config: WidgetConfig, dims: Dims): LinePlan {
  val withList = planLine(row, dateLabel, config, dims, dims.showListName && row.task.listName.isNotBlank())
  return if (withList.showList && !withList.listName) planLine(row, dateLabel, config, dims, false) else withList
}

private fun planLine(row: TaskRow, dateLabel: String?, config: WidgetConfig, dims: Dims, showList: Boolean): LinePlan {
  val task = row.task
  val icon = dims.icon.value
  fun text(t: String) = dims.measure.widthDp(t, dims.meta, false)
  fun iconAndText(t: String) = icon + Gaps.ICON_TEXT + text(t) + Gaps.AFTER_TEXT
  // In line order, with how much each matters: lower shows first.
  val core = buildList {
    subtaskLabel(task, config)?.let { add(Triple(Part.SUBTASKS, iconAndText(it), 2)) }
    if (config.showDueChip && dateLabel != null) add(Triple(Part.DATE, iconAndText(dateLabel), 0))
    if (config.showDescriptionIcon && !dims.showSnippet && task.snippet.isNotEmpty()) add(Triple(Part.DESCRIPTION, icon + Gaps.AFTER_ICON, 3))
    statusName(task, config)?.let { add(Triple(Part.STATUS, 10f * dims.scale + 11f + dims.measure.widthDp(it, dims.badge, true) + Gaps.AFTER_LABEL, 1)) }
  }
  val line = dims.textWidth - (if (showList) listIcon(dims) else 0f)
  val date = core.firstOrNull { it.first == Part.DATE }
  if (date != null && date.second > line) return LinePlan(setOf(Part.DATE), emptyList(), dateCut = true, showList = showList, listName = false)
  val shown = WidgetMath.fitParts(core.map { it.second }, core.map { it.third }, line).map { core[it] }
  var room = line - shown.sumOf { it.second.toDouble() }.toFloat()
  val listWidth = if (showList) text(task.listName) else 0f
  var tagRoom = room - minOf(listWidth, line * TAGS_LIST_SHARE)
  val labels = buildList {
    if (config.showTags) task.tags.take(MAX_TAGS).forEach { add(it to TaskLogic.parseColor(task.tagColors[it])) }
    if (dims.showRequester && !task.requester.isNullOrBlank()) add(task.requester to null)
  }.filter { (t, _) ->
    val width = text(t) + Gaps.AFTER_LABEL
    (width <= tagRoom).also { if (it) { tagRoom -= width; room -= width } }
  }
  val leastName = minOf(listWidth, text(WidgetMath.ellipsize(task.listName, MIN_LIST_CHARS)))
  return LinePlan(shown.map { it.first }.toSet(), labels, dateCut = false, showList = showList, listName = showList && room >= leastName)
}

/** Left side of a row's second line. At most 9 parts: RemoteViews rows take no more than 10. */
@Composable
private fun Details(row: TaskRow, dateLabel: String?, plan: LinePlan, config: WidgetConfig, colors: WidgetColors, dims: Dims) {
  val task = row.task
  val due = row.due
  subtaskLabel(task, config)?.takeIf { Part.SUBTASKS in plan.parts }?.let {
    Row(modifier = GlanceModifier.padding(end = Gaps.AFTER_TEXT.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(R.drawable.ic_w_subtask, colors.muted, dims.icon)
      Spacer(GlanceModifier.width(Gaps.ICON_TEXT.dp))
      Text(it, style = style(colors.muted, dims.meta), maxLines = 1)
    }
  }
  if (Part.DATE in plan.parts && due != null && dateLabel != null) {
    val color = when (due.cls) {
      DueClass.OVERDUE -> colors.overdue
      DueClass.TODAY -> colors.today
      DueClass.TOMORROW -> colors.tomorrow
      DueClass.SOON -> colors.soon
      DueClass.LATER -> colors.muted
    }
    Row(modifier = GlanceModifier.padding(end = Gaps.AFTER_TEXT.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(R.drawable.ic_w_date, color, dims.icon)
      Spacer(GlanceModifier.width(Gaps.ICON_TEXT.dp))
      Text(dateLabel, style = style(color, dims.meta), maxLines = 1)
    }
  }
  if (Part.DESCRIPTION in plan.parts) {
    Box(GlanceModifier.padding(end = Gaps.AFTER_ICON.dp)) { Icon(R.drawable.ic_w_description, colors.muted, dims.icon) }
  }
  statusName(task, config)?.takeIf { Part.STATUS in plan.parts }?.let { StatusBadge(it, task, colors, dims) }
  plan.labels.forEach { (text, color) ->
    Text(
      text,
      modifier = GlanceModifier.padding(end = Gaps.AFTER_LABEL.dp),
      style = style(color?.let(colors.ink) ?: colors.muted, dims.meta),
      maxLines = 1,
    )
  }
}

private const val MAX_TAGS = 4

/** Tags only show if the list name keeps this share of its line. */
private const val TAGS_LIST_SHARE = 0.36f
/** The list name shows only if this much of it fits ("Bus…"). */
private const val MIN_LIST_CHARS = 4

/** ClickUp's status circle: dashed to start, half filled under way, checked when done. */
private fun statusIcon(task: TaskItem): Int = when {
  task.isDone -> R.drawable.ic_w_status_done
  task.statusType == "open" || task.statusType == "unstarted" -> R.drawable.ic_w_status_open
  else -> R.drawable.ic_w_status_active
}

/** ClickUp's status badge: its circle and name on the status color. */
@Composable
private fun StatusBadge(name: String, task: TaskItem, colors: WidgetColors, dims: Dims) {
  val fill = TaskLogic.parseColor(task.statusColorHex)
  val plain = Palettes.isPlainStatus(fill)
  val ink = if (plain) colors.text else ColorProvider(Color(if (Palettes.isDark(fill)) 0xFFFFFFFF else 0xFF111111))
  Box(GlanceModifier.padding(end = Gaps.AFTER_LABEL.dp)) {
    Row(
      modifier = GlanceModifier
        .background(
          ImageProvider(R.drawable.widget_status),
          colorFilter = ColorFilter.tint(if (plain) colors.plainBadge else ColorProvider(Color(fill))),
        )
        .padding(horizontal = 4.dp, vertical = 1.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        statusIcon(task),
        if (plain) colors.muted else ink,
        (10f * dims.scale).dp,
      )
      Spacer(GlanceModifier.width(3.dp))
      Text(name, style = style(ink, dims.badge, bold = true), maxLines = 1)
    }
  }
}

private fun toastText(state: WidgetState, now: Long, context: Context): String? {
  val pending = state.ui.pendingCompletions
  return when {
    pending.size == 1 -> {
      val name = state.snapshot.tasks.firstOrNull { it.id in pending }?.name.orEmpty()
      context.getString(R.string.w_completing_one, WidgetMath.ellipsize(name, 28))
    }
    pending.size > 1 -> context.getString(R.string.w_completing_many, pending.size)
    state.ui.toast != null && state.ui.toastUntilMs > now -> state.ui.toast
    else -> null
  }
}

@Composable
private fun ToastBar(state: WidgetState, colors: WidgetColors, dims: Dims, env: WidgetEnv) {
  val context = LocalContext.current
  val text = toastText(state, System.currentTimeMillis(), context) ?: return
  val undo = state.ui.pendingCompletions.isNotEmpty()
  Box(modifier = GlanceModifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.BottomCenter) {
    Row(
      modifier = GlanceModifier.fillMaxWidth()
        .background(ImageProvider(R.drawable.widget_pill), colorFilter = ColorFilter.tint(colors.toastBackground))
        .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(text, modifier = GlanceModifier.defaultWeight(), style = style(colors.toastText, dims.meta), maxLines = 1)
      if (undo) {
        Spacer(GlanceModifier.width(8.dp))
        Text(
          context.getString(R.string.w_undo),
          modifier = GlanceModifier.clickIf(env) { actionRunCallback<UndoAction>() },
          style = style(colors.toastAction, dims.meta, bold = true),
        )
      }
    }
  }
}

/** Decodes the configured background image once per path + mtime + opacity (≤ ~720 px long edge). */
private object BackgroundImages {
  private const val MAX_EDGE = 720
  private var key: String? = null
  private var cached: Bitmap? = null

  @Synchronized
  fun load(path: String, opacityPercent: Int): Bitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val k = "$path@${file.lastModified()}@$opacityPercent"
    if (k == key) return cached
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val bitmap = runCatching {
      BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = WidgetMath.sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE) },
      )
    }.getOrNull()?.let { withOpacity(it, opacityPercent) }
    key = k
    cached = bitmap
    return bitmap
  }

  /** RemoteViews images have no alpha attribute, so the opacity is baked into a copy. */
  private fun withOpacity(src: Bitmap, opacityPercent: Int): Bitmap {
    val alpha = (opacityPercent.coerceIn(0, 100) * 255 + 50) / 100
    if (alpha >= 255) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { this.alpha = alpha })
    src.recycle()
    return out
  }
}

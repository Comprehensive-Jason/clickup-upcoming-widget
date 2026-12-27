package net.jwowk.clickupwidget.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** iCUE "Show" setting. */
@Serializable
enum class DueFilter(val label: String) {
  UPCOMING("Overdue, today, and upcoming"),
  ALL("All open tasks"),
  TODAY("Due today + overdue"),
  WEEK("Due this week"),
}

/** What tapping a task row does. */
@Serializable
enum class TapAction(val label: String) {
  CLICKUP("Opens it in ClickUp"),
  DETAILS("Shows details here"),
}

/** iCUE "Priority (default)" setting — seeds which priority chips start selected. */
@Serializable
enum class PriorityDefault(val label: String) {
  ALL("All priorities"),
  URGENT("Urgent only"),
  HIGH("High and up"),
  NORMAL("Normal and up"),
}

/**
 * Widget color theme.
 *  - TODOIST: the colors of Todoist's widget, with ClickUp purple for its red; follows system dark mode.
 *  - SYSTEM: Material You dynamic colors (Android 12+; wallpaper-derived, follows light/dark).
 *    On Android 8–11 falls back to the baseline Material 3 palette, still following light/dark.
 *  - CLICKUP_DARK / CLICKUP_LIGHT: the iCUE widget look (#15161c / lavender accent) and a light twin.
 *  - CLICKUP_AUTO: CLICKUP_LIGHT by day, CLICKUP_DARK at night (follows system dark mode).
 *  - CUSTOM: the user's [WidgetConfig.textColor] / [WidgetConfig.accentColor] / [WidgetConfig.backgroundColor].
 */
@Serializable
enum class ThemeMode(val label: String) {
  TODOIST("Todoist style (follows dark mode)"),
  SYSTEM("System (Material You)"),
  CLICKUP_DARK("ClickUp dark"),
  CLICKUP_LIGHT("ClickUp light"),
  CLICKUP_AUTO("ClickUp (follow dark mode)"),
  CUSTOM("Custom colors"),
}

/**
 * Row spacing, as Todoist's widget sizes Small, Normal and Large set it: every row is a 48 dp box around the
 * circle, with [rowPadDp] above it and twice that below.
 */
@Serializable
enum class Density(val label: String, val rowPadDp: Float) {
  COMPACT("Compact", 0f),
  COMFORTABLE("Comfortable", 2f),
  SPACIOUS("Spacious", 4f),
}

/**
 * Per-widget settings, keyed by appWidgetId. Defaults give the Upcoming layout: every dated task, grouped
 * by day, read-only, opening in ClickUp.
 */
@Serializable
data class WidgetConfig(
  // ---- Source ----
  /** Workspace (team) id; null = the first workspace on the account (iCUE behaviour). */
  val workspaceId: String? = null,
  /** Blank = "My Tasks" mode (all open tasks assigned to me); otherwise a single ClickUp list. */
  val listId: String = "",
  /** Display name of [listId], for the config screen only. */
  val listName: String = "",
  val title: String = DEFAULT_TITLE,
  val dueFilter: DueFilter = DueFilter.UPCOMING,
  val priorityDefault: PriorityDefault = PriorityDefault.ALL,
  /** Comma-separated status names pre-selected in the filter. Blank or no match = all. */
  val statusDefault: String = "",
  /** 3..50 */
  val maxTasks: Int = MAX_TASKS,
  val tapAction: TapAction = TapAction.CLICKUP,

  // ---- Style ----
  // The "look2" keys skip what 0.1.0 saved under the old names, so widgets placed then get the new look.
  @SerialName("look2_theme") val theme: ThemeMode = ThemeMode.TODOIST,
  /** ARGB, used when [theme] == CUSTOM. */
  val textColor: Long = 0xFFFFFFFF,
  val accentColor: Long = 0xFF9F8FFF,
  val backgroundColor: Long = 0xFF15161C,
  /** Background opacity 0..100 (0 = fully transparent, home screen shows through). All themes. */
  val backgroundOpacity: Int = 100,
  /** Text size scale in percent, 80..140. */
  val textScale: Int = 100,
  val density: Density = Density.COMFORTABLE,
  /** Workspace and last update under the title. Off, it still appears when the widget is offline. */
  @SerialName("look2_showSubtitle") val showSubtitle: Boolean = false,
  val showCount: Boolean = false,
  val showListName: Boolean = true,
  val showDueChip: Boolean = true,
  /** The ring completes the task in ClickUp. Off: tasks are shared, so a stray tap would close one for everyone. */
  val showCheckCircle: Boolean = false,
  /** One line of the task's description under its name; off, an icon says there is one. */
  @SerialName("look2_showSnippet") val showSnippet: Boolean = false,
  /** Status name, in its own color. */
  val showStatus: Boolean = true,
  /** Priority as the color of each row's ring. */
  val showPriority: Boolean = true,
  /** Tag names, in their own colors. */
  val showTags: Boolean = true,
  /** Subtasks done and in all, e.g. "0/2". */
  val showSubtasks: Boolean = true,
  /** The icon that says a task has a description. */
  val showDescriptionIcon: Boolean = true,
  /** "Requester" custom field (color dot + name) in each row's meta line. */
  val showRequester: Boolean = false,
  /** Optional processed (downscaled, pre-blurred) background image in app-private storage. */
  val backgroundImagePath: String? = null,
  /** 0..25 blur radius that was applied to [backgroundImagePath] (informational / for re-processing). */
  val backgroundBlur: Int = 0,
) {
  val isListMode: Boolean get() = listId.isNotBlank()

  companion object {
    const val DEFAULT_TITLE = "Upcoming"
    const val MIN_TASKS = 3
    const val MAX_TASKS = 50
  }
}

/** App-wide settings (not per widget). */
@Serializable
data class AppSettings(
  /** Background refresh period. WorkManager's floor is 15 min; offered: 15, 30, 60, 120. */
  val refreshMinutes: Int = 15,
  /** Seconds a quick-complete waits (with Undo) before it is sent to ClickUp. 3..10 */
  val undoSeconds: Int = 4,
  /** Use built-in sample tasks instead of ClickUp (no token needed). */
  val demoMode: Boolean = false,
  /** List last used by "New task" in My Tasks mode (prefilled next time). */
  val lastNewTaskListId: String = "",
  val lastNewTaskListName: String = "",
  /** Where [lastNewTaskListId] is valid: "demo", or the workspace id it belongs to. Ignored on mismatch. */
  val lastNewTaskScope: String = "",
) {
  companion object {
    val REFRESH_CHOICES = listOf(15, 30, 60, 120)
  }
}

package net.jwowk.clickupwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.serialization.json.Json
import net.jwowk.clickupwidget.MainActivity
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.ui.config.ConfigActivity
import net.jwowk.clickupwidget.ui.detail.TaskDetailActivity
import net.jwowk.clickupwidget.ui.newtask.NewTaskActivity

/** Intent contracts between the widget and the app screens. */
object Nav {
  /** JSON of the tapped [TaskItem] so the detail screen renders instantly before fetching more. */
  const val EXTRA_TASK_JSON = "net.jwowk.clickupwidget.extra.TASK_JSON"

  /** From https://app.clickup.com/.well-known/assetlinks.json. */
  private const val CLICKUP_APP = "co.mangotechnologies.clickup"

  private val json = Json { ignoreUnknownKeys = true }

  /**
   * Detail screen for [task] opened from widget [appWidgetId]. The data URI makes every row's
   * PendingIntent distinct (extras alone don't count for PendingIntent equality).
   */
  fun detailIntent(context: Context, appWidgetId: Int, task: TaskItem): Intent =
    Intent(context, TaskDetailActivity::class.java)
      .setData(Uri.parse("clickupwidget://task/$appWidgetId/${Uri.encode(task.id)}"))
      .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
      .putExtra(EXTRA_TASK_JSON, json.encodeToString(TaskItem.serializer(), task))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

  /**
   * [task] in the ClickUp app when it's installed and takes the link, otherwise wherever the link opens.
   * Naming the app skips Android's browser-or-app choice, which can go to a ClickUp PWA instead.
   */
  fun clickUpIntent(context: Context, task: TaskItem): Intent =
    clickUpIntent(context, task.url ?: "https://app.clickup.com/t/${task.id}")

  /** The ClickUp app's own start screen, or the web app. */
  fun clickUpHomeIntent(context: Context): Intent =
    context.packageManager.getLaunchIntentForPackage(CLICKUP_APP) ?: clickUpIntent(context, "https://app.clickup.com")

  /**
   * The ClickUp app's own new-task screen: the same message its stock widget's "+ Task" button sends (seen in
   * ClickUp 7.7.1). It's undocumented, so callers must handle it failing to start.
   */
  fun clickUpNewTaskIntent(): Intent =
    Intent()
      .setClassName(CLICKUP_APP, "$CLICKUP_APP.MainActivity")
      .putExtra("shareAction", "createTask")
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  /** Opens a ClickUp [url] in the ClickUp app, or in the browser without it. */
  fun clickUpIntent(context: Context, url: String): Intent {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val inApp = Intent(view).setPackage(CLICKUP_APP)
    return if (context.packageManager.resolveActivity(inApp, 0) != null) inApp else view
  }

  fun taskFromIntent(intent: Intent): TaskItem? =
    intent.getStringExtra(EXTRA_TASK_JSON)?.let {
      runCatching { json.decodeFromString(TaskItem.serializer(), it) }.getOrNull()
    }

  /** New task from widget [appWidgetId]: ClickUp's own screen, or our sheet when that can't open. */
  fun newTaskIntent(context: Context, appWidgetId: Int): Intent =
    Intent(context, NewTaskActivity::class.java)
      .setData(Uri.parse("clickupwidget://newtask/$appWidgetId"))
      .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

  /** Settings for one placed widget (also used outside the launcher's configure flow). */
  fun configIntent(context: Context, appWidgetId: Int): Intent =
    Intent(context, ConfigActivity::class.java)
      .setData(Uri.parse("clickupwidget://config/$appWidgetId"))
      .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  fun mainIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

package net.jwowk.clickupwidget.work

import net.jwowk.clickupwidget.R
import net.jwowk.clickupwidget.data.model.ClickUpApiException
import net.jwowk.clickupwidget.data.model.LoadState
import net.jwowk.clickupwidget.data.model.NoTokenException
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.data.model.WidgetSnapshot
import java.io.IOException

/**
 * What the widget shows after a refresh failed with [e]. Tasks from an earlier refresh stay, marked "offline" when
 * the connection failed and with the reason otherwise. [text] is [android.content.Context.getString].
 */
internal fun WidgetSnapshot.afterFailure(e: Throwable, text: (id: Int, args: Array<Any>) -> String): WidgetSnapshot {
  if (e is NoTokenException) return WidgetSnapshot(loadState = LoadState.SETUP)
  // A rejected token won't fix itself: say so instead of showing stale tasks forever.
  if (e is ClickUpApiException && e.code == 401) {
    return WidgetSnapshot(loadState = LoadState.ERROR, errorMessage = text(R.string.w_err_token, emptyArray()), authError = true)
  }
  val message = when {
    e is ClickUpApiException && e.code == 403 -> text(R.string.w_err_access, emptyArray())
    e is ClickUpApiException -> text(R.string.w_err_http, arrayOf(e.code))
    e is IOException -> text(R.string.w_err_network, emptyArray())
    else -> text(R.string.w_err_other, emptyArray())
  }
  if (loadState != LoadState.READY) return WidgetSnapshot(loadState = LoadState.ERROR, errorMessage = message)
  return if (e is IOException) copy(offline = true, problem = null) else copy(offline = false, problem = message)
}

/** Freshly fetched tasks with the colors and counts [old] had, until the new ones are in. */
internal fun List<TaskItem>.withExtrasFrom(old: List<TaskItem>): List<TaskItem> {
  val before = old.associateBy { it.id }
  return map { task ->
    val was = before[task.id]
    if (was == null) return@map task
    val colored = if (task.listColorHex == null && was.listId == task.listId) task.copy(listColorHex = was.listColorHex) else task
    if (task.subtaskCount > 0) colored else colored.copy(subtaskCount = was.subtaskCount, subtasksDone = was.subtasksDone)
  }
}

/** These tasks with the colors and counts of [full]; a task completed meanwhile stays gone. */
internal fun List<TaskItem>.replaceExtras(full: List<TaskItem>): List<TaskItem> {
  val by = full.associateBy { it.id }
  return map { task ->
    by[task.id]?.let {
      task.copy(listColorHex = it.listColorHex, subtaskCount = it.subtaskCount, subtasksDone = it.subtasksDone)
    } ?: task
  }
}

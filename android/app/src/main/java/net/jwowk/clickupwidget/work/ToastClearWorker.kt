package net.jwowk.clickupwidget.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import net.jwowk.clickupwidget.widget.WidgetStore

/**
 * Clears an expired widget toast, or a refresh that never finished, and re-renders (a real state change, so the
 * widget recomposes). Nothing else redraws the widget once either runs out.
 */
class ToastClearWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val ctx = applicationContext
    val glanceId = WidgetStore.glanceIdOrNull(ctx, inputData.getInt(WidgetWork.KEY_APP_WIDGET_ID, -1))
      ?: return Result.success()
    val now = System.currentTimeMillis()
    WidgetStore.updateAndRender(ctx, glanceId) { it.copy(ui = it.ui.withoutExpired(now)) }
    return Result.success()
  }
}

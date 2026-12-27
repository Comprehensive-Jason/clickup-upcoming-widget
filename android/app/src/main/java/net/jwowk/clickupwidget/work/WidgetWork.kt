package net.jwowk.clickupwidget.work

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import net.jwowk.clickupwidget.data.model.WidgetUiState
import java.util.concurrent.TimeUnit

/** Work names, tags and enqueue helpers for the widget's background jobs. */
object WidgetWork {
  const val KEY_APP_WIDGET_ID = "appWidgetId"
  const val KEY_TASK_ID = "taskId"
  const val KEY_LIST_ID = "listId"
  const val KEY_MANUAL = "manual"
  /** Skip the fetch when this widget was fetched moments ago (placement bursts, periodic right after onUpdate). */
  const val KEY_DEDUPE = "dedupe"
  const val PERIODIC = "refresh-all"
  private const val NO_WIDGET = -1

  /** Every request for one widget carries this tag so it can be cancelled when the widget is removed. */
  fun widgetTag(appWidgetId: Int) = "widget-$appWidgetId"
  fun refreshName(appWidgetId: Int?) = "refresh-${appWidgetId ?: "all-now"}"
  fun completeName(appWidgetId: Int, taskId: String) = "complete-$appWidgetId-$taskId"
  fun toastName(appWidgetId: Int) = "toast-$appWidgetId"
  fun refreshExpiryName(appWidgetId: Int) = "refresh-expiry-$appWidgetId"

  /**
   * One-time refresh of one widget (or all when null). Manual refreshes replace an in-flight one and
   * flag "Refreshing…"; automatic ones keep an existing request. Automatic ones have no network constraint,
   * so they never hang and an offline fetch marks the widget offline.
   *
   * Manual refreshes on Android 12+ are expedited and require network. A plain job from a background app gets
   * no network under Battery Saver (and similar vendor power modes), so a Refresh tap used to do nothing until
   * the app next came to the foreground. An expedited job that declares a network need is let through; past the
   * system's quota it runs as a normal job. Offline, it waits for a connection (a tap on the
   * widget's Refresh button has already said so, see [net.jwowk.clickupwidget.widget.RefreshAction]). Older Android would run expedited
   * work as a foreground service with a notification, so manual refreshes stay plain there.
   */
  fun refresh(context: Context, appWidgetId: Int?, manual: Boolean, delayMs: Long = 0, dedupe: Boolean = false) {
    val req = OneTimeWorkRequestBuilder<RefreshWorker>()
      .setInputData(
        workDataOf(KEY_APP_WIDGET_ID to (appWidgetId ?: NO_WIDGET), KEY_MANUAL to manual, KEY_DEDUPE to dedupe),
      )
      .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
      .apply { if (appWidgetId != null) addTag(widgetTag(appWidgetId)) }
      .apply {
        if (manual && delayMs == 0L && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
          // The system lifts the power-saving network block only for jobs that declare they need network.
          setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        }
      }
      .build()
    val policy = if (manual || delayMs > 0) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(context).enqueueUniqueWork(refreshName(appWidgetId), policy, req)
  }

  /** Commit a quick-complete after the Undo window. */
  fun complete(context: Context, appWidgetId: Int, taskId: String, listId: String, delaySeconds: Int) {
    val req = OneTimeWorkRequestBuilder<CompleteTaskWorker>()
      .setInputData(workDataOf(KEY_APP_WIDGET_ID to appWidgetId, KEY_TASK_ID to taskId, KEY_LIST_ID to listId))
      .setInitialDelay(delaySeconds.toLong(), TimeUnit.SECONDS)
      .addTag(widgetTag(appWidgetId))
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(completeName(appWidgetId, taskId), ExistingWorkPolicy.KEEP, req)
  }

  fun cancelComplete(context: Context, appWidgetId: Int, taskId: String) {
    WorkManager.getInstance(context).cancelUniqueWork(completeName(appWidgetId, taskId))
  }

  /** Re-render after [delayMs] so an expired toast disappears. */
  fun clearToastLater(context: Context, appWidgetId: Int, delayMs: Long) =
    clearExpiredLater(context, appWidgetId, delayMs, toastName(appWidgetId))

  /** Re-render once a manual refresh counts as abandoned, so the Refresh button doesn't stay gray. */
  fun expireRefreshLater(context: Context, appWidgetId: Int) =
    clearExpiredLater(context, appWidgetId, WidgetUiState.REFRESH_TIMEOUT_MS + 1_000, refreshExpiryName(appWidgetId))

  private fun clearExpiredLater(context: Context, appWidgetId: Int, delayMs: Long, name: String) {
    val req = OneTimeWorkRequestBuilder<ToastClearWorker>()
      .setInputData(workDataOf(KEY_APP_WIDGET_ID to appWidgetId))
      .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
      .addTag(widgetTag(appWidgetId))
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
  }

  fun cancelForWidget(context: Context, appWidgetId: Int) {
    WorkManager.getInstance(context).cancelAllWorkByTag(widgetTag(appWidgetId))
  }

  fun schedulePeriodic(context: Context, refreshMinutes: Int) {
    val minutes = refreshMinutes.coerceAtLeast(15).toLong()
    // Initial delay: placing a widget already fetches via onUpdate, so the first period need not run at once.
    val req = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
      .setInitialDelay(minutes, TimeUnit.MINUTES)
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
      .setInputData(workDataOf(KEY_APP_WIDGET_ID to NO_WIDGET, KEY_MANUAL to false, KEY_DEDUPE to true))
      .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
  }

  fun cancelPeriodic(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
  }

  internal fun widgetIdFrom(value: Int): Int? = value.takeIf { it != NO_WIDGET }
}

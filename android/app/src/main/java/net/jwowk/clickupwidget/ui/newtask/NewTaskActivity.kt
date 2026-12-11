package net.jwowk.clickupwidget.ui.newtask

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import net.jwowk.clickupwidget.ui.Nav
import net.jwowk.clickupwidget.ui.detail.DetailTheme
import net.jwowk.clickupwidget.work.WidgetWork

/**
 * Opened from the widget header's + button (see [Nav.newTaskIntent]). Hands over to the ClickUp app's own new-task
 * screen; without the app, shows our bottom sheet instead, themed per widget like the detail sheet. The sheet closes
 * on outside tap, back, or after a successful create.
 */
class NewTaskActivity : ComponentActivity() {
  private val viewModel: NewTaskViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // A restored instance is already showing the sheet.
    if (savedInstanceState == null && openClickUp(intent)) {
      finish()
      return
    }
    enableEdgeToEdge()
    openFrom(intent, force = false)
    setContent {
      LaunchedEffect(viewModel.created) { if (viewModel.created) finish() }
      DetailTheme(viewModel.config) {
        NewTaskScreen(viewModel, onDismiss = ::finish)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (openClickUp(intent)) finish() else openFrom(intent, force = true)
  }

  /** Opens ClickUp's new-task screen; false when the app is missing or no longer allows it. */
  private fun openClickUp(intent: Intent): Boolean {
    try {
      startActivity(Nav.clickUpNewTaskIntent())
    } catch (_: ActivityNotFoundException) {
      return false
    } catch (_: SecurityException) {
      return false
    }
    // ClickUp doesn't report back, so look for the new task once there's been time to write it.
    val id = intent.widgetId()
    if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
      WidgetWork.refresh(this, id, manual = false, delayMs = REFRESH_AFTER_MS)
    }
    return true
  }

  private fun openFrom(intent: Intent, force: Boolean) = viewModel.open(intent.widgetId(), force)

  private fun Intent.widgetId() =
    getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

  private companion object {
    const val REFRESH_AFTER_MS = 60_000L
  }
}

package net.jwowk.clickupwidget.work

import net.jwowk.clickupwidget.R
import net.jwowk.clickupwidget.data.model.ClickUpApiException
import net.jwowk.clickupwidget.data.model.LoadState
import net.jwowk.clickupwidget.data.model.NoTokenException
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.data.model.WidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RefreshResultTest {
  private val ready = WidgetSnapshot(loadState = LoadState.READY, tasks = listOf(TaskItem("a", "A")), fetchedAtMs = 5)
  private val names = mapOf(
    R.string.w_err_token to "token", R.string.w_err_access to "access", R.string.w_err_http to "http",
    R.string.w_err_network to "network", R.string.w_err_other to "other",
  )

  private fun WidgetSnapshot.after(e: Throwable) =
    afterFailure(e) { id, args -> (listOf(names.getValue(id)) + args).joinToString(" ") }

  @Test fun onlyAFailedConnectionIsOffline() {
    assertEquals(ready.copy(offline = true), ready.after(IOException()))
    assertEquals(ready.copy(problem = "http 500"), ready.after(ClickUpApiException(500, "x")))
    assertEquals(ready.copy(problem = "access"), ready.after(ClickUpApiException(403, "x")))
    assertEquals(ready.copy(problem = "other"), ready.after(IllegalStateException()))
  }

  @Test fun theLatestFailureReplacesTheOneBefore() {
    val offline = ready.after(ClickUpApiException(500, "x")).after(IOException())
    assertTrue(offline.offline)
    assertNull(offline.problem)
    assertFalse(offline.after(ClickUpApiException(500, "x")).offline)
  }

  @Test fun withoutTasksTheReasonFillsTheWidget() {
    val s = WidgetSnapshot().after(IOException())
    assertEquals(LoadState.ERROR to "network", s.loadState to s.errorMessage)
  }

  @Test fun aBadOrMissingTokenDropsTheTasks() {
    val rejected = ready.after(ClickUpApiException(401, "x"))
    assertEquals(LoadState.ERROR to true, rejected.loadState to rejected.authError)
    assertTrue(rejected.tasks.isEmpty())
    assertEquals(LoadState.SETUP, ready.after(NoTokenException()).loadState)
  }

  @Test fun extrasCarryOverUntilTheNewOnesAreIn() {
    val old = listOf(
      TaskItem("a", "A", listId = "1", listColorHex = "#e50000", subtaskCount = 3, subtasksDone = 1),
      TaskItem("b", "B", listId = "1", listColorHex = "#e50000"),
    )
    val fetched = listOf(TaskItem("a", "A2", listId = "1"), TaskItem("b", "B", listId = "2"), TaskItem("c", "C"))
    val shown = fetched.withExtrasFrom(old)
    // Same list: same color. b moved to another list, whose color isn't known yet.
    assertEquals(listOf(old[0].copy(name = "A2"), fetched[1], fetched[2]), shown)

    val full = listOf(shown[0].copy(subtaskCount = 4), shown[1].copy(listColorHex = "#0f5096"), shown[2])
    // a was completed while the extras loaded: it stays gone.
    assertEquals(full.drop(1), shown.drop(1).replaceExtras(full))
  }
}

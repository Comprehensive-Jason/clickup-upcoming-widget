package net.jwowk.clickupwidget.widget

import net.jwowk.clickupwidget.data.model.LoadState
import net.jwowk.clickupwidget.data.model.DueFilter
import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.data.model.WidgetConfig
import net.jwowk.clickupwidget.data.model.WidgetSnapshot
import net.jwowk.clickupwidget.data.model.WidgetUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
  private val tasks = listOf(
    TaskItem("a", "A", status = "to do", priority = Priority.HIGH),
    TaskItem("b", "B", status = "doing", priority = Priority.LOW),
  )

  private fun state(statuses: Set<String>?, priorities: Set<String>? = null, open: Boolean = false) = WidgetState(
    config = WidgetConfig(dueFilter = DueFilter.ALL, statusDefault = ""),
    snapshot = WidgetSnapshot(loadState = LoadState.READY, tasks = tasks),
    ui = WidgetUiState(filterBarOpen = open, selectedStatuses = statuses, selectedPriorities = priorities),
  )

  @Test fun opensBarWhenFiltersHideEverything() {
    // "to do" only + "low" only: a proper subset on both dimensions with no task matching both.
    val s = state(setOf("to do"), setOf("low")).openBarIfFilteredEmpty(0)
    assertTrue(s.ui.filterBarOpen)
  }

  @Test fun leavesBarAloneWhenSomethingMatches() {
    assertFalse(state(setOf("to do")).openBarIfFilteredEmpty(0).ui.filterBarOpen)
  }

  @Test fun neverClosesAnOpenBar() {
    assertTrue(state(null, open = true).openBarIfFilteredEmpty(0).ui.filterBarOpen)
  }

  @Test fun ignoresNonReadySnapshots() {
    val s = state(setOf("to do"), setOf("low")).let { it.copy(snapshot = it.snapshot.copy(loadState = LoadState.ERROR)) }
    assertFalse(s.openBarIfFilteredEmpty(0).ui.filterBarOpen)
  }

  @Test fun refreshingWhileTheRefreshIsRecent() {
    val ui = WidgetUiState(refreshStartedMs = 1_000)
    assertTrue(ui.isRefreshing(1_000 + WidgetUiState.REFRESH_TIMEOUT_MS - 1))
  }

  @Test fun notRefreshingWhenNoneStarted() {
    assertFalse(WidgetUiState().isRefreshing(5_000))
  }

  // A refresh whose worker was killed never clears its flag; it must not block the Refresh button forever.
  @Test fun abandonedRefreshStopsCounting() {
    val ui = WidgetUiState(refreshStartedMs = 1_000)
    assertFalse(ui.isRefreshing(1_000 + WidgetUiState.REFRESH_TIMEOUT_MS))
  }

  // State saved by 0.7.0 and earlier carries "refreshing": true, which may be stuck: it must read as not refreshing.
  @Test fun oldStuckFlagIsIgnored() {
    val ui = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
      .decodeFromString(WidgetUiState.serializer(), """{"refreshing":true}""")
    assertFalse(ui.isRefreshing(5_000))
  }
}

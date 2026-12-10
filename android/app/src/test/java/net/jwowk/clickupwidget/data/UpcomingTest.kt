package net.jwowk.clickupwidget.data

import net.jwowk.clickupwidget.data.model.DueFilter
import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.data.model.WidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** The Upcoming layout: Overdue, then Today, then each following day. "Now" is Thursday 2026-12-10, 10:00 in Berkeley. */
class UpcomingTest {
  private val pacific = ZoneId.of("America/Los_Angeles")

  private fun at(y: Int, m: Int, d: Int, h: Int = 4): Long =
    LocalDateTime.of(y, m, d, h, 0).atZone(pacific).toInstant().toEpochMilli()

  private val now = at(2026, 12, 10, 10)

  private fun task(id: String, dueMs: Long?, prio: Priority = Priority.NONE, statusType: String = "open") =
    TaskItem(id = id, name = "Task $id", dueMs = dueMs, priority = prio, status = "s", statusType = statusType)

  private fun view(vararg tasks: TaskItem) = TaskLogic.buildView(
    tasks.toList(), WidgetConfig(dueFilter = DueFilter.UPCOMING), null, null, emptyList(), now, pacific, Locale.US,
  )

  private fun sections(vararg tasks: TaskItem) = Upcoming.sections(view(*tasks).visible, now, pacific, Locale.US)

  @Test fun overdueComesFirstThenTodayThenEachFollowingDay() {
    val got = sections(
      task("sat", at(2026, 12, 12)), task("june", at(2026, 6, 28)), task("today", at(2026, 12, 10)),
      task("tomorrow", at(2026, 12, 11)), task("lastweek", at(2026, 12, 3)),
    )
    assertEquals(
      listOf("Overdue", "Today · Thursday 12-10", "Tomorrow · Friday 12-11", "Saturday 12-12"),
      got.map { it.title },
    )
    assertEquals(
      listOf(listOf("june", "lastweek"), listOf("today"), listOf("tomorrow"), listOf("sat")),
      got.map { s -> s.rows.map { it.task.id } },
    )
  }

  @Test fun todayIsShownEvenWhenNothingIsDue() {
    val got = sections(task("june", at(2026, 6, 28)), task("sat", at(2026, 12, 12)))
    assertEquals(listOf("Overdue", "Today · Thursday 12-10", "Saturday 12-12"), got.map { it.title })
    assertTrue(got[1].rows.isEmpty())
  }

  @Test fun noTasksMeansNoSections() = assertEquals(emptyList<UpcomingSection>(), sections())

  @Test fun tasksSharingADayShareAHeadingMostUrgentFirst() {
    val got = sections(
      task("low", at(2026, 12, 12, 9), Priority.LOW), task("urgent", at(2026, 12, 12, 17), Priority.URGENT),
    )
    assertEquals(listOf("urgent", "low"), got.last().rows.map { it.task.id })
  }

  @Test fun anotherYearIsSpelledOut() {
    assertEquals("Monday 2027-01-04", sections(task("a", at(2027, 1, 4))).last().title)
  }

  @Test fun undatedAndFinishedTasksStayOut() {
    val v = view(
      task("undated", null), task("done", at(2026, 12, 1), statusType = "done"),
      task("closed", at(2026, 12, 1), statusType = "closed"), task("open", at(2026, 12, 1)),
    )
    assertEquals(listOf("open"), v.visible.map { it.task.id })
    assertEquals(1, v.total)
  }

  @Test fun rowDatesAreIsoWithTheYearOnlyWhenItDiffers() {
    assertEquals("06-28", Upcoming.shortDate(at(2026, 6, 28, 1), now, pacific))
    assertEquals("2025-12-30", Upcoming.shortDate(at(2025, 12, 30), now, pacific))
  }
}

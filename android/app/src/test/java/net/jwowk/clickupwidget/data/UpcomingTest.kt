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
      listOf("Overdue", "Thursday, Dec 10 • Today", "Friday, Dec 11 • Tomorrow", "Saturday, Dec 12"),
      got.map { it.title },
    )
    assertEquals(
      listOf(listOf("june", "lastweek"), listOf("today"), listOf("tomorrow"), listOf("sat")),
      got.map { s -> s.rows.map { it.task.id } },
    )
  }

  @Test fun todayIsShownEvenWhenNothingIsDue() {
    val got = sections(task("june", at(2026, 6, 28)), task("sat", at(2026, 12, 12)))
    assertEquals(listOf("Overdue", "Thursday, Dec 10 • Today", "Saturday, Dec 12"), got.map { it.title })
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
    assertEquals("Monday, Jan 4, 2027", sections(task("a", at(2027, 1, 4))).last().title)
  }

  @Test fun undatedAndFinishedTasksStayOut() {
    val v = view(
      task("undated", null), task("done", at(2026, 12, 1), statusType = "done"),
      task("closed", at(2026, 12, 1), statusType = "closed"), task("open", at(2026, 12, 1)),
    )
    assertEquals(listOf("open"), v.visible.map { it.task.id })
    assertEquals(1, v.total)
  }

  private fun label(dueMs: Long, underDay: Boolean, estimateMs: Long? = null) =
    Upcoming.dateLabel(task("a", dueMs).copy(estimateMs = estimateMs), now, underDay, pacific, Locale.US)

  @Test fun anOverdueRowGivesItsDate() {
    assertEquals("Nov 28", label(at(2026, 11, 28), underDay = false))
    assertEquals("Yesterday", label(at(2026, 12, 9), underDay = false))
    assertEquals("Dec 30, 2025", label(at(2025, 12, 30), underDay = false))
  }

  @Test fun theTimeEstimateFollowsTheDate() {
    assertEquals("Nov 28 · 30m", label(at(2026, 11, 28), underDay = false, estimateMs = 30 * 60_000L))
    assertEquals("Dec 1 · 1h 20m", label(at(2026, 12, 1), underDay = false, estimateMs = 80 * 60_000L))
    assertEquals("Dec 1 · 2h", label(at(2026, 12, 1), underDay = false, estimateMs = 120 * 60_000L))
  }

  @Test fun underADayHeadingOnlyTheTimeAndEstimateAreLeftToSay() {
    assertEquals(null, label(at(2026, 12, 12), underDay = true))
    assertEquals("15m", label(at(2026, 12, 12), underDay = true, estimateMs = 15 * 60_000L))
    assertEquals("14:00", label(at(2026, 12, 12, 14), underDay = true))
    assertEquals("14:00 · 1h", label(at(2026, 12, 12, 14), underDay = true, estimateMs = 3_600_000L))
  }

  /** ClickUp stores a date with no time as 04:00 where it was set: here, on the East Coast, or in UTC. */
  @Test fun aDateWithNoTimeShowsNoTime() {
    assertEquals(null, label(at(2026, 12, 12, 4), underDay = true))
    assertEquals(null, label(at(2026, 12, 12, 1), underDay = true))
    assertEquals(null, label(at(2026, 12, 12, 20), underDay = true))
  }
}

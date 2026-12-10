package net.jwowk.clickupwidget.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One heading of the Upcoming layout and the tasks under it. Only Today can be empty. */
data class UpcomingSection(val due: DueClass, val title: String, val rows: List<TaskRow>)

/** Groups dated tasks the way Todoist's Upcoming view does: Overdue, then Today, then each following day. */
object Upcoming {
  private val MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd", Locale.ROOT)

  /** Keeps the order of [rows] (from [TaskLogic.buildView]) inside each section; undated rows are dropped. */
  fun sections(
    rows: List<TaskRow>,
    nowMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
  ): List<UpcomingSection> {
    val dated = rows.mapNotNull { r -> r.task.dueMs?.let { day(it, zone) to r } }
    if (dated.isEmpty()) return emptyList()
    val today = day(nowMs, zone)
    val (overdue, rest) = dated.partition { (day, _) -> day < today }
    val byDay = rest.groupBy({ it.first }, { it.second })
    return buildList {
      if (overdue.isNotEmpty()) add(UpcomingSection(DueClass.OVERDUE, "Overdue", overdue.map { it.second }))
      (byDay.keys + today).sorted().forEach { day ->
        add(UpcomingSection(dueClass(day, today), dayTitle(day, today, locale), byDay[day].orEmpty()))
      }
    }
  }

  /** ISO date, with the year only when it isn't this one: "06-28", "2025-12-30". */
  fun shortDate(dueMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    shortDate(day(dueMs, zone), day(nowMs, zone))

  private fun shortDate(day: LocalDate, today: LocalDate): String =
    if (day.year == today.year) day.format(MONTH_DAY) else day.toString()

  private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

  private fun dueClass(day: LocalDate, today: LocalDate): DueClass = when {
    day == today -> DueClass.TODAY
    day <= today.plusDays(7) -> DueClass.SOON
    else -> DueClass.LATER
  }

  private fun dayTitle(day: LocalDate, today: LocalDate, locale: Locale): String {
    val name = "${day.format(DateTimeFormatter.ofPattern("EEEE", locale))} ${shortDate(day, today)}"
    return when (day) {
      today -> "Today · $name"
      today.plusDays(1) -> "Tomorrow · $name"
      else -> name
    }
  }
}

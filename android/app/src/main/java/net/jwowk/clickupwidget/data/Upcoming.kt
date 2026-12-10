package net.jwowk.clickupwidget.data

import net.jwowk.clickupwidget.data.model.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One heading of the Upcoming layout and the tasks under it. Only Today can be empty. */
data class UpcomingSection(val due: DueClass, val title: String, val rows: List<TaskRow>)

/** Groups and labels dated tasks the way Todoist's Upcoming widget does: Overdue, then Today, then each following day. */
object Upcoming {
  /**
   * ClickUp gives a date with no time as 04:00 in the zone it was set in, with nothing to say so. Tasks set on
   * the East Coast, or through the API in UTC, keep those zones' 04:00.
   */
  private val NO_TIME = LocalTime.of(4, 0)
  private val OTHER_ZONES = listOf(ZoneId.of("America/New_York"), ZoneOffset.UTC)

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

  /**
   * A row's date: "Nov 28 · 30m", "Yesterday 20:00". With [underDay], the heading already gives the day, so only
   * the time and the estimate are left ("14:00 · 1h"). Null when there is nothing to say.
   */
  fun dateLabel(
    task: TaskItem,
    nowMs: Long,
    underDay: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
  ): String? {
    val dueMs = task.dueMs ?: return null
    val due = Instant.ofEpochMilli(dueMs)
    val hasTime = (OTHER_ZONES + zone).none { due.atZone(it).toLocalTime() == NO_TIME }
    val whenDue = listOfNotNull(
      if (underDay) null else rowDay(day(dueMs, zone), day(nowMs, zone), locale),
      if (hasTime) due.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)) else null,
    ).joinToString(" ")
    return listOfNotNull(whenDue.ifEmpty { null }, task.estimateMs?.let(::duration)).joinToString(" · ").ifEmpty { null }
  }

  private fun rowDay(day: LocalDate, today: LocalDate, locale: Locale): String = when (day) {
    today.minusDays(1) -> "Yesterday"
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "MMM d" else "MMM d, yyyy", locale))
  }

  private fun duration(ms: Long): String? {
    val minutes = ms / 60_000
    return listOfNotNull("${minutes / 60}h".takeIf { minutes >= 60 }, "${minutes % 60}m".takeIf { minutes % 60 > 0 })
      .joinToString(" ").ifEmpty { null }
  }

  private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

  private fun dueClass(day: LocalDate, today: LocalDate): DueClass = when {
    day == today -> DueClass.TODAY
    day == today.plusDays(1) -> DueClass.TOMORROW
    day <= today.plusDays(7) -> DueClass.SOON
    else -> DueClass.LATER
  }

  private fun dayTitle(day: LocalDate, today: LocalDate, locale: Locale): String {
    val pattern = if (day.year == today.year) "EEEE, MMM d" else "EEEE, MMM d, yyyy"
    val name = day.format(DateTimeFormatter.ofPattern(pattern, locale))
    return when (day) {
      today -> "$name • Today"
      today.plusDays(1) -> "$name • Tomorrow"
      else -> name
    }
  }
}

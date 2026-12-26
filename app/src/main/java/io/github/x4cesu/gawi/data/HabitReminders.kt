package io.github.x4cesu.gawi.data

import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.kit.Notice
import io.github.x4cesu.gawi.kit.Page
import io.github.x4cesu.gawi.kit.ReminderSource
import io.github.x4cesu.gawi.kit.SettingsRepository
import io.github.x4cesu.gawi.kit.TimeSource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val TAG = "habit-"
private const val DAYS_AHEAD = 8L

/** Reminds of a habit only on days it is planned and still open. */
class HabitReminders(private val habits: Habits, private val settings: SettingsRepository, private val time: TimeSource) : ReminderSource {
    /** A reminder at 1 am belongs to the evening before, when the day starts later than that. */
    private fun moment(habit: HabitRow, day: LocalDate, dayStart: Int): Instant? {
        val at = LocalTime.ofSecondOfDay((habit.reminder ?: return null) * 60L)
        return (if (at.hour < dayStart) day.plusDays(1) else day).atTime(at).atZone(time.zone()).toInstant()
    }

    override suspend fun between(from: Instant, to: Instant): List<Notice> {
        val start = settings.current().dayStart
        val day = habits.dayOf(to, start)
        val data = habits.read()
        val histories = data.histories(day)
        return data.active.filter { habit ->
            val at = moment(habit, day, start)
            at != null && at > from && at <= to && histories.getValue(habit.id).stateOn(day) == DayState.OPEN
        }.map { habit ->
            val history = histories.getValue(habit.id)
            val progress = history.progress
            val unit = if (progress.inWeeks) "week" else "day"
            val text = if (progress.streak > 0) "Your streak is ${progress.streak} ${unit}${if (progress.streak == 1) "" else "s"}." else "A small step is enough."
            Notice(TAG + habit.id, habit.name, text, "Time for a habit", Page("today"))
        }
    }

    /** Also wakes at the start of each day, so the widget shows the new day. */
    override suspend fun nextAfter(time: Instant): Instant? {
        val start = settings.current().dayStart
        val today = habits.dayOf(time, start)
        val data = habits.read()
        if (data.active.isEmpty()) return null
        val histories = data.histories(today)
        val reminders = data.active.flatMap { habit ->
            val history = histories.getValue(habit.id)
            (0..DAYS_AHEAD).map(today::plusDays).filter { day ->
                val plan = history.planOn(day)
                if (day == today) history.stateOn(day) == DayState.OPEN else !history.isPaused(day) && (plan.perWeek > 0 || plan.isOn(day))
            }.mapNotNull { moment(habit, it, start) }
        }
        val newDay = today.plusDays(1).atTime(start, 0).atZone(this.time.zone()).toInstant()
        return (reminders + newDay).filter { it > time }.min()
    }

    override suspend fun stillTrue(tags: Set<String>): Set<String> {
        val day = habits.today()
        val histories = habits.read().let { data -> data.histories(day).filterKeys { id -> data.active.any { it.id == id } } }
        return tags.filter { tag -> tag.removePrefix(TAG).toLongOrNull()?.let(histories::get)?.stateOn(day) == DayState.OPEN }.toSet()
    }
}

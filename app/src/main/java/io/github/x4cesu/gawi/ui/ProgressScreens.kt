package io.github.x4cesu.gawi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.x4cesu.gawi.data.HabitData
import io.github.x4cesu.gawi.data.HabitRow
import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.domain.History
import io.github.x4cesu.gawi.domain.monday
import io.github.x4cesu.gawi.kit.*
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(data: HabitData, histories: Map<Long, History>) {
    var chosen by rememberSaveable { mutableLongStateOf(0) }
    TabPage("Progress") {
        val habit = data.active.firstOrNull { it.id == chosen } ?: data.active.firstOrNull()
        if (habit == null) {
            EmptyText("Your streaks and calendars show up here once you have a habit.")
            return@TabPage
        }
        if (data.active.size > 1) {
            FlowRow(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                data.active.forEach { Chip(it.name, it.id == habit.id) { chosen = it.id } }
            }
        }
        HabitProgress(habit, histories.getValue(habit.id))
    }
}

/** From the habit's name on the first tab. */
@Composable
fun HabitPage(data: HabitData, histories: Map<Long, History>, id: Long) {
    val app = LocalApp.current
    val habit = data.habits.firstOrNull { it.id == id }
    SubPage(habit?.name ?: "Habit", app::back, action = { if (habit != null) RoundIcon(AppIcons.Edit, "Change habit") { app.open("edit", id) } }) {
        if (habit == null) {
            EmptyText("This habit was deleted.")
            return@SubPage
        }
        val history = histories.getValue(id)
        val today = history.today
        Hint(planText(history.planOn(today)) + (habit.reminder?.let { ", reminder at ${minuteText(it)}" } ?: ""))
        if (!habit.archived) {
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) {
                when (history.stateOn(today)) {
                    DayState.OPEN -> QuietButton("Skip today") { app.mark(habit, today, history.amountOn(today), skipped = true) }
                    DayState.SKIPPED -> QuietButton("Do not skip today") { app.mark(habit, today, history.amountOn(today)) }
                    else -> Unit
                }
                if (data.openPause(id) == null) {
                    QuietButton("Pause") { app.switch { app.container.habits.pause(id) } }
                } else {
                    MainButton("Go on") { app.switch { app.container.habits.resume(id) } }
                }
            }
            Hint("Skipped and paused days never count as missed.", Modifier.padding(top = 6.dp))
        }
        HabitProgress(habit, history)
    }
}

@Composable
private fun HabitProgress(habit: HabitRow, history: History) =
    TwoColumns({ Numbers(habit, history) }, { MonthCalendar(habit, history) })

@Composable
private fun Numbers(habit: HabitRow, history: History) {
    val progress = history.progress
    val unit = if (progress.inWeeks) "weeks" else "days"
    Hint("Streak", Modifier.padding(top = 16.dp))
    BigAmount(lengthText(progress.streak, progress.inWeeks))
    Hint(
        when {
            history.isPaused(history.today) -> "Paused. Your streak waits for you."
            progress.streak > 0 && progress.missed > 0 -> "${progress.missed} missed in a row. It ends at ${habit.allowed}, so there is still time."
            progress.streak == 0 && progress.total > 0 -> "Everything you did still counts. Start again any day."
            habit.allowed == 1 -> "It ends when one of your planned $unit is missed."
            else -> "It ends only after ${habit.allowed} missed $unit in a row."
        },
    )
    Column(Modifier.padding(top = 8.dp)) {
        FactRow("Best streak", lengthText(progress.best, progress.inWeeks))
        Line()
        FactRow("Days done", "${progress.total}")
    }
}

@Composable
private fun MonthCalendar(habit: HabitRow, history: History) {
    val thisMonth = YearMonth.from(history.today)
    var shown by rememberSaveable(habit.id) { mutableStateOf(thisMonth.toString()) }
    val month = YearMonth.parse(shown)
    Row(Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        RoundIcon(AppIcons.Back, "Earlier month", enabled = month > YearMonth.from(history.start)) { shown = month.minusMonths(1).toString() }
        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = type.titleLarge, textAlign = TextAlign.Center)
        RoundIcon(AppIcons.Next, "Later month", enabled = month < thisMonth) { shown = month.plusMonths(1).toString() }
    }
    Row(Modifier.clearAndSetSemantics {}) {
        DayOfWeek.entries.forEach { Text(dayName(it, TextStyle.NARROW), Modifier.weight(1f), color = colors.soft, style = type.labelMedium, textAlign = TextAlign.Center) }
    }
    val first = monday(month.atDay(1))
    val weeks = (first.until(month.atEndOfMonth()).let { month.lengthOfMonth() + month.atDay(1).dayOfWeek.value - 1 } + 6) / 7
    val color = habitColor(habit.color)
    repeat(weeks) { week ->
        Row {
            repeat(7) { index ->
                val day = first.plusDays(week * 7L + index)
                Box(Modifier.weight(1f).padding(2.dp), Alignment.Center) {
                    if (YearMonth.from(day) != month) return@Box
                    val state = history.stateOn(day)
                    val mark = when (state) {
                        DayState.DONE -> Modifier.background(color, CircleShape)
                        DayState.MISSED -> Modifier.border(2.dp, color, CircleShape)
                        else -> Modifier
                    }
                    Column(
                        Modifier.sizeIn(minWidth = 38.dp, minHeight = 38.dp).then(mark).clearAndSetSemantics { contentDescription = "${longDate(day)}, ${if (day > history.today) "still to come" else state.word}" },
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "${day.dayOfMonth}", color = when {
                                state == DayState.DONE -> onHabitColor
                                state == DayState.MISSED || state == DayState.OPEN -> colors.ink
                                else -> colors.soft
                            },
                            style = if (day == history.today) type.titleMedium else type.bodyMedium,
                        )
                        if (day <= history.today && (state == DayState.SKIPPED || state == DayState.PAUSED)) Box(Modifier.size(14.dp, 2.dp).background(color))
                    }
                }
            }
        }
    }
    Hint("Filled: done. Circle: missed. Line under the number: skipped or paused.", Modifier.padding(top = 8.dp))
}

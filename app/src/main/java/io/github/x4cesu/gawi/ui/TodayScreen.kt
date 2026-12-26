package io.github.x4cesu.gawi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.x4cesu.gawi.data.HabitData
import io.github.x4cesu.gawi.data.HabitRow
import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.domain.History
import io.github.x4cesu.gawi.domain.weekOf
import io.github.x4cesu.gawi.kit.*
import java.time.LocalDate

@Composable
fun TodayScreen(data: HabitData, histories: Map<Long, History>, today: LocalDate) {
    val habits = data.active
    val days = List(7) { today.minusDays(6L - it) }
    TabPage("This week") {
        if (habits.isEmpty()) {
            EmptyText("Add one small habit to begin. Missing a day will not take your progress away.")
            return@TabPage
        }
        val states = habits.map { histories.getValue(it.id).stateOn(today) }
        val open = states.count { it == DayState.OPEN }
        val done = states.count { it == DayState.DONE }
        Hint(
            when {
                open == 0 && done == 0 -> "Nothing planned today. Enjoy your rest."
                open == 0 -> "All done for today."
                else -> "$done of ${open + done} done today"
            },
        )
        if (habits.any { it.reminder != null }) NotificationHint("Reminders are blocked, so ${io.github.x4cesu.gawi.Brand.NAME} cannot remind you of your habits.")
        BackupHint(data.records.isNotEmpty())
        var counting by rememberSaveable { mutableStateOf<String?>(null) }
        // Each of the seven days must stay easy to tap. Not measured here, because a page that moves to another layout cannot do that.
        val columns = if (LocalWide.current && LocalConfiguration.current.screenWidthDp >= 840 && habits.size > 1) 2 else 1
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(36.dp)) { repeat(columns) { DayNames(days, today, Modifier.weight(1f)) } }
        habits.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                row.forEach { habit ->
                    key(habit.id) { HabitLine(habit, histories.getValue(habit.id), days, Modifier.weight(1f)) { day -> counting = Page(day.toString(), habit.id).encode() } }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        // Kept above the columns, so turning the device does not close it.
        counting?.let(Page::decode)?.let { asked ->
            habits.firstOrNull { it.id == asked.id }?.let { habit -> AmountDialog(habit, histories.getValue(habit.id), LocalDate.parse(asked.route)) { counting = null } }
        }
    }
}

@Composable
private fun DayNames(days: List<LocalDate>, today: LocalDate, modifier: Modifier) = Row(modifier.wider().clearAndSetSemantics {}) {
    days.forEach { day ->
        Text(
            dayName(day.dayOfWeek), Modifier.weight(1f), color = if (day == today) colors.highlight else colors.soft,
            style = type.labelMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Clip,
        )
    }
}

/** Reaches a little into the side margins, so seven days fit a small phone at 48 dp each. */
private fun Modifier.wider() = layout { measurable, constraints ->
    val extra = 8.dp.roundToPx()
    val placed = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * extra))
    layout(constraints.maxWidth, placed.height) { placed.place(-extra, 0) }
}

private val TOP = 26.dp
private val DIP = 52.dp

/** One habit through seven days. A missed day dips, and then the line carries on. */
@Composable
private fun HabitLine(habit: HabitRow, history: History, days: List<LocalDate>, modifier: Modifier, onCount: (LocalDate) -> Unit) {
    val app = LocalApp.current
    Column(modifier.padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Open", role = Role.Button) { app.open("habit", habit.id) }.heightIn(min = 48.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Text(habit.name, Modifier.weight(1f), style = type.titleMedium)
            Hint(streakText(history.progress, history.isPaused(history.today)))
        }
        val plan = history.planOn(history.today)
        if (plan.perWeek > 0) Hint("${weekOf(history.today).count(history::isDone)} of ${plan.perWeek} this week")
        if (plan.target > 1) Hint("${history.amountOn(history.today)} of ${amountText(plan.target, habit)} today")
        val color = habitColor(habit.color)
        val inside = onHabitColor
        val hole = colors.background
        val quiet = colors.soft
        val states = days.map(history::stateOn)
        Box(Modifier.wider().fillMaxWidth().height(76.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val step = size.width / 7
                fun x(index: Int) = (step * (index + 0.5f)).let { if (layoutDirection == LayoutDirection.Rtl) size.width - it else it }
                fun y(index: Int) = (if (states[index] == DayState.MISSED) DIP else TOP).toPx()
                val from = days.indexOfFirst { it >= history.start }.coerceAtLeast(0)
                val line = Path().apply {
                    moveTo(x(from), y(from))
                    for (i in from + 1..6) {
                        val middle = (x(i - 1) + x(i)) / 2
                        cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
                    }
                }
                drawPath(line, color, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                states.forEachIndexed { i, state ->
                    val center = Offset(x(i), y(i))
                    fun ring(radius: Float, width: Float) {
                        drawCircle(hole, radius, center)
                        drawCircle(color, radius, center, style = Stroke(width))
                    }
                    when (state) {
                        DayState.DONE -> {
                            val r = (if (i == 6) 15.dp else 12.dp).toPx()
                            drawCircle(color, r, center)
                            val check = Path().apply {
                                moveTo(center.x - r * .42f, center.y + r * .02f)
                                lineTo(center.x - r * .1f, center.y + r * .36f)
                                lineTo(center.x + r * .45f, center.y - r * .32f)
                            }
                            drawPath(check, inside, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        DayState.MISSED -> ring(9.dp.toPx(), 4.dp.toPx())
                        DayState.OPEN -> {
                            ring(15.dp.toPx(), 4.dp.toPx())
                            val part = history.amountOn(days[i]).toFloat() / history.planOn(days[i]).target
                            if (part > 0) drawArc(color, -90f, 360 * part, true, center - Offset(9.dp.toPx(), 9.dp.toPx()), Size(18.dp.toPx(), 18.dp.toPx()))
                        }
                        DayState.SKIPPED, DayState.PAUSED -> {
                            ring(9.dp.toPx(), 2.5.dp.toPx())
                            drawLine(color, center - Offset(4.dp.toPx(), 0f), center + Offset(4.dp.toPx(), 0f), 2.5.dp.toPx(), StrokeCap.Round)
                        }
                        DayState.FREE -> if (i < from) drawCircle(quiet, 2.5.dp.toPx(), center) else ring(5.dp.toPx(), 2.5.dp.toPx())
                    }
                }
            }
            Row(Modifier.matchParentSize()) {
                days.forEachIndexed { i, day ->
                    val label = "${habit.name}, ${dayText(day, history.today)}, ${states[i].word}"
                    Box(
                        Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }
                            .clickable(onClickLabel = if (states[i] == DayState.DONE) "Change" else "Done", role = Role.Button) {
                                if (history.planOn(day).target > 1) onCount(day) else app.mark(habit, day, if (states[i] == DayState.DONE) 0 else 1)
                            },
                    )
                }
            }
        }
        Line()
    }
}

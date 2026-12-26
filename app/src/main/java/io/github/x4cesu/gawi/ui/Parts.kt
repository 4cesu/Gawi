package io.github.x4cesu.gawi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.x4cesu.gawi.Brand
import io.github.x4cesu.gawi.data.HabitRow
import io.github.x4cesu.gawi.data.dayStart
import io.github.x4cesu.gawi.domain.EVERY_DAY
import io.github.x4cesu.gawi.domain.History
import io.github.x4cesu.gawi.domain.Plan
import io.github.x4cesu.gawi.domain.Progress
import io.github.x4cesu.gawi.domain.dayBit
import io.github.x4cesu.gawi.kit.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

/** Changes by itself when a new day starts while the app is open. */
@Composable
fun rememberToday(): LocalDate {
    val app = LocalApp.current
    val start = LocalSettings.current.dayStart
    fun now() = app.container.habits.dayOf(app.container.time.now(), start)
    return key(start) {
        produceState(now()) {
            while (true) {
                value = now()
                delay(15_000)
            }
        }.value
    }
}

/** A change that can be undone, and that may change reminders and the widget. */
fun AppModel.edit(onDone: () -> Unit = {}, block: suspend () -> Undo) = act(onDone) { refreshAfter(block) }

/** For switches such as Pause and Go on, where a quick second tap means something else. */
fun AppModel.switch(block: suspend () -> Undo) = inTurn { refreshAfter(block) }

private suspend fun AppModel.refreshAfter(block: suspend () -> Undo): Undo {
    val undo = block()
    container.refresh()
    return Undo(undo.message) {
        undo.run()
        container.refresh()
    }
}

/** Saves one day. After a gap the user is welcomed back, never blamed. */
fun AppModel.mark(habit: HabitRow, day: LocalDate, amount: Int, skipped: Boolean = false, onDone: () -> Unit = {}) = inTurn(onDone) {
    val habits = container.habits
    val today = habits.today()
    val before = habits.read().histories(today)[habit.id]
    habits.mark(habit.id, day, amount, skipped)
    container.refresh()
    if (before == null || day != today || before.isDone(day)) return@inTurn null
    val now = habits.read().histories(today).getValue(habit.id)
    if (!now.isDone(day) || before.progress.missed == 0 || before.progress.total == 0) return@inTurn null
    say(if (before.progress.streak > 0) "Welcome back. Your streak goes on: ${lengthText(now.progress.streak, now.progress.inWeeks)}." else "Good to see you back. A new streak starts today.")
    null
}

fun lengthText(length: Int, inWeeks: Boolean) = "$length ${if (inWeeks) "week" else "day"}${if (length == 1) "" else "s"}"

fun streakText(progress: Progress, paused: Boolean) = when {
    paused -> "Paused"
    progress.streak > 0 && progress.missed > 0 -> "${lengthText(progress.streak, progress.inWeeks)}, ${progress.missed} missed"
    progress.streak > 0 -> lengthText(progress.streak, progress.inWeeks)
    progress.best > 0 -> "Best was ${lengthText(progress.best, progress.inWeeks)}"
    else -> "New"
}

fun amountText(amount: Int, habit: HabitRow) = if (habit.unit.isEmpty()) "$amount" else "$amount ${habit.unit}"

fun dayName(day: DayOfWeek, style: TextStyle = TextStyle.SHORT): String = day.getDisplayName(style, Locale.getDefault())

fun planText(plan: Plan): String = when {
    plan.perWeek == 1 -> "Once a week"
    plan.perWeek > 1 -> "${plan.perWeek} times a week"
    plan.days == EVERY_DAY -> "Every day"
    plan.days == 0b0011111 -> "Monday to Friday"
    else -> DayOfWeek.entries.filter { plan.days and dayBit(it) != 0 }.joinToString(", ") { dayName(it) }
}

val COLOR_NAMES = listOf("Coral", "Green", "Purple", "Blue", "Gold", "Pink")
private val LIGHT = listOf(0xFFD94A2C, 0xFF2E5B45, 0xFF8A4FA0, 0xFF2F78B0, 0xFF946800, 0xFFB83A72).map(::Color)
private val DARK = listOf(0xFFFF8A6E, 0xFF8FD0AE, 0xFFD39BE3, 0xFF7FBDEB, 0xFFF0C04A, 0xFFFF9AC4).map(::Color)

@Composable
fun habitColor(index: Int): Color = (if (colors == Brand.dark) DARK else LIGHT)[index.coerceIn(LIGHT.indices)]

/** Readable on top of [habitColor]. */
val onHabitColor @Composable get() = if (colors == Brand.dark) Color(0xFF10170F) else Color.White

@Composable
fun NumberInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { text -> onChange(text.filter(Char::isDigit).take(4)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
    shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)

/** For habits that are counted, such as 10 pages. */
@Composable
fun AmountDialog(habit: HabitRow, history: History, day: LocalDate, onClose: () -> Unit) {
    val app = LocalApp.current
    val target = history.planOn(day).target
    var amount by rememberText(history.amountOn(day).toString())
    val value = amount.toIntOrNull() ?: 0
    val step = when {
        target >= 1000 -> 500
        target >= 100 -> 25
        target >= 20 -> 5
        else -> 1
    }
    fun move(by: Int) { amount = (value + by).coerceIn(0, 9_999).toString() }
    FormDialog(habit.name, onDismiss = onClose, onConfirm = { app.mark(habit, day, value, onDone = onClose) }) {
        Hint("${dayText(day, history.today)}. The goal is ${amountText(target, habit)}.")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RoundIcon(AppIcons.Minus, "$step less") { move(-step) }
            NumberInput(habit.unit.ifEmpty { "Amount" }, amount, Modifier.weight(1f)) { amount = it }
            RoundIcon(AppIcons.Plus, "$step more") { move(step) }
        }
        if (value < target) QuietButton("All of it", Modifier.fillMaxWidth()) { app.mark(habit, day, target, onDone = onClose) }
    }
}

fun dayText(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> "${dayName(day.dayOfWeek, TextStyle.FULL)}, ${longDate(day)}"
}

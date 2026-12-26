package io.github.x4cesu.gawi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.x4cesu.gawi.data.HabitData
import io.github.x4cesu.gawi.data.HabitForm
import io.github.x4cesu.gawi.data.MAX_ALLOWED
import io.github.x4cesu.gawi.data.MAX_HABIT_NAME
import io.github.x4cesu.gawi.data.MAX_UNIT
import io.github.x4cesu.gawi.domain.EVERY_DAY
import io.github.x4cesu.gawi.domain.Plan
import io.github.x4cesu.gawi.domain.dayBit
import io.github.x4cesu.gawi.kit.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

fun minuteText(minute: Int) = clockText(LocalTime.ofSecondOfDay(minute * 60L))

private fun HabitData.planNow(id: Long) = plansOf(id).last().let { Plan(LocalDate.parse(it.since), it.days, it.perWeek, it.target) }

@Composable
fun HabitsScreen(data: HabitData) {
    val app = LocalApp.current
    TabPage("Habits") {
        if (data.habits.isEmpty()) EmptyText("No habits yet. Start with one that takes two minutes.")
        data.active.forEachIndexed { index, habit ->
            val plan = data.planNow(habit.id)
            val detail = listOfNotNull(
                "Paused".takeIf { data.openPause(habit.id) != null }, planText(plan),
                amountText(plan.target, habit).takeIf { plan.target > 1 }, habit.reminder?.let { "reminder ${minuteText(it)}" },
            ).joinToString(", ")
            ItemRow(habit.name, detail, onClick = { app.open("edit", habit.id) }) {
                if (index > 0) RoundIcon(AppIcons.Up, "Move ${habit.name} up") { app.change { app.container.habits.moveUp(habit.id); app.container.refresh() } }
                Icon(AppIcons.Next, null, tint = colors.soft)
            }
            Line()
        }
        if (data.archived.isNotEmpty()) {
            Section("Archived") {
                data.archived.forEach { habit ->
                    ItemRow(habit.name, "Its history is kept", onClick = { app.open("habit", habit.id) }) {
                        QuietButton("Bring back") { app.edit { app.container.habits.bringBack(habit.id) } }
                    }
                    Line()
                }
            }
        }
    }
}

private enum class Often(val label: String) { DAILY("Every day"), DAYS("Chosen days"), WEEK("Times a week") }

/** What is typed in the form. Saved as text, so it survives rotation and a closed app. */
@Serializable
private data class Draft(
    val name: String = "", val color: Int = 0, val counts: Boolean = false, val target: String = "10", val unit: String = "", val often: Often = Often.DAILY,
    val days: Int = 0b0011111, val perWeek: Int = 3, val allowed: Int = 3, val reminder: Int? = null,
)

@Composable
private fun rememberDraft(start: Draft): MutableState<Draft> {
    val saver = Saver<MutableState<Draft>, String>(
        { Json.encodeToString(Draft.serializer(), it.value) }, { mutableStateOf(Json.decodeFromString(Draft.serializer(), it)) },
    )
    return rememberSaveable(saver = saver) { mutableStateOf(start) }
}

private val IDEAS = listOf(
    Draft("Drink water", 3, true, "8", "glasses"), Draft("Walk 20 minutes", 1), Draft("Read", 0, true, "10", "pages"),
    Draft("Stretch", 4), Draft("Pray", 2), Draft("Sleep before 11", 3), Draft("Exercise", 0, often = Often.WEEK), Draft("Call home", 5, often = Often.WEEK, perWeek = 1),
)

private fun draftOf(data: HabitData, id: Long): Draft {
    val habit = data.habits.firstOrNull { it.id == id } ?: return Draft(color = data.active.size % COLOR_NAMES.size)
    val plan = data.planNow(id)
    val base = Draft()
    return Draft(
        habit.name, habit.color, plan.target > 1, if (plan.target > 1) "${plan.target}" else base.target, habit.unit,
        if (plan.perWeek > 0) Often.WEEK else if (plan.days == EVERY_DAY) Often.DAILY else Often.DAYS,
        if (plan.perWeek > 0 || plan.days == EVERY_DAY) base.days else plan.days, plan.perWeek.takeIf { it > 0 } ?: base.perWeek, habit.allowed, habit.reminder,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPage(data: HabitData, id: Long) {
    val app = LocalApp.current
    val start = remember { draftOf(data, id) }
    var draft by rememberDraft(start)
    var tried by rememberSaveable { mutableStateOf(false) }
    val habit = data.habits.firstOrNull { it.id == id }
    FormPage(if (id == 0L) "Add habit" else "Change habit", changed = draft != start) {
        if (id != 0L && habit == null) {
            EmptyText("This habit was deleted.")
            return@FormPage
        }
        TextInput("What do you want to do?", draft.name, Modifier.padding(top = 8.dp), MAX_HABIT_NAME) { draft = draft.copy(name = it) }
        if (id == 0L && draft.name.isBlank()) {
            FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                IDEAS.filter { idea -> data.habits.none { it.name.equals(idea.name, ignoreCase = true) } }.forEach { idea -> Chip(idea.name, false) { draft = idea.copy(allowed = draft.allowed, reminder = draft.reminder) } }
            }
        }
        Section("How often") {
            Segments(Often.entries, draft.often, { it.label }) { draft = draft.copy(often = it) }
            FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                when (draft.often) {
                    Often.DAILY -> Unit
                    Often.DAYS -> DayOfWeek.entries.forEach { day -> Chip(dayName(day), draft.days and dayBit(day) != 0) { draft = draft.copy(days = draft.days xor dayBit(day)) } }
                    Often.WEEK -> (1..6).forEach { times -> Chip("$times", draft.perWeek == times) { draft = draft.copy(perWeek = times) } }
                }
            }
            if (draft.often == Often.WEEK) Hint("Any days you like, from Monday to Sunday. Your streak counts weeks.", Modifier.padding(top = 6.dp))
        }
        Section("What counts as done") {
            Segments(listOf(false, true), draft.counts, { if (it) "A number" else "Just doing it" }) { draft = draft.copy(counts = it) }
            if (draft.counts) {
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                    NumberInput("How many", draft.target, Modifier.weight(1f)) { draft = draft.copy(target = it) }
                    TextInput("Of what, such as pages", draft.unit, Modifier.weight(1.4f), MAX_UNIT) { draft = draft.copy(unit = it) }
                }
            }
        }
        Section("Reminder and streak") {
            TimeRow("Remind me at", draft.reminder?.let { LocalTime.ofSecondOfDay(it * 60L) }) { draft = draft.copy(reminder = it.hour * 60 + it.minute) }
            if (draft.reminder != null) QuietButton("Remove reminder") { draft = draft.copy(reminder = null) }
            val unit = if (draft.often == Often.WEEK) "week" else "planned day"
            PickRow("The streak ends after", (1..MAX_ALLOWED).toList(), draft.allowed, { if (it == 1) "1 missed $unit" else "$it missed ${unit}s in a row" }) { draft = draft.copy(allowed = it) }
        }
        Section("Color") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                COLOR_NAMES.forEachIndexed { index, name ->
                    val on = draft.color == index
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { draft = draft.copy(color = index) }.semantics { contentDescription = name }
                            .then(if (on) Modifier.border(3.dp, colors.ink, CircleShape) else Modifier).padding(7.dp).background(habitColor(index), CircleShape),
                        Alignment.Center,
                    ) { if (on) Icon(AppIcons.Check, null, tint = onHabitColor) }
                }
            }
        }
        val target = draft.target.toIntOrNull() ?: 0
        val problem = when {
            draft.name.isBlank() -> "Type what you want to do."
            draft.often == Often.DAYS && draft.days == 0 -> "Choose at least one day."
            draft.counts && target < 2 -> "Enter a number of 2 or more, or choose Just doing it."
            else -> null
        }
        Problem(problem.takeIf { tried })
        MainButton(if (id == 0L) "Add habit" else "Save habit", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (problem != null) return@MainButton
            val form = HabitForm(
                draft.name, draft.color, if (draft.counts) draft.unit else "", if (draft.counts) target else 1,
                if (draft.often == Often.DAYS) draft.days else EVERY_DAY, if (draft.often == Often.WEEK) draft.perWeek else 0, draft.allowed, draft.reminder,
            )
            app.edit(app::back) { app.container.habits.save(id, form) }
        }
        if (habit != null) {
            Hint("A new plan counts from today. Earlier days stay as they were.", Modifier.padding(top = 10.dp))
            Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(10.dp)) {
                if (!habit.archived) QuietButton("Archive") { app.edit(app::back) { app.container.habits.archive(id) } }
                QuietButton("Delete habit", danger = true) { app.edit(app::home) { app.container.habits.delete(id) } }
            }
        }
    }
}

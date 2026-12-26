package io.github.x4cesu.gawi.data

import androidx.room.withTransaction
import io.github.x4cesu.gawi.domain.Break
import io.github.x4cesu.gawi.domain.EVERY_DAY
import io.github.x4cesu.gawi.domain.History
import io.github.x4cesu.gawi.domain.Mark
import io.github.x4cesu.gawi.domain.Plan
import io.github.x4cesu.gawi.kit.AppException
import io.github.x4cesu.gawi.kit.BackupStore
import io.github.x4cesu.gawi.kit.CheckedData
import io.github.x4cesu.gawi.kit.FileVault
import io.github.x4cesu.gawi.kit.Settings
import io.github.x4cesu.gawi.kit.SettingsRepository
import io.github.x4cesu.gawi.kit.Snapshot
import io.github.x4cesu.gawi.kit.TimeSource
import io.github.x4cesu.gawi.kit.Undo
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val MAX_HABIT_NAME = 40
const val MAX_UNIT = 15
const val MAX_AMOUNT = 9_999
const val COLORS = 6
const val MAX_ALLOWED = 7
private const val MAX_HABITS = 200
private const val MAX_ROWS = 200_000
private const val DAY_START = "day_start"
private val DATES = LocalDate.of(2000, 1, 1)..LocalDate.of(2200, 1, 1)
private val json = Json { encodeDefaults = true }

/** The hour a new day starts, for people who go to bed after midnight. */
val Settings.dayStart: Int get() = extras[DAY_START]?.toIntOrNull()?.coerceIn(0, 4) ?: 0
fun Settings.withDayStart(hour: Int) = with(DAY_START, hour.toString())

@Serializable
data class HabitData(
    val habits: List<HabitRow> = emptyList(), val plans: List<PlanRow> = emptyList(),
    val records: List<RecordRow> = emptyList(), val pauses: List<PauseRow> = emptyList(),
) {
    /** In the user's order. Paused habits are still active. */
    val active get() = habits.filter { !it.archived }
    val archived get() = habits.filter { it.archived }

    fun plansOf(id: Long) = plans.filter { it.habitId == id }.sortedBy { it.since }
    fun openPause(id: Long) = pauses.firstOrNull { it.habitId == id && it.until == null }

    /** Works out the marks of all habits in one go. */
    fun histories(today: LocalDate): Map<Long, History> {
        val plans = plans.groupBy { it.habitId }
        val records = records.groupBy { it.habitId }
        val pauses = pauses.groupBy { it.habitId }
        return habits.associate { habit ->
            habit.id to History(
                LocalDate.parse(habit.created),
                plans.getValue(habit.id).map { Plan(LocalDate.parse(it.since), it.days, it.perWeek, it.target) },
                records[habit.id].orEmpty().associate { LocalDate.parse(it.day) to Mark(it.amount, it.skipped) },
                pauses[habit.id].orEmpty().map { Break(LocalDate.parse(it.since), it.until?.let(LocalDate::parse)) },
                habit.allowed, today,
            )
        }
    }

    /** Leaves out rows that belong to nothing. */
    fun clean(): HabitData {
        val planned = plans.map { it.habitId }.toSet()
        val known = habits.filter { it.id in planned }.map { it.id }.toSet()
        return HabitData(habits.filter { it.id in known }, plans.filter { it.habitId in known }, records.filter { it.habitId in known }, pauses.filter { it.habitId in known })
    }
}

/** What a form knows about a habit. */
data class HabitForm(
    val name: String, val color: Int = 0, val unit: String = "", val target: Int = 1, val days: Int = EVERY_DAY, val perWeek: Int = 0,
    val allowed: Int = 3, val reminder: Int? = null,
)

/** Every change to habits and marks. Each one happens completely or not at all. */
class Habits(private val database: HabitDatabase, override val vault: FileVault, private val time: TimeSource, private val settings: SettingsRepository) : BackupStore {
    private val dao = database.habits()

    val all: Flow<HabitData> = combine(dao.habits(), dao.plans(), dao.records(), dao.pauses()) { habits, plans, records, pauses ->
        HabitData(habits, plans, records, pauses).clean()
    }

    suspend fun read(): HabitData = database.withTransaction { HabitData(dao.readHabits(), dao.readPlans(), dao.readRecords(), dao.readPauses()).clean() }

    fun dayOf(at: Instant, dayStart: Int): LocalDate = at.atZone(time.zone()).toLocalDateTime().minusHours(dayStart.toLong()).toLocalDate()
    suspend fun today(): LocalDate = dayOf(time.now(), settings.current().dayStart)

    /** Undo puts back only the rows this change touched, so later changes to other rows stay. */
    private suspend fun edit(message: String, change: suspend (HabitData) -> Unit): Undo {
        val (before, after) = database.withTransaction {
            val old = read()
            change(old)
            old to read()
        }
        return Undo(message) {
            database.withTransaction {
                takeBack(before.habits, after.habits, dao::deleteHabit) { dao.put(it) }
                takeBack(before.plans, after.plans, dao::deletePlan) { row ->
                    dao.planFrom(row.habitId, row.since)?.takeIf { it.id != row.id }?.let { dao.deletePlan(it.id) }
                    dao.put(row)
                }
                takeBack(before.records, after.records, dao::deleteRecord) { row ->
                    dao.recordOn(row.habitId, row.day)?.takeIf { it.id != row.id }?.let { dao.deleteRecord(it.id) }
                    dao.put(row)
                }
                takeBack(before.pauses, after.pauses, dao::deletePause) { dao.put(it) }
            }
        }
    }

    private suspend fun <T : Row> takeBack(before: List<T>, after: List<T>, delete: suspend (Long) -> Unit, put: suspend (T) -> Unit) {
        val old = before.associateBy { it.id }
        after.filter { it.id !in old }.forEach { delete(it.id) }
        (before - after.toSet()).forEach { put(it) }
    }

    private fun HabitData.habit(id: Long) = habits.firstOrNull { it.id == id } ?: throw AppException("This habit was deleted.")

    /** A changed plan counts from today. Earlier days keep the plan they had. */
    suspend fun save(id: Long, form: HabitForm): Undo = edit(if (id == 0L) "${form.name.trim()} added" else "${form.name.trim()} saved") { old ->
        val name = form.name.trim()
        if (name.isEmpty()) throw AppException("Give this habit a name.")
        if (form.perWeek == 0 && form.days and EVERY_DAY == 0) throw AppException("Choose at least one day.")
        if (id == 0L && old.habits.size >= MAX_HABITS) throw AppException("$MAX_HABITS habits is the most Gawi can keep.")
        val today = today().toString()
        val was = if (id == 0L) null else old.habit(id)
        val row = (was ?: HabitRow(name = name, created = today, place = (old.habits.maxOfOrNull { it.place } ?: 0) + 1))
            .copy(name = name.take(MAX_HABIT_NAME), color = form.color, unit = form.unit.trim().take(MAX_UNIT), allowed = form.allowed, reminder = form.reminder)
        val new = dao.put(row)
        val habitId = if (was == null) new else id
        // The date can move back, by travelling or a later start of the day. Then this plan is still the newest.
        val (later, earlier) = old.plansOf(habitId).partition { it.since > today }
        later.forEach { dao.deletePlan(it.id) }
        val last = earlier.lastOrNull()
        val plan = PlanRow(habitId = habitId, since = today, days = form.days, perWeek = form.perWeek, target = form.target.coerceIn(1, MAX_AMOUNT))
        if (last == null || last.copy(id = 0, since = today) != plan) dao.put(plan.copy(id = dao.planFrom(habitId, today)?.id ?: 0))
    }

    suspend fun mark(id: Long, day: LocalDate, amount: Int, skipped: Boolean = false) = database.withTransaction {
        read().habit(id)
        if (day > today()) throw AppException("This day is still to come.")
        val old = dao.recordOn(id, day.toString())
        val row = RecordRow(old?.id ?: 0, id, day.toString(), amount.coerceIn(0, MAX_AMOUNT), skipped)
        if (row.amount == 0 && !skipped) old?.let { dao.deleteRecord(it.id) } else dao.put(row)
    }

    suspend fun pause(id: Long): Undo = edit("${read().habit(id).name} paused") { old ->
        if (old.openPause(id) == null) dao.put(PauseRow(habitId = id, since = today().toString()))
    }

    /** Today counts again. */
    suspend fun resume(id: Long): Undo = edit("${read().habit(id).name} goes on") { old ->
        val open = old.openPause(id) ?: return@edit
        val last = today().minusDays(1)
        if (last < LocalDate.parse(open.since)) dao.deletePause(open.id) else dao.put(open.copy(until = last.toString()))
    }

    /** An archived habit is also paused, so nothing is missed while it is away. */
    suspend fun archive(id: Long): Undo = edit("${read().habit(id).name} archived") { old ->
        dao.put(old.habit(id).copy(archived = true))
        if (old.openPause(id) == null) dao.put(PauseRow(habitId = id, since = today().toString()))
    }

    suspend fun bringBack(id: Long): Undo = edit("${read().habit(id).name} is back") { old ->
        dao.put(old.habit(id).copy(archived = false))
        resume(id)
    }

    suspend fun delete(id: Long): Undo = edit("${read().habit(id).name} deleted") { old ->
        old.plans.filter { it.habitId == id }.forEach { dao.deletePlan(it.id) }
        old.records.filter { it.habitId == id }.forEach { dao.deleteRecord(it.id) }
        old.pauses.filter { it.habitId == id }.forEach { dao.deletePause(it.id) }
        dao.deleteHabit(id)
    }

    suspend fun moveUp(id: Long) = database.withTransaction {
        val active = read().active
        val index = active.indexOfFirst { it.id == id }
        if (index > 0) {
            val order = active.toMutableList().apply { add(index - 1, removeAt(index)) }
            order.forEachIndexed { place, habit -> dao.put(habit.copy(place = place)) }
        }
    }

    suspend fun deleteAll() = replace(HabitData())

    private suspend fun replace(data: HabitData) = database.withTransaction {
        dao.readHabits().forEach { dao.deleteHabit(it.id) }
        dao.readPlans().forEach { dao.deletePlan(it.id) }
        dao.readRecords().forEach { dao.deleteRecord(it.id) }
        dao.readPauses().forEach { dao.deletePause(it.id) }
        data.habits.forEach { dao.put(it) }
        data.plans.forEach { dao.put(it) }
        data.records.forEach { dao.put(it) }
        data.pauses.forEach { dao.put(it) }
    }

    // Backup

    override val dataVersion = 1

    override suspend fun snapshot() = Snapshot(json.encodeToJsonElement(HabitData.serializer(), read()), emptySet())

    private class Checked(val data: HabitData) : CheckedData {
        override val files = emptySet<String>()
        override val summary = listOf("Habits" to data.habits.size.toString(), "Days marked" to data.records.size.toString())
    }

    override fun check(data: JsonElement, version: Int): CheckedData {
        val saved = json.decodeFromJsonElement(HabitData.serializer(), data)
        listOf(saved.habits, saved.plans, saved.records, saved.pauses).forEach { rows ->
            require(rows.size <= MAX_ROWS && rows.all { it.id > 0 } && rows.distinctBy { it.id }.size == rows.size)
        }
        require(saved.habits.size <= MAX_HABITS && saved.clean() == saved)
        require(saved.habits.all { it.name.isNotBlank() && it.name.length <= MAX_HABIT_NAME && it.unit.length <= MAX_UNIT })
        require(saved.habits.all { it.color in 0 until COLORS && it.allowed in 1..MAX_ALLOWED && (it.reminder ?: 0) in 0 until 24 * 60 })
        require(saved.plans.all { it.target in 1..MAX_AMOUNT && it.perWeek in 0..6 && it.days in 0..EVERY_DAY && (it.perWeek > 0 || it.days > 0) })
        require(saved.records.all { it.amount in 0..MAX_AMOUNT })
        require(saved.plans.distinctBy { it.habitId to it.since }.size == saved.plans.size)
        require(saved.records.distinctBy { it.habitId to it.day }.size == saved.records.size)
        // Written the same way everywhere, because days are compared as text.
        val days = saved.habits.map { it.created } + saved.plans.map { it.since } + saved.records.map { it.day } + saved.pauses.flatMap { listOfNotNull(it.since, it.until) }
        require(days.all { LocalDate.parse(it).let { day -> day in DATES && day.toString() == it } })
        return Checked(saved)
    }

    override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) = replace((data as Checked).data)
}

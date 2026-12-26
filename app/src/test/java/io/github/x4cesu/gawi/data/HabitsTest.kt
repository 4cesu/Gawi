package io.github.x4cesu.gawi.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.x4cesu.gawi.FakeSecrets
import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.kit.AppException
import io.github.x4cesu.gawi.kit.Backups
import io.github.x4cesu.gawi.kit.PlainVault
import io.github.x4cesu.gawi.kit.SettingsRepository
import io.github.x4cesu.gawi.kit.TimeSource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HabitsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = object : TimeSource {
        var place: ZoneId = ZoneId.of("Asia/Manila")
        var date: Instant = at("2026-12-23T08:00")
        override fun now() = date
        override fun zone(): ZoneId = place
    }
    private val database = Room.inMemoryDatabaseBuilder(context, HabitDatabase::class.java).allowMainThreadQueries().build()
    private val settings by lazy { SettingsRepository(PreferenceDataStoreFactory.create { File(folder.root, "s.preferences_pb") }) }
    private val habits by lazy { Habits(database, PlainVault(File(folder.root, "files")), clock, settings) }
    private val reminders by lazy { HabitReminders(habits, settings, clock) }

    @After
    fun close() = database.close()

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Manila")).toInstant()
    private fun day(text: String): LocalDate = LocalDate.parse("2026-12-$text")
    private suspend fun add(form: HabitForm): Long = habits.save(0, form).let { habits.read().habits.maxOf { it.id } }
    private suspend fun history(id: Long) = habits.read().histories(habits.today()).getValue(id)

    private suspend fun refused(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: AppException) {
            return e.message.orEmpty()
        }
        fail("Should be refused")
        return ""
    }

    @Test
    fun `marking a day twice keeps one record, and undoing it removes it`() = runBlocking {
        val id = add(HabitForm("Read", target = 10, unit = "pages"))
        habits.mark(id, day("23"), 4)
        assertEquals(DayState.OPEN, history(id).stateOn(day("23")))
        habits.mark(id, day("23"), 12)
        assertEquals(12, habits.read().records.single().amount)
        habits.mark(id, day("23"), 0)
        assertTrue(habits.read().records.isEmpty())
        assertTrue(refused { habits.mark(id, day("24"), 1) }.contains("still to come"))
        assertTrue(refused { habits.mark(99, day("23"), 1) }.contains("deleted"))
    }

    @Test
    fun `a new plan counts from today, and saving twice a day keeps one plan`() = runBlocking {
        val id = add(HabitForm("Walk"))
        habits.save(id, HabitForm("Walk more"))
        assertEquals("Same plan, nothing new", 1, habits.read().plans.size)
        clock.date = at("2026-12-26T08:00")
        habits.save(id, HabitForm("Walk", days = 0b0100000))
        val undo = habits.save(id, HabitForm("Walk", perWeek = 2))
        assertEquals(listOf("2026-12-23" to 0, "2026-12-26" to 2), habits.read().plansOf(id).map { it.since to it.perWeek })
        assertEquals(DayState.MISSED, history(id).stateOn(day("24")))
        undo.run()
        assertEquals(0, habits.read().plansOf(id).last().perWeek)
        assertTrue(refused { habits.save(id, HabitForm(" ")) }.contains("name"))
        assertTrue(refused { habits.save(id, HabitForm("Walk", days = 0)) }.contains("day"))
    }

    @Test
    fun `when the date moves back, the newest plan still wins`() = runBlocking {
        clock.date = at("2026-12-24T00:30")
        val id = add(HabitForm("Walk"))
        habits.save(id, HabitForm("Walk", perWeek = 2))
        settings.update { it.withDayStart(4) }
        assertEquals(DayState.OPEN, history(id).stateOn(day("23")))
        habits.save(id, HabitForm("Walk", perWeek = 5))
        clock.date = at("2026-12-24T09:00")
        assertEquals(listOf(5), habits.read().plansOf(id).map { it.perWeek })
    }

    @Test
    fun `pause and archive keep the streak`() = runBlocking {
        val id = add(HabitForm("Walk"))
        habits.mark(id, day("23"), 1)
        clock.date = at("2026-12-24T08:00")
        habits.pause(id)
        habits.pause(id)
        assertEquals(1, habits.read().pauses.size)
        clock.date = at("2027-01-10T08:00")
        habits.resume(id)
        assertEquals("2027-01-09", habits.read().pauses.single().until)
        assertEquals(DayState.OPEN, history(id).stateOn(habits.today()))
        assertEquals(1, history(id).progress.streak)
        habits.archive(id)
        assertTrue(habits.read().active.isEmpty())
        habits.bringBack(id)
        assertEquals("Paused and back on the same day leaves nothing", 1, habits.read().pauses.size)
        assertEquals(1, habits.read().active.size)
    }

    @Test
    fun `undo of a deleted habit brings its days back, and other changes stay`() = runBlocking {
        val walk = add(HabitForm("Walk"))
        val read = add(HabitForm("Read"))
        habits.mark(walk, day("23"), 1)
        val before = habits.read()
        val undo = habits.delete(walk)
        assertEquals(listOf("Read"), habits.read().habits.map { it.name })
        assertTrue(habits.read().records.isEmpty())
        habits.mark(read, day("23"), 1)
        undo.run()
        assertEquals(before.habits, habits.read().habits)
        assertEquals(setOf(walk, read), habits.read().records.map { it.habitId }.toSet())
        habits.moveUp(read)
        assertEquals(listOf("Read", "Walk"), habits.read().active.map { it.name })
    }

    @Test
    fun `the day can start later, and another time zone does not move marks`() = runBlocking {
        val id = add(HabitForm("Sleep"))
        settings.update { it.withDayStart(3) }
        clock.date = at("2026-12-25T02:30")
        assertEquals(day("24"), habits.today())
        habits.mark(id, habits.today(), 1)
        clock.date = at("2026-12-25T03:00")
        assertEquals(day("25"), habits.today())
        clock.place = ZoneId.of("America/Los_Angeles")
        assertEquals("2026-12-24", habits.read().records.single().day)
    }

    @Test
    fun `reminders come only for habits that are still open`() = runBlocking {
        val walk = add(HabitForm("Walk", reminder = 18 * 60))
        val gym = add(HabitForm("Gym", days = 0b0000001, reminder = 18 * 60))
        add(HabitForm("Read"))
        assertEquals(at("2026-12-23T18:00"), reminders.nextAfter(clock.now()))
        suspend fun evening(day: String) = at("2026-12-${day}T18:00").let { clock.date = it; reminders.between(it.minusSeconds(60), it) }
        assertEquals(listOf("Walk"), evening("23").map { it.title })
        assertEquals("The new day comes next, for the widget", at("2026-12-24T00:00"), reminders.nextAfter(clock.now()))
        val tags = setOf("habit-$walk", "habit-$gym", "habit-99", "other")
        assertEquals(setOf("habit-$walk"), reminders.stillTrue(tags))
        habits.mark(walk, day("23"), 1)
        assertTrue(reminders.stillTrue(tags).isEmpty())
        assertTrue(evening("23").isEmpty())
        assertEquals("Your streak is 1 day.", evening("24").single().text)
        habits.pause(walk)
        assertTrue(evening("25").isEmpty())
        assertEquals(listOf("Gym"), evening("28").map { it.title })
        // Yesterday's reminder is too old to show.
        assertTrue(at("2026-12-29T07:00").let { clock.date = it; reminders.between(at("2026-12-28T17:00"), it) }.isEmpty())
    }

    @Test
    fun `a reminder after midnight belongs to the evening before`() = runBlocking {
        settings.update { it.withDayStart(3) }
        val id = add(HabitForm("Sleep", reminder = 60))
        assertEquals(at("2026-12-24T01:00"), reminders.nextAfter(clock.now()))
        clock.date = at("2026-12-24T01:00")
        assertEquals(1, reminders.between(clock.now().minusSeconds(60), clock.now()).size)
        habits.mark(id, day("23"), 1)
        assertTrue(reminders.between(clock.now().minusSeconds(60), clock.now()).isEmpty())
    }

    @Test
    fun `without habits nothing is planned`() = runBlocking { assertNull(reminders.nextAfter(clock.now())) }

    @Test
    fun `a backup brings everything back`() = runBlocking {
        val id = add(HabitForm("Read", 2, "pages", 10, reminder = 480))
        add(HabitForm("Gym", perWeek = 3))
        habits.mark(id, day("23"), 4)
        habits.mark(id, day("22"), 0, skipped = true)
        habits.pause(id)
        settings.update { it.copy(started = true).withDayStart(2) }
        val before = habits.read()
        val backups = Backups(context, habits, settings, clock, FakeSecrets())
        val file = backups.fileToShare(null).copyTo(File(folder.root, "saved"))
        habits.deleteAll()
        settings.clear()
        assertEquals(false, backups.pick(Uri.fromFile(file)))
        backups.restore(backups.openPicked(null))
        assertEquals(before, habits.read())
        assertEquals(before, habits.all.first())
        assertEquals(2, settings.current().dayStart)
    }

    @Test
    fun `impossible data is refused`() {
        val habit = """"habits":[{"id":1,"name":"Read","created":"2026-12-01"}]"""
        val good = """$habit,"plans":[{"id":1,"habitId":1,"since":"2026-12-01"}]"""
        fun check(text: String) = habits.check(Json.parseToJsonElement("{$text}"), 1)
        check(good)
        check("")
        listOf(
            habit,
            good.replace("Read", " "),
            good.replace("\"since\"", "\"perWeek\":7,\"since\""),
            good.replace("\"since\"", "\"days\":0,\"since\""),
            good.replace("\"since\"", "\"target\":0,\"since\""),
            good.replace("\"created\"", "\"color\":6,\"created\""),
            good.replace("\"created\"", "\"allowed\":0,\"created\""),
            good.replace("\"created\"", "\"reminder\":1440,\"created\""),
            good.replace("2026-12-01", "1000-12-01"),
            """$good,"records":[{"id":1,"habitId":2,"day":"2026-12-01","amount":1}]""",
            """$good,"records":[{"id":1,"habitId":1,"day":"2026-12-01","amount":1},{"id":2,"habitId":1,"day":"2026-12-01","amount":1}]""",
            """$good,"records":[{"id":1,"habitId":1,"day":"2026-12-01","amount":-1}]""",
        ).forEach { text -> assertThrows(text, IllegalArgumentException::class.java) { check(text) } }
        assertThrows(java.time.DateTimeException::class.java) { check("""$good,"records":[{"id":1,"habitId":1,"day":"2026-02-31","amount":1}]""") }
    }
}

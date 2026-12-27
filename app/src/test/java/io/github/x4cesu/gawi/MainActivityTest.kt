package io.github.x4cesu.gawi

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.platform.app.InstrumentationRegistry
import io.github.x4cesu.gawi.data.HabitForm
import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.kit.Page
import io.github.x4cesu.gawi.ui.dayText
import io.github.x4cesu.gawi.widget.HabitWidget
import io.github.x4cesu.gawi.widget.WidgetUpdater
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val habits get() = rule.activity.container.habits
    protected fun data() = runBlocking { habits.read() }

    protected fun waitFor(text: String) = try {
        rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    } catch (e: ComposeTimeoutException) {
        val shown = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node -> node.config.filter { it.key.name in setOf("Text", "EditableText") }.map { it.value } }
        throw AssertionError("\"$text\" is missing. Shown: $shown", e)
    }

    protected fun tap(text: String) {
        val button = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        rule.waitUntilAtLeastOneExists(button, 10_000)
        rule.onAllNodes(button).onFirst().apply { runCatching { performScrollTo() } }.performClick()
    }

    /** The button in the form, not the title or the tab behind it. */
    protected fun tapLast(text: String) {
        rule.onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollTo().performClick()
        rule.waitForIdle()
    }

    protected fun type(label: String, text: String) {
        val field = hasSetTextAction() and hasText(label, substring = true)
        rule.waitUntilAtLeastOneExists(field, 10_000)
        rule.onAllNodes(field).onFirst().performScrollTo().performTextInput(text)
        rule.waitForIdle()
    }

    protected fun start() {
        tap("Start")
        waitFor("Add one small habit")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w360dp-h700dp")
class PhoneTest : ScreenTest() {
    private val today get() = LocalDate.now()
    private fun state(day: LocalDate) = data().let { it.histories(today).getValue(it.habits.first().id).stateOn(day) }
    private fun tapDay(day: LocalDate) = tap(state(day).word.let { word -> "Walk, ${dayText(day, today)}, $word" })

    @Test
    fun `a notification does not throw away what is being typed`() {
        start()
        tap("Add habit")
        type("What do you want", "Half typed")
        val link = shadowOf(MainActivity.pageIntent(rule.activity, Page("today"))).savedIntent
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, link) }
        waitFor("Save or leave this page first.")
        waitFor("Half typed")
    }

    @Test
    fun `a habit is added, done, missed and seen in the calendar`() {
        start()
        tap("Add habit")
        type("What do you want", "Walk")
        tapLast("Add habit")
        waitFor("0 of 1 done today")
        tapDay(today)
        waitFor("All done for today")
        assertEquals(DayState.DONE, state(today))
        // The last days can be filled in, with one tap for each.
        tapDay(today.minusDays(2))
        waitFor("2 days")
        assertEquals("Not missed, because the habit is new", DayState.FREE, state(today.minusDays(1)))
        tapDay(today.minusDays(1))
        waitFor("3 days")
        tapDay(today)
        waitFor("0 of 1 done today")
        tap("Walk")
        tap("Skip today")
        waitFor("Do not skip today")
        tap("Pause")
        waitFor("Your streak waits for you")
        tap("Go on")
        rule.waitUntil(10_000) { data().pauses.isEmpty() }
        tap("Back")
        tap("Progress")
        waitFor("Best streak")
        tap("Habits")
        waitFor("Every day")
        tap("More")
        waitFor("A new day starts at")
    }

    @Test
    fun `an idea fills in the form, and a wrong form says why`() {
        start()
        tap("Add habit")
        tapLast("Add habit")
        waitFor("Type what you want to do")
        tap("Exercise")
        waitFor("Your streak counts weeks")
        tapLast("Add habit")
        waitFor("0 of 3 this week")
        assertEquals(3, data().plans.single().perWeek)
    }

    @Test
    fun `turning the device keeps one bar and what was typed`() {
        start()
        runBlocking { listOf("Walk", "Read").forEach { habits.save(0, HabitForm(it)) } }
        waitFor("0 of 2 done today")
        repeat(2) {
            turn("w900dp-h400dp-land")
            turn("w360dp-h700dp-port")
        }
        waitFor("0 of 2 done today")
        rule.onAllNodes(hasText("More") and hasClickAction()).assertCountEquals(1)
        tap("Add habit")
        type("What do you want", "Pray")
        turn("w900dp-h400dp-land")
        waitFor("Pray")
        tapLast("Add habit")
        waitFor("0 of 3 done today")
    }

    private fun turn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        rule.activityRule.scenario.onActivity { it.onConfigurationChanged(it.applicationContext.resources.configuration) }
        rule.waitForIdle()
    }

    @Test
    fun `the widget ticks a simple habit once`() {
        start()
        val id = runBlocking { habits.save(0, HabitForm("Walk")); habits.save(0, HabitForm("Read", target = 10)); data().habits.first().id }
        val context = rule.activity
        val views = runBlocking { WidgetUpdater(context, habits).views(5) }.apply(context, FrameLayout(context))
        assertEquals("0 of 2 done", views.findViewById<TextView>(R.id.widget_title).text)
        assertEquals(2, views.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        val tick = Intent(context, HabitWidget::class.java).setAction("io.github.x4cesu.gawi.DONE")
        // A widget that still shows yesterday must not tick today.
        context.sendBroadcast(tick.setData(Uri.parse("habit:${today.minusDays(1)}/$id")))
        repeat(2) { context.sendBroadcast(Intent(tick).setData(Uri.parse("habit:$today/$id"))) }
        rule.waitUntil(10_000) { state(today) == DayState.DONE }
        assertEquals(listOf(today.toString()), data().records.map { it.day })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h700dp")
class TabletTest : ScreenTest() {
    @Test
    fun `every page opens on a tablet`() {
        start()
        runBlocking { listOf("Walk", "Read", "Pray").forEach { habits.save(0, HabitForm(it)) } }
        waitFor("0 of 3 done today")
        tap("Progress")
        tap("Read")
        waitFor("Filled: done")
        tap("Habits")
        tap("Move Pray up")
        rule.waitUntil(10_000) { data().active.map { it.name } == listOf("Walk", "Pray", "Read") }
    }
}

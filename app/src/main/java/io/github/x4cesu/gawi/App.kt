package io.github.x4cesu.gawi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.gawi.data.dayStart
import io.github.x4cesu.gawi.data.withDayStart
import io.github.x4cesu.gawi.kit.*
import io.github.x4cesu.gawi.ui.*
import java.time.LocalTime

val TABS = listOf(
    Tab("today", "Today", AppIcons.Check, "edit", "Add habit"),
    Tab("progress", "Progress", AppIcons.Calendar),
    Tab("habits", "Habits", AppIcons.List, "edit", "Add habit"),
    Tab("more", "More", AppIcons.More),
)

/** Pages a notification or the widget may open. */
val LINKABLE = setOf("today")
/** Pages without a Save button at the bottom. A message there must not cover Back. */
val MESSAGE_BELOW = setOf("habit")
const val SECURE_SCREEN = false
const val BACKUP_NEEDS_PASSWORD = false
const val DELETE_WARNING = "This removes your habits and all their days from this device."

@Composable
fun AppPage(page: Page) {
    val app = LocalApp.current
    val loaded by app.container.data.collectAsStateWithLifecycle()
    val data = loaded ?: return
    val today = rememberToday()
    val histories = remember(data, today) { data.histories(today) }
    when (page.route) {
        "progress" -> ProgressScreen(data, histories)
        "habits" -> HabitsScreen(data)
        "edit" -> EditPage(data, page.id)
        "habit" -> HabitPage(data, histories, page.id)
        else -> TodayScreen(data, histories, today)
    }
}

@Composable
fun MoreExtras() {
    val app = LocalApp.current
    Section("Your day") {
        PickRow("A new day starts at", (0..4).toList(), LocalSettings.current.dayStart, { if (it == 0) "Midnight" else clockText(LocalTime.of(it, 0)) }) { hour ->
            app.set { it.withDayStart(hour) }
        }
        Hint("Choose a later hour if you often finish your day after midnight.")
    }
}

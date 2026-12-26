package io.github.x4cesu.gawi.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.x4cesu.gawi.MainActivity
import io.github.x4cesu.gawi.R
import io.github.x4cesu.gawi.container
import io.github.x4cesu.gawi.data.Habits
import io.github.x4cesu.gawi.domain.DayState
import io.github.x4cesu.gawi.kit.Page
import java.time.LocalDate
import kotlinx.coroutines.launch

private const val DONE = "io.github.x4cesu.gawi.DONE"
private const val ROW_HEIGHT = 48
private const val TITLE_HEIGHT = 52
private const val MAX_ROWS = 6
private const val MIN_WIDTH = 100f

/** Today's habits on the home screen. Simple ones can be ticked without opening the app. */
class HabitWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = run(context) { WidgetUpdater(context, context.container.habits).update() }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val (id, day) = intent.data?.schemeSpecificPart?.let(Page::decode)?.let { it.id to it.route } ?: return
        if (intent.action != DONE) return
        run(context) {
            val habits = context.container.habits
            val today = habits.today()
            // An old widget may still show yesterday, or a habit that was deleted or changed.
            val open = day == today.toString() && habits.read().let { data -> data.active.any { it.id == id } && data.histories(today).getValue(id).stateOn(today) == DayState.OPEN }
            if (open) habits.mark(id, today, 1)
            context.container.refresh()
        }
    }

    private fun run(context: Context, work: suspend () -> Unit) {
        val pending = goAsync()
        context.container.scope.launch {
            try {
                work()
            } finally {
                pending.finish()
            }
        }
    }
}

class WidgetUpdater(private val context: Context, private val habits: Habits) {
    suspend fun update() {
        val manager = AppWidgetManager.getInstance(context) ?: return
        manager.getAppWidgetIds(ComponentName(context, HabitWidget::class.java)).forEach { id ->
            val options = manager.getAppWidgetOptions(id)
            suspend fun fitting(option: String) = views(((options.getInt(option) - TITLE_HEIGHT) / ROW_HEIGHT).coerceIn(1, MAX_ROWS))
            val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android shows the largest one that fits.
                RemoteViews((1..MAX_ROWS).associate { rows -> SizeF(MIN_WIDTH, (TITLE_HEIGHT + rows * ROW_HEIGHT).toFloat()) to views(rows) })
            } else {
                // Android gives the height for a wide screen as the smallest, and for a tall one as the largest.
                RemoteViews(fitting(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT), fitting(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
            }
            manager.updateAppWidget(id, views)
        }
    }

    suspend fun views(rows: Int): RemoteViews {
        val today = habits.today()
        val data = habits.read()
        val histories = data.histories(today)
        val states = data.active.associateWith { histories.getValue(it.id).stateOn(today) }
        val open = states.filterValues { it == DayState.OPEN }.keys
        val done = states.filterValues { it == DayState.DONE }.keys
        return RemoteViews(context.packageName, R.layout.widget_habits).apply {
            setOnClickPendingIntent(R.id.widget_root, MainActivity.pageIntent(context, Page("today")))
            setTextViewText(R.id.widget_title, if (open.isEmpty() && done.isNotEmpty()) "All done today" else "${done.size} of ${open.size + done.size} done")
            removeAllViews(R.id.widget_rows)
            // What is left to do comes first.
            (open + done).take(rows).forEach { habit ->
                val isDone = habit in done
                val plan = histories.getValue(habit.id).planOn(today)
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                row.setTextViewText(R.id.row_name, habit.name)
                row.setImageViewResource(R.id.row_mark, if (isDone) R.drawable.widget_done else R.drawable.widget_open)
                row.setContentDescription(R.id.row_mark, if (isDone) "Done" else if (plan.target == 1) "Mark as done" else "Not done yet")
                if (!isDone && plan.target == 1) row.setOnClickPendingIntent(R.id.row_root, doneIntent(habit.id, today))
                addView(R.id.widget_rows, row)
            }
            setViewVisibility(R.id.widget_empty, if (states.isEmpty()) View.VISIBLE else View.GONE)
        }
    }

    private fun doneIntent(id: Long, day: LocalDate) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HabitWidget::class.java).setAction(DONE).setData(Uri.fromParts("habit", Page(day.toString(), id).encode(), null)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

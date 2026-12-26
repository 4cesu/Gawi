package io.github.x4cesu.gawi

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.x4cesu.gawi.data.HabitReminders
import io.github.x4cesu.gawi.data.Habits
import io.github.x4cesu.gawi.data.HabitDatabase
import io.github.x4cesu.gawi.kit.AppLock
import io.github.x4cesu.gawi.kit.Backups
import io.github.x4cesu.gawi.kit.DeviceTime
import io.github.x4cesu.gawi.kit.KeystoreSecretBox
import io.github.x4cesu.gawi.kit.PlainVault
import io.github.x4cesu.gawi.kit.Reminders
import io.github.x4cesu.gawi.kit.SecretBox
import io.github.x4cesu.gawi.kit.SettingsRepository
import io.github.x4cesu.gawi.update.AndroidApkInstaller
import io.github.x4cesu.gawi.update.UpdateClient
import io.github.x4cesu.gawi.update.Updater
import io.github.x4cesu.gawi.widget.WidgetUpdater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class GawiApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this, secrets()) }

    protected open fun secrets(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        container.scope.launch(Dispatchers.IO) { container.backups.deleteTemporaryFiles() }
    }
}

/** Creates each shared object once. */
class AppContainer(context: Context, secrets: SecretBox) {
    /** For work that must finish even when the screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    val time = DeviceTime
    val settings = SettingsRepository(dataStore)

    /** This app has no files of its own, only the database. */
    val habits = Habits(HabitDatabase.create(context), PlainVault(File(context.filesDir, "files")), time, settings)
    val backups = Backups(context, habits, settings, time, secrets)
    val lock = AppLock()
    val reminders = Reminders(context, HabitReminders(habits, settings, time), settings, time)
    private val widget = WidgetUpdater(context, habits)
    val updater = Updater(
        UpdateClient(BuildConfig.UPDATE_URL, BuildConfig.DEBUG),
        AndroidApkInstaller(context),
        File(context.cacheDir, "updates"),
        BuildConfig.VERSION_NAME,
        dataStore,
        time,
        scope,
    )

    /** Null while loading. Shared, so that opening a page does not flicker. */
    val data by lazy { habits.all.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null) }

    /** Runs when the app opens, after changes, and with every alarm. */
    suspend fun refresh() {
        try {
            if (settings.current().started) reminders.refresh()
            widget.update()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Gawi", "Could not update reminders or the widget", e)
        }
    }

    suspend fun deleteEverything() {
        habits.deleteAll()
        backups.deletePrivateCopies()
        settings.clear()
        reminders.clear()
        widget.update()
    }
}

val Context.container: AppContainer get() = (applicationContext as GawiApplication).container

package io.github.x4cesu.gawi.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import io.github.x4cesu.gawi.domain.EVERY_DAY
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

// The rows are also the shape of the data in a backup. Dates are text such as 2026-12-31.

interface Row { val id: Long }

@Serializable
@Entity(tableName = "habit")
data class HabitRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val name: String, val color: Int = 0, val created: String,
    /** What is counted, such as pages. Empty for a simple yes or no. */
    val unit: String = "", val allowed: Int = 3,
    /** Minutes after midnight. */
    val reminder: Int? = null, val place: Int = 0, val archived: Boolean = false,
) : Row

@Serializable
@Entity(tableName = "plan", indices = [Index("habitId", "since", unique = true)])
data class PlanRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val habitId: Long, val since: String,
    val days: Int = EVERY_DAY, val perWeek: Int = 0, val target: Int = 1,
) : Row

@Serializable
@Entity(tableName = "record", indices = [Index("habitId", "day", unique = true)])
data class RecordRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val habitId: Long, val day: String, val amount: Int = 0, val skipped: Boolean = false,
) : Row

@Serializable
@Entity(tableName = "pause", indices = [Index("habitId")])
data class PauseRow(@PrimaryKey(autoGenerate = true) override val id: Long = 0, val habitId: Long, val since: String, val until: String? = null) : Row

@Dao
interface HabitDao {
    @Query("SELECT * FROM habit ORDER BY place, id") fun habits(): Flow<List<HabitRow>>
    @Query("SELECT * FROM `plan` ORDER BY id") fun plans(): Flow<List<PlanRow>>
    @Query("SELECT * FROM record ORDER BY id") fun records(): Flow<List<RecordRow>>
    @Query("SELECT * FROM pause ORDER BY id") fun pauses(): Flow<List<PauseRow>>

    @Query("SELECT * FROM habit ORDER BY place, id") suspend fun readHabits(): List<HabitRow>
    @Query("SELECT * FROM `plan` ORDER BY id") suspend fun readPlans(): List<PlanRow>
    @Query("SELECT * FROM record ORDER BY id") suspend fun readRecords(): List<RecordRow>
    @Query("SELECT * FROM pause ORDER BY id") suspend fun readPauses(): List<PauseRow>

    @Upsert suspend fun put(row: HabitRow): Long
    @Upsert suspend fun put(row: PlanRow): Long
    @Upsert suspend fun put(row: RecordRow): Long
    @Upsert suspend fun put(row: PauseRow): Long

    @Query("DELETE FROM habit WHERE id = :id") suspend fun deleteHabit(id: Long)
    @Query("DELETE FROM `plan` WHERE id = :id") suspend fun deletePlan(id: Long)
    @Query("DELETE FROM record WHERE id = :id") suspend fun deleteRecord(id: Long)
    @Query("DELETE FROM pause WHERE id = :id") suspend fun deletePause(id: Long)

    @Query("SELECT * FROM record WHERE habitId = :habitId AND day = :day") suspend fun recordOn(habitId: Long, day: String): RecordRow?
    @Query("SELECT * FROM `plan` WHERE habitId = :habitId AND since = :since") suspend fun planFrom(habitId: Long, since: String): PlanRow?
}

@Database([HabitRow::class, PlanRow::class, RecordRow::class, PauseRow::class], version = 1)
abstract class HabitDatabase : RoomDatabase() {
    abstract fun habits(): HabitDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, HabitDatabase::class.java, "habits.db").build()
    }
}

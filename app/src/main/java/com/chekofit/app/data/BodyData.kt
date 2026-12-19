package com.chekofit.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

enum class BodyType(val title: String, val unit: String = "см") {
    WEIGHT("Вес", "кг"), WAIST("Талия"), CHEST("Грудь"), HIPS("Бёдра"),
    ARM("Бицепс"), THIGH("Бедро"), CALF("Икра"), NECK("Шея"),
    SHOULDERS("Плечи"), FOREARM("Предплечье")
}

// Epoch days keep the recorded date stable when changing time zones.
// Values use hundredths of the type's unit to preserve decimal input exactly.
@Entity(tableName = "measurements", indices = [Index("recordedAt", "measurementType", unique = true)])
data class BodyMeasurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordedAt: Long,
    val measurementType: BodyType,
    val value: Int
)

@Dao
interface BodyDao {
    @Query("SELECT * FROM measurements ORDER BY recordedAt DESC, id DESC")
    fun observe(): Flow<List<BodyMeasurement>>

    @Query("SELECT id FROM measurements WHERE recordedAt = :day AND measurementType = :type")
    suspend fun existing(day: Long, type: BodyType): Long?

    @Insert suspend fun insert(row: BodyMeasurement): Long
    @Update suspend fun update(row: BodyMeasurement): Int
    @Query("DELETE FROM measurements WHERE id = :id")
    suspend fun delete(id: Long): Int
}

internal val bodyDates = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(9999, 12, 31).toEpochDay()

class BodyRepository(private val db: FitDatabase) {
    private val dao = db.body()
    val entries = dao.observe()

    suspend fun save(row: BodyMeasurement): Long = db.withTransaction {
        require(row.id >= 0 && row.recordedAt in bodyDates && row.value in 1..99999)
        val existing = dao.existing(row.recordedAt, row.measurementType)
        require(row.id == 0L || existing == null || existing == row.id)
        val target = if (row.id == 0L) existing else row.id
        if (target == null) dao.insert(row) else {
            require(dao.update(row.copy(id = target)) == 1)
            target
        }
    }

    suspend fun delete(id: Long) {
        require(dao.delete(id) == 1)
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE measurements (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            recordedAt INTEGER NOT NULL, measurementType TEXT NOT NULL, value INTEGER NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX index_measurements_recordedAt_measurementType ON measurements(recordedAt, measurementType)")
    }
}

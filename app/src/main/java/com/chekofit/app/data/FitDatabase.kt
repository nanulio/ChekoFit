package com.chekofit.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import org.json.JSONArray

enum class ExerciseType { WEIGHT_REPS, BODYWEIGHT_REPS, DURATION, DISTANCE_DURATION }

class MuscleGroupsConverter {
    @TypeConverter
    fun encode(groups: List<String>): String = JSONArray(groups).toString()

    @TypeConverter
    fun decode(value: String): List<String> {
        val groups = JSONArray(value)
        return List(groups.length()) { groups.getString(it) }
    }
}

@Entity(tableName = "exercises", indices = [Index("name"), Index("primaryMuscleGroup")])
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val primaryMuscleGroup: String,
    val exerciseType: ExerciseType,
    val secondaryMuscleGroups: List<String> = emptyList(),
    val equipment: String? = null,
    val description: String = "",
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
)

@Dao
interface ExerciseDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun seed(entries: List<ExerciseEntity>)

    @Query("SELECT * FROM exercises")
    fun observe(): kotlinx.coroutines.flow.Flow<List<ExerciseEntity>>

    @Query("UPDATE exercises SET isFavorite = NOT isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: Long)

    @Query("UPDATE exercises SET isArchived = :archived WHERE id = :id")
    suspend fun archive(id: Long, archived: Boolean)

    @androidx.room.Update
    suspend fun update(entry: ExerciseEntity)

    @Insert
    suspend fun insert(exercise: ExerciseEntity): Long

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun find(id: Long): ExerciseEntity?

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun count(): Long
}

@Database(entities = [ExerciseEntity::class, WorkoutSession::class, WorkoutExercise::class, WorkoutSet::class, SetDraft::class, TemplateRow::class, TemplateItemRow::class, ProgramRow::class, DayRow::class, BodyMeasurement::class], version = 8, exportSchema = true)
@TypeConverters(MuscleGroupsConverter::class)
abstract class FitDatabase : RoomDatabase() {
    abstract fun body(): BodyDao
    abstract fun programs(): ProgramDao
    abstract fun templates(): TemplateDao
    abstract fun workouts(): WorkoutDao
    abstract fun exercises(): ExerciseDao
}

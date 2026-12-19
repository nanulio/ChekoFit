package com.chekofit.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sessions")
data class WorkoutSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "Тренировка",
    val templateId: Long? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val status: String = "ACTIVE",
    val repeatedFrom: Long? = null,
    val notes: String = ""
)

@Entity(tableName = "moves", indices = [Index("workoutSessionId")],
    foreignKeys = [ForeignKey(entity = WorkoutSession::class, parentColumns = ["id"],
        childColumns = ["workoutSessionId"], onDelete = ForeignKey.CASCADE)])
data class WorkoutExercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutSessionId: Long,
    val exerciseId: Long,
    val position: Int,
    val name: String,
    val exerciseType: ExerciseType,
    val plannedSets: Int? = null,
    val notes: String = ""
)

@Entity(tableName = "workout_sets", indices = [Index("workoutExerciseId")],
    foreignKeys = [ForeignKey(entity = WorkoutExercise::class, parentColumns = ["id"],
        childColumns = ["workoutExerciseId"], onDelete = ForeignKey.CASCADE)])
data class WorkoutSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutExerciseId: Long,
    val position: Int = 0,
    val setType: String = "NORMAL",
    val weight: Int? = null,
    val repetitions: Int? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Int? = null,
    val rpe: Double? = null,
    val rir: Int? = null,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null
)

data class MoveLog(
    @Embedded val move: WorkoutExercise,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId") val sets: List<WorkoutSet>
)

data class SessionLog(
    @Embedded val session: WorkoutSession,
    @Relation(entity = WorkoutExercise::class, parentColumn = "id", entityColumn = "workoutSessionId")
    val exercises: List<MoveLog>
)

@Dao
interface WorkoutDao {
    @Query("UPDATE sessions SET repeatedFrom = NULL WHERE repeatedFrom = :id")
    suspend fun detachRepeats(id: Long)

    @Query("DELETE FROM sessions WHERE id = :id AND status = 'COMPLETED'")
    suspend fun deleteCompleted(id: Long): Int

    @Query("SELECT * FROM set_draft WHERE id = 1")
    suspend fun draft(): SetDraft?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeDraft(value: SetDraft)

    @Query("DELETE FROM set_draft")
    suspend fun discardDraft()

    @Transaction
    @Query("SELECT * FROM sessions WHERE status IN ('ACTIVE','COMPLETED') ORDER BY status, startedAt DESC, id DESC")
    fun observe(): Flow<List<SessionLog>>

    @Query("SELECT id FROM sessions WHERE status = 'ACTIVE' LIMIT 1")
    suspend fun active(): Long?

    @Insert suspend fun insertSession(value: WorkoutSession): Long
    @Insert suspend fun insertMove(value: WorkoutExercise): Long
    @Insert suspend fun insertSet(value: WorkoutSet)
    @Update suspend fun updateSet(value: WorkoutSet)
    @Delete suspend fun deleteSet(value: WorkoutSet)
    @Delete suspend fun deleteMove(value: WorkoutExercise)

    @Query("SELECT * FROM moves WHERE id = :id")
    suspend fun move(id: Long): WorkoutExercise?

    @Query("SELECT * FROM workout_sets WHERE id = :id")
    suspend fun findSet(id: Long): WorkoutSet?

    @Query("SELECT * FROM moves WHERE workoutSessionId = :id ORDER BY position")
    suspend fun moves(id: Long): List<WorkoutExercise>

    @Query("UPDATE moves SET position = :position WHERE id = :id")
    suspend fun reorder(id: Long, position: Int)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM workout_sets WHERE workoutExerciseId = :id")
    suspend fun nextPosition(id: Long): Int

    @Query("UPDATE workout_sets SET position = position - 1 WHERE workoutExerciseId = :id AND position > :removed")
    suspend fun shift(id: Long, removed: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM workout_sets s JOIN moves m ON m.id = s.workoutExerciseId WHERE m.workoutSessionId = :id AND s.isCompleted = 1)")
    suspend fun hasResults(id: Long): Boolean

    @Query("UPDATE sessions SET status = :status, finishedAt = :time WHERE id = :id")
    suspend fun end(id: Long, status: String, time: Long)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE sessions (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL,
            templateId INTEGER, startedAt INTEGER NOT NULL, finishedAt INTEGER,
            status TEXT NOT NULL, notes TEXT NOT NULL)""")
        db.execSQL("""CREATE TABLE moves (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, workoutSessionId INTEGER NOT NULL,
            exerciseId INTEGER NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL,
            exerciseType TEXT NOT NULL, notes TEXT NOT NULL,
            FOREIGN KEY(workoutSessionId) REFERENCES sessions(id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_moves_workoutSessionId ON moves(workoutSessionId)")
        db.execSQL("""CREATE TABLE workout_sets (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, workoutExerciseId INTEGER NOT NULL,
            position INTEGER NOT NULL, setType TEXT NOT NULL, weight INTEGER, repetitions INTEGER,
            durationSeconds INTEGER, distanceMeters INTEGER, rpe REAL, rir INTEGER,
            isCompleted INTEGER NOT NULL, completedAt INTEGER,
            FOREIGN KEY(workoutExerciseId) REFERENCES moves(id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_workout_sets_workoutExerciseId ON workout_sets(workoutExerciseId)")
    }
}

// Raw text preserves partially typed decimal values across process death.
@Entity(tableName = "set_draft", indices = [Index("moveId"), Index("setId")],
    foreignKeys = [
        ForeignKey(entity = WorkoutExercise::class, parentColumns = ["id"],
            childColumns = ["moveId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = WorkoutSet::class, parentColumns = ["id"],
            childColumns = ["setId"], onDelete = ForeignKey.CASCADE)
    ])
data class SetDraft(
    val moveId: Long,
    val setId: Long? = null,
    val kg: String = "",
    val reps: String = "",
    val meters: String = "",
    val minutes: String = "",
    val seconds: String = "",
    val kind: String = "NORMAL",
    val done: Boolean = true,
    @PrimaryKey val id: Int = 1
)

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE set_draft (
            moveId INTEGER NOT NULL, setId INTEGER, kg TEXT NOT NULL, reps TEXT NOT NULL,
            meters TEXT NOT NULL, minutes TEXT NOT NULL, seconds TEXT NOT NULL,
            kind TEXT NOT NULL, done INTEGER NOT NULL, id INTEGER NOT NULL PRIMARY KEY,
            FOREIGN KEY(moveId) REFERENCES moves(id) ON DELETE CASCADE,
            FOREIGN KEY(setId) REFERENCES workout_sets(id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_set_draft_moveId ON set_draft(moveId)")
        db.execSQL("CREATE INDEX index_set_draft_setId ON set_draft(setId)")
    }
}

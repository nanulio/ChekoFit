package com.chekofit.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun acceptsPreviousFormatWithoutPrograms() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java).build()
        try {
            val backup = Backup(db)
            ExerciseRepository(db.exercises()).seed(context.assets)
            val old = backup.export().decodeToString()
                .replace(""""version":3""", """"version":1""")
                .replace(""","programs":[],"program_days":[],"measurements":[]""", "")
            assertFalse(old.contains("program_days"))
            val repo = WorkoutRepository(db)
            repo.addExample(0)
            val bytes = old.toByteArray()
            assertTrue(backup.preview(bytes).contains("Программ: 0"))
            assertTrue(repo.programs.first().isNotEmpty())
            backup.restore(bytes)
            assertTrue(repo.programs.first().isEmpty())
            assertEquals(115L, db.exercises().count())
        } finally { db.close() }
    }

    @Test fun restoreAndRollback() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java).build()
        try {
            val backup = Backup(db)
            val repo = WorkoutRepository(db)
            ExerciseRepository(db.exercises()).seed(context.assets)
            val type = ExerciseType.WEIGHT_REPS
            val id = db.exercises().insert(ExerciseEntity(name = "Жим", primaryMuscleGroup = "Грудь",
                exerciseType = type, isCustom = true, isFavorite = true))
            val plan = repo.savePlan(Plan(name = "Верх", items = listOf(PlanItem(id, "Жим", type))))
            val session = repo.startPlan(plan)
            val move = repo.entries.first().single().exercises.single().move.id
            repo.save(WorkoutSet(workoutExerciseId = move, repetitions = 8, weight = 50000, isCompleted = true))
            val draft = SetDraft(moveId = move, kg = "42,")
            repo.writeDraft(draft)
            val original = repo.entries.first()
            val bytes = backup.export()
            assertTrue(backup.preview(bytes).contains("Шаблонов: 1"))
            repo.cancel(session)
            repo.deletePlan(plan)
            assertTrue(runCatching { backup.restore(bytes.copyOf(bytes.size - 1)) }.isFailure)
            assertTrue(runCatching { backup.preview(bytes.decodeToString().replace("WEIGHT_REPS", "BAD").toByteArray()) }.isFailure)
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER fail_restore BEFORE INSERT ON moves BEGIN SELECT RAISE(ABORT,'abort'); END")
            assertTrue(runCatching { backup.restore(bytes) }.isFailure)
            assertTrue(repo.templates.first().isEmpty())
            assertTrue(repo.entries.first().isEmpty())
            assertTrue(db.exercises().find(id)!!.isFavorite)
            sql.execSQL("DROP TRIGGER fail_restore")
            backup.restore(bytes)
            assertEquals(original, repo.entries.first())
            assertEquals(plan, repo.templates.first().single().id)
            assertEquals(draft, repo.draft())
            assertTrue(db.exercises().find(id)!!.isFavorite)
        } finally { db.close() }
    }
}

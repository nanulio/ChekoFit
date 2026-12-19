package com.chekofit.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val file = "workout-test-${UUID.randomUUID()}.db"

    private fun open() = Room.databaseBuilder(context, FitDatabase::class.java, file)
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8).build()

    private inline fun <T> FitDatabase.use(block: (FitDatabase) -> T): T =
        try { block(this) } finally { close() }

    @After fun cleanup() { context.deleteDatabase(file) }

    @Test fun fullBodyImport() = runBlocking {
        open().use { db ->
            val repo = WorkoutRepository(db)
            ExerciseRepository(db.exercises()).seed(context.assets)
            val id = repo.importFullBody(context.assets)
            assertEquals(id, repo.importFullBody(context.assets))
            val program = repo.programs.first().single()
            val plans = repo.templates.first()
            assertEquals(3, plans.size)
            val days = program.days.map { day -> plans.single { it.id == day.templateId } }
            assertEquals(listOf(15, 17, 16), days.map { it.items.sumOf { line -> line.plannedSets } })
            assertTrue(days.all { it.items.size == 6 && it.items.all { line -> line.guidance!!.contains("\n") } })
            assertEquals(0, days.first().items[4].restSeconds)
            val copy = Backup(db)
            copy.restore(copy.export())
            repo.startDay(id, 0)
            assertTrue(repo.entries.first().single().exercises.last().move.notes.contains("суперсет"))
        }
    }

    @Test fun programsSurviveEditingReopenAndRestore() = runBlocking {
        val saved = open().use { db ->
            ExerciseRepository(db.exercises()).seed(context.assets)
            val repo = WorkoutRepository(db)
            val id = repo.addExample(0)
            val original = repo.programs.first().single()
            assertEquals(id, original.id)
            assertEquals(2, original.days.size)
            val copyId = repo.duplicateProgram(id)
            val edited = original.copy(name = "Неделя", description = "В обратном порядке",
                days = original.days.reversed().mapIndexed { i, day -> day.copy(name = "День ${i + 1}") })
            assertEquals(id, repo.saveProgram(edited))
            val copy = repo.programs.first().single { it.id == copyId }
            assertNotEquals(id, copy.id)
            assertEquals(original.days, copy.days)
            repo.deleteProgram(copyId)
            assertEquals(edited, repo.programs.first().single())
            edited
        }
        open().use { db ->
            val repo = WorkoutRepository(db)
            assertEquals(saved, repo.programs.first().single())
            val target = saved.days.first().templateId
            assertTrue(runCatching { repo.deletePlan(target) }.isFailure)
            val backup = Backup(db)
            val bytes = backup.export()
            repo.deleteProgram(saved.id)
            repo.deletePlan(target)
            assertTrue(repo.programs.first().isEmpty())
            assertTrue(repo.templates.first().none { it.id == target })
            backup.restore(bytes)
            assertEquals(saved, repo.programs.first().single())
            val plan = repo.templates.first().single { it.id == target }
            val session = repo.startDay(saved.id, 0)
            assertTrue(runCatching { repo.startDay(saved.id, 1) }.isFailure)
            val log = repo.entries.first().single()
            assertEquals(session, log.session.id)
            assertEquals(target, log.session.templateId)
            assertTrue(log.exercises.isNotEmpty())
            assertEquals(plan.items.map { it.exerciseId }, log.exercises.map { it.move.exerciseId })
            repo.cancel(session)
            val secondId = repo.addExample(1)
            val second = repo.programs.first().single { it.id == secondId }
            assertEquals(3, second.days.size)
            val templates = repo.templates.first()
            assertTrue(second.days.all { day -> templates.any { it.id == day.templateId && it.items.isNotEmpty() } })
        }
    }

    @Test fun templateSurvivesReopenAndHistoryIsIndependent() = runBlocking {
        val plan = open().use { db ->
            val repo = WorkoutRepository(db)
            val id = db.exercises().insert(ExerciseEntity(name = "Жим", primaryMuscleGroup = "Грудь",
                exerciseType = ExerciseType.WEIGHT_REPS, isCustom = true))
            val item = PlanItem(exerciseId = id, name = "Жим", exerciseType = ExerciseType.WEIGHT_REPS,
                plannedSets = 3, targetRepsMin = 8, targetRepsMax = 12, restSeconds = 90)
            repo.savePlan(Plan(name = "Верх", description = "Понедельник", items = listOf(item)))
            repo.templates.first().single()
        }
        open().use { db ->
            val repo = WorkoutRepository(db)
            assertEquals(plan, repo.templates.first().single())
            repo.startPlan(plan.id)
            val active = repo.entries.first().single()
            assertEquals(plan.id, active.session.templateId)
            assertEquals(plan.name, active.session.name)
            val move = active.exercises.single().move
            assertEquals("Жим", move.name)
            assertTrue(move.notes.isNotBlank())
            assertTrue(runCatching { repo.startPlan(plan.id) }.isFailure)
            repo.save(WorkoutSet(workoutExerciseId = move.id, weight = 42000,
                repetitions = 9, isCompleted = true))
            repo.finish(active.session.id)
            val history = repo.entries.first().single()
            val changed = plan.copy(name = "Вторник", items = listOf(plan.items.single().copy(plannedSets = 5)))
            repo.savePlan(changed)
            assertEquals(changed, repo.templates.first().single())
            assertEquals(history, repo.entries.first().single())
            repo.repeatSession(history.session.id)
            assertTrue(runCatching { repo.repeatSession(history.session.id) }.isFailure)
            val logs = repo.entries.first()
            assertEquals(history, logs.single { it.session.id == history.session.id })
            val copy = logs.single { it.session.status == "ACTIVE" }.exercises.single()
            assertNotEquals(move.id, copy.move.id)
            assertEquals(move.exerciseId, copy.move.exerciseId)
            val set = copy.sets.single()
            assertNotEquals(history.exercises.single().sets.single().id, set.id)
            assertEquals(42000, set.weight)
            assertEquals(9, set.repetitions)
            assertFalse(set.isCompleted)
            assertNull(set.completedAt)
            val repeatId = logs.single { it.session.status == "ACTIVE" }.session.id
            assertTrue(runCatching { repo.deleteHistory(repeatId) }.isFailure)
            repo.deleteHistory(history.session.id)
            val survivor = repo.entries.first().single()
            assertNull(survivor.session.repeatedFrom)
            assertEquals(copy, survivor.exercises.single())
            assertEquals(changed, repo.templates.first().single())
            assertNull(db.workouts().findSet(history.exercises.single().sets.single().id))
            assertTrue(Backup(db).export().isNotEmpty())
        }
    }

    @Test fun historyEditsAreAtomicAndSurviveReopen() = runBlocking {
        open().use { db ->
            val repo = WorkoutRepository(db)
            val exercise = db.exercises().insert(ExerciseEntity(name = "Жим", primaryMuscleGroup = "Грудь",
                exerciseType = ExerciseType.WEIGHT_REPS))
            val id = repo.start()
            repo.add(id, exercise)
            val move = repo.entries.first().single().exercises.single().move.id
            for (reps in listOf(8, 9)) repo.save(WorkoutSet(workoutExerciseId = move, weight = 40000,
                repetitions = reps, isCompleted = true))
            repo.finish(id)
            val original = repo.entries.first().single()
            val sets = original.exercises.single().sets
            val changes = sets.map { it.copy(weight = 45000) }
            val sql = db.openHelper.writableDatabase
            sql.execSQL("""CREATE TRIGGER fail_update BEFORE UPDATE ON workout_sets
                WHEN OLD.id = ${sets.last().id} BEGIN SELECT RAISE(ABORT, 'update fault'); END""")
            val failure = runCatching { repo.editHistory(id, "Новый жим", "Тест", changes) }.exceptionOrNull()
            assertTrue(failure.toString(), failure is android.database.sqlite.SQLiteException)
            assertEquals(original, repo.entries.first().single())
            sql.execSQL("DROP TRIGGER fail_update")
            assertTrue(runCatching { repo.editHistory(id, "Жим", "", sets.map { it.copy(weight = -1) }) }.isFailure)
            assertEquals(original, repo.entries.first().single())
            repo.editHistory(id, "Новый жим", "Тест", changes)
        }
        open().use { db ->
            val saved = WorkoutRepository(db).entries.first().single()
            assertEquals("Новый жим", saved.session.name)
            assertEquals("Тест", saved.session.notes)
            assertEquals(listOf(45000, 45000), saved.exercises.single().sets.map { it.weight })
        }
    }

    @Test fun restoreDraftRollbackAndCommitOnce() = runBlocking {
        val draft = open().use { db ->
            val repo = WorkoutRepository(db)
            val starts = List(8) { async { repo.start() } }.awaitAll()
            val session = starts.distinct().single()
            val exercise = db.exercises().insert(ExerciseEntity(
                name = "Жим", primaryMuscleGroup = "Грудь", exerciseType = ExerciseType.WEIGHT_REPS
            ))
            repo.add(session, exercise)
            val move = repo.entries.first().single().exercises.single().move.id
            SetDraft(moveId = move, kg = "42,", reps = "", kind = "WARMUP", done = false)
                .also { repo.writeDraft(it) }
        }
        open().use { db ->
            val repo = WorkoutRepository(db)
            assertEquals(draft, repo.draft())
            val ready = draft.copy(kg = "42,5", reps = "8", done = true)
            repo.writeDraft(ready)
            val set = WorkoutSet(workoutExerciseId = draft.moveId, weight = 42500,
                repetitions = 8, isCompleted = true, setType = "WARMUP")
            val sql = db.openHelper.writableDatabase
            sql.execSQL("""CREATE TRIGGER fail_clear BEFORE DELETE ON set_draft
                BEGIN SELECT RAISE(ABORT, 'draft fault'); END""")
            val failure = runCatching { repo.commitDraft(set) }.exceptionOrNull()
            assertTrue(failure.toString(), failure is android.database.sqlite.SQLiteException)
            assertEquals(ready, repo.draft())
            assertTrue(repo.entries.first().single().exercises.single().sets.isEmpty())
            sql.execSQL("DROP TRIGGER fail_clear")
            val commits = List(2) { async { runCatching { repo.commitDraft(set) } } }.awaitAll()
            assertEquals(1, commits.count { it.isSuccess })
            assertNull(repo.draft())
        }
        open().use { db ->
            val repo = WorkoutRepository(db)
            assertNull(repo.draft())
            val active = repo.entries.first().single()
            val saved = active.exercises.single().sets.single()
            assertEquals(42500, saved.weight)
            repo.writeDraft(draft.copy(setId = saved.id))
            repo.discardDraft()
            assertNull(repo.draft())
            assertEquals(saved, repo.entries.first().single().exercises.single().sets.single())
            repo.writeDraft(draft)
            repo.cancel(active.session.id)
            assertNull(repo.draft())
        }
    }

    @Test fun migrateCatalogThenRecordWorkout() = runBlocking {
        // Build the old database from the shipped schema. Opening via Room validates the migration.
        val json = instrumentation.context.assets.open("com.chekofit.app.data.FitDatabase/1.json")
            .bufferedReader().use { it.readText() }
        val schema = org.json.JSONObject(json).getJSONObject("database")
        val table = schema.getJSONArray("entities").getJSONObject(0)
        context.openOrCreateDatabase(file, 0, null).use {
            fun sql(statement: String) = statement.replace("\${TABLE_NAME}", table.getString("tableName"))
            it.execSQL(sql(table.getString("createSql")))
            val indices = table.getJSONArray("indices")
            for (i in 0 until indices.length()) it.execSQL(sql(indices.getJSONObject(i).getString("createSql")))
            it.version = schema.getInt("version")
            it.execSQL("""
                INSERT INTO exercises
                (id, name, primaryMuscleGroup, exerciseType, secondaryMuscleGroups,
                 description, isCustom, isFavorite, isArchived)
                VALUES (7, 'Жим', 'Грудь', 'WEIGHT_REPS', '[]', '', 1, 1, 0)
            """)
        }
        val session = open().use { db ->
            val original = requireNotNull(db.exercises().find(7))
            assertTrue(original.isCustom && original.isFavorite)
            val second = db.exercises().insert(original.copy(id = 0, name = "Тяга"))
            val repo = WorkoutRepository(db)
            val id = repo.start()
            assertEquals(id, repo.start())
            repo.add(id, original.id)
            repo.add(id, second)
            val moves = repo.entries.first().single().exercises
            val press = moves.first().move.id
            repo.move(moves.last().move.id, -1)
            repo.save(WorkoutSet(workoutExerciseId = press, weight = 42500, repetitions = 10))
            val reordered = repo.entries.first().single().exercises
            assertEquals(listOf("Тяга", "Жим"), reordered.map { it.move.name })
            val planned = reordered.last().sets.single()
            assertFalse(planned.isCompleted)
            repo.save(planned.copy(repetitions = 8, isCompleted = true))
            db.exercises().update(original.copy(name = "Другая запись",
                exerciseType = ExerciseType.DURATION, isArchived = true))
            id
        }
        open().use { db ->
            val repo = WorkoutRepository(db)
            assertEquals(session, repo.start())
            val active = repo.entries.first().single()
            assertEquals("ACTIVE", active.session.status)
            val press = active.exercises.last()
            assertEquals("Жим", press.move.name)
            assertEquals(ExerciseType.WEIGHT_REPS, press.move.exerciseType)
            val done = press.sets.single()
            assertEquals(42500, done.weight)
            assertEquals(8, done.repetitions)
            assertTrue(done.isCompleted)
            assertNotNull(done.completedAt)
            repo.finish(session)
            assertTrue(runCatching { repo.delete(done.id) }.exceptionOrNull() is IllegalArgumentException)
        }
        open().use { db ->
            val saved = WorkoutRepository(db).entries.first().single()
            assertEquals("COMPLETED", saved.session.status)
            assertNotNull(saved.session.finishedAt)
            assertTrue(saved.exercises.last().sets.single().isCompleted)
        }
    }

    @Test fun deleteSetsRemoveMoveAndCancel() = runBlocking {
        open().use { db ->
            val repo = WorkoutRepository(db)
            val exercise = db.exercises().insert(ExerciseEntity(
                name = "Планка", primaryMuscleGroup = "Пресс", exerciseType = ExerciseType.DURATION
            ))
            val id = repo.start()
            repo.add(id, exercise)
            val move = repo.entries.first().single().exercises.single().move.id
            assertTrue(runCatching { repo.finish(id) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching {
                repo.save(WorkoutSet(workoutExerciseId = move, repetitions = 8))
            }.exceptionOrNull() is IllegalArgumentException)
            repo.save(WorkoutSet(workoutExerciseId = move, durationSeconds = 45))
            repo.save(WorkoutSet(workoutExerciseId = move, durationSeconds = 60))
            val sets = repo.entries.first().single().exercises.single().sets
            assertEquals(listOf(45, 60), sets.map { it.durationSeconds })
            repo.writeDraft(SetDraft(moveId = move, setId = sets.first().id, seconds = "25"))
            repo.delete(sets.first().id)
            assertNull(repo.draft())
            assertEquals(60, repo.entries.first().single().exercises.single().sets.single().durationSeconds)
            repo.writeDraft(SetDraft(moveId = move, seconds = "30"))
            repo.remove(move)
            assertNull(repo.draft())
            assertTrue(repo.entries.first().single().exercises.isEmpty())
            repo.cancel(id)
            assertTrue(repo.entries.first().isEmpty())
            assertTrue(repo.start() != id)
        }
    }
}

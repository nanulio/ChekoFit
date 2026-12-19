package com.chekofit.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class WorkoutRepository(private val db: FitDatabase) {
    private val dao = db.workouts()
    private val plans = db.templates()
    val templates: Flow<List<Plan>> = plans.observe().map { rows ->
        rows.map { it.snapshot() }
    }.flowOn(Dispatchers.Default)

    suspend fun savePlan(plan: Plan): Long = db.withTransaction {
        require(plan.name.isNotBlank() && plan.items.isNotEmpty())
        plan.items.forEach { item ->
            require(item.name.isNotBlank() && item.plannedSets in 1..99)
            require(item.targetRepsMin == null || item.targetRepsMin in 1..999)
            require(item.targetRepsMax == null || item.targetRepsMax in 1..999)
            require(item.targetRepsMin == null || item.targetRepsMax == null || item.targetRepsMin <= item.targetRepsMax)
            require(item.restSeconds == null || item.restSeconds in 0..3600)
        }
        val now = System.currentTimeMillis()
        val id = if (plan.id == 0L) {
            plans.insertHeader(TemplateRow(name = plan.name.trim(), description = plan.description,
                createdAt = now, updatedAt = now))
        } else {
            val previous = requireNotNull(plans.find(plan.id)).header
            plans.updateHeader(previous.copy(name = plan.name.trim(), description = plan.description, updatedAt = now))
            plans.clearItems(plan.id)
            plan.id
        }
        plans.insertRows(plan.items.mapIndexed { position, item -> TemplateItemRow(id, position, item) })
        id
    }

    private val programsDao = db.programs()
    val programs: Flow<List<Program>> = programsDao.observe().map { rows ->
        rows.map { it.snapshot() }
    }.flowOn(Dispatchers.Default)

    suspend fun saveProgram(value: Program): Long = db.withTransaction {
        require(value.name.isNotBlank() && value.days.isNotEmpty())
        require(value.days.all { it.name.isNotBlank() })
        value.days.map { it.templateId }.distinct().forEach { requireNotNull(plans.find(it)) }
        val header = ProgramRow(value.id, value.name.trim(), value.description.trim())
        val id = if (value.id == 0L) programsDao.insert(header) else {
            require(programsDao.update(header) == 1)
            programsDao.clearDays(value.id)
            value.id
        }
        programsDao.insertDays(value.days.mapIndexed { i, day -> DayRow(id, i, day.copy(name = day.name.trim())) })
        id
    }

    suspend fun duplicateProgram(id: Long): Long = db.withTransaction {
        val source = requireNotNull(programsDao.find(id)).snapshot()
        saveProgram(source.copy(id = 0L, name = source.name + " (копия)"))
    }

    suspend fun deleteProgram(id: Long) = db.withTransaction {
        require(programsDao.delete(id) == 1)
    }

    suspend fun startDay(id: Long, position: Int): Long = db.withTransaction {
        val program = requireNotNull(programsDao.find(id)).snapshot()
        val day = requireNotNull(program.days.getOrNull(position))
        startPlan(day.templateId)
    }

    suspend fun importFullBody(assets: android.content.res.AssetManager): Long = db.withTransaction {
        val doc = assets.open("full_body.json").bufferedReader().use { org.json.JSONObject(it.readText()) }
        val rules = doc.getString("rules")
        programsDao.imported(rules)?.let { return@withTransaction it }
        val days = doc.getJSONArray("days")
        val schedule = List(days.length()) { i ->
            val day = days.getJSONObject(i)
            val entries = day.getJSONArray("items")
            val items = List(entries.length()) { j ->
                val line = entries.getJSONObject(j)
                val source = requireNotNull(db.exercises().find(line.getLong("id")))
                PlanItem(source.id, line.getString("name"), source.exerciseType,
                    line.getInt("sets"), line.getInt("min"), line.getInt("max"), line.getInt("rest"),
                    line.getString("note") + "\n" + line.getString("technique"))
            }
            val name = day.getString("day")
            val id = savePlan(Plan(name = "Full Body · " + name, items = items))
            ProgramDay(name, id)
        }
        saveProgram(Program(name = "Full Body · 3+1", description = rules, days = schedule))
    }

    suspend fun addExample(index: Int): Long = db.withTransaction {
        // Stable built-in IDs from exercises.tsv; templates remain editable.
        suspend fun day(title: String, vararg exercises: Long): ProgramDay {
            val items = exercises.map { id ->
                val source = requireNotNull(db.exercises().find(id))
                PlanItem(id, source.name, source.exerciseType, plannedSets = 3,
                    targetRepsMin = 8, targetRepsMax = 12, restSeconds = 90)
            }
            return ProgramDay(title, savePlan(Plan(name = title, items = items)))
        }
        val example = when (index) {
            0 -> Program(name = "Верх / низ", days = listOf(
                day("Верх тела", -1, -13, -33, -16, -48, -54),
                day("Низ тела", -87, -94, -89, -96, -100)))
            1 -> Program(name = "Всё тело × 3", days = listOf(
                day("Всё тело · А", -87, -3, -13, -97, -36),
                day("Всё тело · Б", -94, -35, -16, -89, -64),
                day("Всё тело · В", -85, -7, -22, -96, -48)))
            else -> throw IllegalArgumentException("Unknown example")
        }
        saveProgram(example)
    }

    suspend fun deletePlan(id: Long) = db.withTransaction {
        require(!programsDao.uses(id))
        plans.delete(id)
    }

    suspend fun startPlan(id: Long): Long = db.withTransaction {
        require(dao.active() == null)
        val plan = requireNotNull(plans.find(id)).snapshot()
        val session = dao.insertSession(WorkoutSession(name = plan.name, templateId = id, notes = plan.description))
        plan.items.forEachIndexed { position, item ->
            dao.insertMove(WorkoutExercise(workoutSessionId = session, exerciseId = item.exerciseId,
                position = position, name = item.name, exerciseType = item.exerciseType, plannedSets = item.plannedSets, notes = item.targets()))
        }
        session
    }

    suspend fun repeatSession(id: Long): Long = db.withTransaction {
        require(dao.active() == null)
        val source = requireNotNull(plans.history(id))
        val session = dao.insertSession(WorkoutSession(name = source.session.name,
            templateId = source.session.templateId, repeatedFrom = id))
        source.exercises.sortedBy { it.move.position }.forEach { entry ->
            val move = dao.insertMove(entry.move.copy(id = 0, workoutSessionId = session))
            entry.sets.sortedBy { it.position }.forEach { set ->
                dao.insertSet(set.copy(id = 0, workoutExerciseId = move, isCompleted = false, completedAt = null))
            }
        }
        session
    }

    suspend fun deleteHistory(id: Long) = db.withTransaction {
        dao.detachRepeats(id)
        require(dao.deleteCompleted(id) == 1)
    }

    suspend fun editHistory(id: Long, name: String, notes: String, sets: List<WorkoutSet>) = db.withTransaction {
        require(name.isNotBlank() && sets.any { it.isCompleted })
        val source = requireNotNull(plans.history(id))
        val values = sets.associateBy { it.id }
        require(values.size == sets.size && sets.size == source.exercises.sumOf { it.sets.size })
        source.exercises.forEach { entry ->
            entry.sets.forEach { old ->
                val changed = requireNotNull(values[old.id])
                require(changed.workoutExerciseId == entry.move.id && changed.position == old.position)
                changed.validate(entry.move.exerciseType)
                dao.updateSet(changed.copy(completedAt = if (changed.isCompleted)
                    old.completedAt ?: source.session.finishedAt ?: source.session.startedAt else null))
            }
        }
        plans.updateSession(source.session.copy(name = name.trim(), notes = notes))
    }

    val entries: Flow<List<SessionLog>> = dao.observe().map { sessions ->
        sessions.map { session ->
            session.copy(exercises = session.exercises.sortedBy { it.move.position }.map { item ->
                item.copy(sets = item.sets.sortedBy { it.position })
            })
        }
    }.flowOn(Dispatchers.Default)

    suspend fun start(): Long = db.withTransaction {
        dao.active() ?: dao.insertSession(WorkoutSession())
    }

    suspend fun add(sessionId: Long, exerciseId: Long) = db.withTransaction {
        require(dao.active() == sessionId)
        val source = requireNotNull(db.exercises().find(exerciseId))
        require(!source.isArchived)
        dao.insertMove(WorkoutExercise(
            workoutSessionId = sessionId, exerciseId = exerciseId, position = dao.moves(sessionId).size,
            name = source.name, exerciseType = source.exerciseType
        ))
    }

    private suspend fun activeMove(id: Long): WorkoutExercise {
        val value = requireNotNull(dao.move(id))
        require(dao.active() == value.workoutSessionId)
        return value
    }

    suspend fun move(moveId: Long, delta: Int) = db.withTransaction {
        require(delta == -1 || delta == 1)
        val current = activeMove(moveId)
        val other = dao.moves(current.workoutSessionId).getOrNull(current.position + delta)
        if (other != null) {
            dao.reorder(other.id, current.position)
            dao.reorder(current.id, other.position)
        }
    }

    suspend fun remove(moveId: Long) = db.withTransaction {
        val current = activeMove(moveId)
        dao.deleteMove(current)
        dao.moves(current.workoutSessionId).forEachIndexed { index, value ->
            if (value.position != index) dao.reorder(value.id, index)
        }
    }

    suspend fun draft(): SetDraft? = dao.draft()

    suspend fun writeDraft(value: SetDraft) = db.withTransaction {
        require(value.id == 1)
        activeMove(value.moveId)
        value.setId?.let { require(dao.findSet(it)?.workoutExerciseId == value.moveId) }
        dao.writeDraft(value)
    }

    suspend fun discardDraft() = dao.discardDraft()

    suspend fun commitDraft(value: WorkoutSet) = db.withTransaction {
        val pending = requireNotNull(dao.draft())
        require(pending.moveId == value.workoutExerciseId && (pending.setId ?: 0L) == value.id)
        saveRow(value)
        dao.discardDraft()
    }

    suspend fun save(value: WorkoutSet) = db.withTransaction { saveRow(value) }

    private suspend fun saveRow(value: WorkoutSet) {
        val parent = activeMove(value.workoutExerciseId)
        value.validate(parent.exerciseType)
        val previous = if (value.id == 0L) null else requireNotNull(dao.findSet(value.id))
        require(previous == null || previous.workoutExerciseId == parent.id)
        val row = value.copy(
            position = previous?.position ?: dao.nextPosition(parent.id),
            completedAt = if (value.isCompleted) previous?.completedAt ?: System.currentTimeMillis() else null
        )
        if (previous == null) dao.insertSet(row) else dao.updateSet(row)
    }

    suspend fun delete(setId: Long) = db.withTransaction {
        val row = requireNotNull(dao.findSet(setId))
        activeMove(row.workoutExerciseId)
        dao.deleteSet(row)
        dao.shift(row.workoutExerciseId, row.position)
    }

    suspend fun finish(sessionId: Long) = db.withTransaction {
        require(dao.active() == sessionId && dao.hasResults(sessionId))
        dao.discardDraft()
        dao.end(sessionId, "COMPLETED", System.currentTimeMillis())
    }

    suspend fun cancel(sessionId: Long) = db.withTransaction {
        require(dao.active() == sessionId)
        dao.discardDraft()
        dao.end(sessionId, "CANCELLED", System.currentTimeMillis())
    }

    private fun WorkoutSet.validate(type: ExerciseType) {
        require(setType in listOf("NORMAL", "WARMUP", "FAILURE", "DROPSET"))
        require(rpe == null || rpe in 0.0..10.0)
        require(rir == null || rir >= 0)
        val timed = type == ExerciseType.DURATION || type == ExerciseType.DISTANCE_DURATION
        require(if (type == ExerciseType.WEIGHT_REPS) weight != null && weight >= 0 else weight == null)
        require(if (timed) repetitions == null else repetitions != null && repetitions > 0)
        require(if (timed) durationSeconds != null && durationSeconds > 0 else durationSeconds == null)
        require(if (type == ExerciseType.DISTANCE_DURATION) distanceMeters != null && distanceMeters > 0 else distanceMeters == null)
    }
}

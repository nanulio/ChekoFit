package com.chekofit.app

import com.chekofit.app.data.*
import org.junit.Assert.*
import org.junit.Test

class StrengthTest {
    @Test fun estimateBounds() {
        assertEquals(80.0, estimatedMax(80000, 1)!!, .00001)
        assertEquals(100.0, estimatedMax(75000, 10)!!, .00001)
        assertEquals(49.583333, estimatedMax(42500, 5)!!, .00001)
        assertNull(estimatedMax(90000, 11))
        assertNull(estimatedMax(90000, 0))
        assertNull(estimatedMax(0, 5))
    }

    @Test fun recordsAreOrderedAndRebuiltFromHistory() {
        fun entry(id: Long, grams: Int, reps: Int): SessionLog {
            val move = WorkoutExercise(id, id, 5, 0, "Жим", ExerciseType.WEIGHT_REPS)
            val work = WorkoutSet(workoutExerciseId = id, weight = grams, repetitions = reps, isCompleted = true)
            return SessionLog(WorkoutSession(id = id, startedAt = id, finishedAt = id + 1, status = "COMPLETED"),
                listOf(MoveLog(move, listOf(work, work.copy(weight = 150000, setType = "WARMUP"),
                    work.copy(weight = 120000, isCompleted = false))), MoveLog(move.copy(exerciseId = 6), listOf(work))))
        }
        val a = entry(1, 50000, 10)
        val b = entry(2, 60000, 2)
        val c = entry(3, 60000, 12)
        val rows = strengthHistory(listOf(c, a, b, a.copy(session = WorkoutSession())), 5)
        assertEquals(3, rows.size)
        assertEquals(500.0, rows.first().volume, .001)
        assertEquals(StrengthMetric.entries.toSet(), rows.first().records)
        assertEquals(setOf(StrengthMetric.LOAD), rows[1].records)
        assertEquals(setOf(StrengthMetric.VOLUME), rows.last().records)
        assertNull(rows.last().best)
        assertEquals(StrengthMetric.entries.toSet(), strengthHistory(listOf(b), 5).single().records)
    }
}

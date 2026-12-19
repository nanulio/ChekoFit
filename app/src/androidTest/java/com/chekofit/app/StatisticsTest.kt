package com.chekofit.app

import com.chekofit.app.data.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class StatisticsTest {
    private val today = LocalDate.of(2026, 1, 3)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun session(start: Long, status: String = "COMPLETED", end: Long? = start + 60000) =
        SessionLog(WorkoutSession(id = start, startedAt = start, finishedAt = end, status = status), emptyList())

    @Test fun includesOnlyLocalStartDatesWithinWindow() {
        for (days in listOf(7, 30, 90)) {
            val first = today.minusDays(days - 1L)
            val boundary = first.atStartOfDay(zone).toInstant().toEpochMilli()
            val stats = statistics(listOf(
                session(boundary), session(midnight), session(boundary - 1),
                session(midnight + 80000), session(midnight + 86400000),
                session(midnight + 1, "CANCELLED"), session(midnight + 2, "ACTIVE"),
                session(midnight + 3, end = null)
            ), today, days, zone)
            assertEquals(listOf(midnight + 80000, midnight, boundary), stats.logs.map { it.session.startedAt })
            assertEquals(mapOf(first to 1, today to 2), stats.byDay)
            assertEquals(2, stats.activeDays)
            assertEquals(180000L, stats.durationMillis)
            assertEquals(21.0 / days, stats.perWeek, 1e-8)
        }
    }

    @Test fun weightsOnlyCompletedLiftsAndRecalculatesAfterEditsAndDeletion() {
        val lift = WorkoutExercise(1, midnight, 1, 0, "Жим", ExerciseType.WEIGHT_REPS)
        val done = WorkoutSet(workoutExerciseId = 1, weight = 42500, repetitions = 9, isCompleted = true)
        val first = session(midnight).copy(exercises = listOf(
            MoveLog(lift, listOf(done, done.copy(isCompleted = false))),
            MoveLog(lift.copy(id = 2, exerciseType = ExerciseType.DURATION),
                listOf(WorkoutSet(workoutExerciseId = 2, durationSeconds = 45, isCompleted = true)))
        ))
        val stats = statistics(listOf(first), today, 0, zone)
        assertEquals(382500L, stats.volumeGrams)
        assertEquals(2, stats.sets)
        assertEquals(1.0, stats.perWeek, 1e-8)
        val edited = first.copy(exercises = listOf(MoveLog(lift, listOf(done.copy(repetitions = 6)))))
        assertEquals(255000L, statistics(listOf(edited), today, 0, zone).volumeGrams)
        val empty = statistics(emptyList(), today, 0, zone)
        assertEquals(0L, empty.volumeGrams)
        assertEquals(0.0, empty.perWeek, 1e-8)
        assertTrue(empty.byDay.isEmpty())
    }

    @Test fun allTimeCountsInactiveWeeksAndClampsNegativeDurations() {
        val start = today.minusDays(27).atStartOfDay(zone).toInstant().toEpochMilli()
        val stats = statistics(listOf(session(start), session(midnight, end = midnight - 1000),
            session(midnight + 86400000)), today, 0, zone)
        assertEquals(0.5, stats.perWeek, 1e-8)
        assertEquals(60000L, stats.durationMillis)
    }
}

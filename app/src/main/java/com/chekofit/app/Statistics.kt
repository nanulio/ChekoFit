package com.chekofit.app

import com.chekofit.app.data.ExerciseType
import com.chekofit.app.data.SessionLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class TrainingStats(
    val logs: List<SessionLog>,
    val volumeGrams: Long,
    val durationMillis: Long,
    val activeDays: Int,
    val sets: Int,
    val perWeek: Double,
    val byDay: Map<LocalDate, Int>,
    val start: LocalDate
)

fun SessionLog.day(zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(session.startedAt).atZone(zone).toLocalDate()

fun SessionLog.durationMillis(): Long =
    ((session.finishedAt ?: session.startedAt) - session.startedAt).coerceAtLeast(0)

fun statistics(sessions: List<SessionLog>, today: LocalDate, days: Int, zone: ZoneId): TrainingStats {
    require(days >= 0)
    val from = if (days == 0) LocalDate.MIN else today.minusDays(days - 1L)
    val logs = sessions.filter {
        it.session.status == "COMPLETED" && it.session.finishedAt != null && it.day(zone) in from..today
    }.sortedWith(compareByDescending<SessionLog> { it.session.startedAt }.thenByDescending { it.session.id })
    val byDay = logs.groupingBy { it.day(zone) }.eachCount()
    val start = if (days == 0) logs.lastOrNull()?.day(zone) ?: today else from
    val span = if (days == 0) (ChronoUnit.DAYS.between(start, today) + 1).coerceAtLeast(7) else days.toLong()
    var sets = 0
    var volume = 0L
    for (log in logs) for (exercise in log.exercises) for (set in exercise.sets) {
        if (!set.isCompleted) continue
        sets++
        if (exercise.move.exerciseType == ExerciseType.WEIGHT_REPS) {
            volume += (set.weight ?: 0).toLong() * (set.repetitions ?: 0)
        }
    }
    return TrainingStats(logs, volume, logs.sumOf { it.durationMillis() }, byDay.size, sets,
        logs.size * 7.0 / span, byDay, start)
}

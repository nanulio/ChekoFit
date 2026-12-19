package com.chekofit.app

import com.chekofit.app.data.ExerciseType
import com.chekofit.app.data.SessionLog
import com.chekofit.app.data.WorkoutSet

enum class StrengthMetric(val title: String) {
    LOAD("Вес"), VOLUME("Объём"), MAX("Расчётный 1ПМ")
}

// Epley for 2–10 reps. A single is already a measured lift.
fun estimatedMax(grams: Int, reps: Int): Double? = when {
    grams <= 0 || reps !in 1..10 -> null
    reps == 1 -> grams / 1000.0
    else -> grams.toLong() * (30 + reps) / 30000.0
}

data class LiftPoint(
    val log: SessionLog, val heavy: WorkoutSet, val best: WorkoutSet?,
    val volume: Double, val records: Set<StrengthMetric>
) {
    fun value(metric: StrengthMetric): Double? = when (metric) {
        StrengthMetric.LOAD -> heavy.weight!! / 1000.0
        StrengthMetric.VOLUME -> volume
        StrengthMetric.MAX -> best?.let { estimatedMax(it.weight!!, it.repetitions!!) }
    }

    fun detail(metric: StrengthMetric) = when (metric) {
        StrengthMetric.LOAD -> heavy.summary()
        StrengthMetric.MAX -> best?.summary().orEmpty()
        StrengthMetric.VOLUME -> "За тренировку"
    }
}

fun strengthHistory(logs: List<SessionLog>, exerciseId: Long): List<LiftPoint> {
    val highs = mutableMapOf<StrengthMetric, Double>()
    val sorted = logs.filter { it.session.status == "COMPLETED" && it.session.finishedAt != null }
        .sortedWith(compareBy<SessionLog> { it.session.startedAt }.thenBy { it.session.id })
    return sorted.mapNotNull { log ->
        val sets = log.exercises.filter {
            it.move.exerciseId == exerciseId && it.move.exerciseType == ExerciseType.WEIGHT_REPS
        }.flatMap { it.sets }.filter {
            it.isCompleted && it.setType != "WARMUP" && (it.weight ?: 0) > 0 && (it.repetitions ?: 0) > 0
        }
        val heavy = sets.maxWithOrNull(compareBy<WorkoutSet> { it.weight }.thenBy { it.repetitions })
            ?: return@mapNotNull null
        val best = sets.filter { it.repetitions!! <= 10 }
            .maxByOrNull { estimatedMax(it.weight!!, it.repetitions!!)!! }
        val volume = sets.sumOf { it.weight!!.toLong() * it.repetitions!! } / 1000.0
        val point = LiftPoint(log, heavy, best, volume, emptySet())
        val records = StrengthMetric.entries.filter { metric ->
            val value = point.value(metric) ?: return@filter false
            if (value <= highs.getOrDefault(metric, 0.0)) return@filter false
            highs[metric] = value
            true
        }
        point.copy(records = records.toSet())
    }
}

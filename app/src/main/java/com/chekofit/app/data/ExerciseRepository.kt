package com.chekofit.app.data

import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.util.Locale

class ExerciseRepository(private val dao: ExerciseDao) {
    val entries = dao.observe().map { rows ->
        val alphabet = Collator.getInstance(Locale.forLanguageTag("ru"))
        rows.sortedWith { a, b -> alphabet.compare(a.name, b.name) }
    }.flowOn(Dispatchers.Default)

    suspend fun seed(assets: AssetManager) {
        // Negative IDs are reserved for built-ins. IGNORE preserves personal flags.
        val rows = assets.open("exercises.tsv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.map { line ->
                val f = line.removePrefix("\uFEFF").split('\t').map(String::trim)
                require(f.size == 7)
                ExerciseEntity(
                    id = f[0].toLong().also { require(it < 0) },
                    name = f[1], primaryMuscleGroup = f[2],
                    secondaryMuscleGroups = f[3].split(',').map(String::trim).filter(String::isNotEmpty),
                    equipment = f[4], exerciseType = ExerciseType.valueOf(f[5]), description = f[6]
                )
            }.toList()
        }
        dao.seed(rows)
    }

    suspend fun save(entry: ExerciseEntity) {
        require(entry.isCustom && entry.name.isNotBlank() && entry.id >= 0)
        if (entry.id == 0L) dao.insert(entry) else dao.update(entry)
    }

    suspend fun favorite(id: Long) = dao.toggleFavorite(id)
    suspend fun archive(id: Long, archived: Boolean) = dao.archive(id, archived)
}

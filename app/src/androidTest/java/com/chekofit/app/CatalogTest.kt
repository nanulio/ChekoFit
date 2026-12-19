package com.chekofit.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.chekofit.app.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun seedAndPersonalChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java).build()
        try {
            val repo = ExerciseRepository(db.exercises())
            repo.seed(context.assets)
            val all = repo.entries.first()
            assertTrue(all.size >= 100)
            assertEquals(all.size, all.distinctBy { it.name.lowercase() }.size)
            all.forEach {
                assertTrue(it.name, it.description.isNotBlank() && it.name.isNotBlank())
                assertTrue(it.name, it.equipment in equipmentOptions)
                assertTrue(it.name, it.primaryMuscleGroup in muscleGroups && muscleGroups.containsAll(it.secondaryMuscleGroups))
            }
            val first = all.first()
            repo.favorite(first.id)
            repo.archive(first.id, true)
            repo.save(first.copy(id = 0, isCustom = true, name = "Мой жим лёжа"))
            repo.seed(context.assets)
            val after = repo.entries.first()
            assertEquals(all.size + 1, after.size)
            assertEquals(first.id, after.matching("", "", "", "Архив").single().id)
            assertTrue(after.matching("", "", "", "Избранное").isEmpty())
            repo.archive(first.id, false)
            assertEquals(first.id, repo.entries.first().matching("", "", "", "Избранное").single().id)
            val custom = after.matching("ЛЕЖА жим", first.primaryMuscleGroup, first.equipment!!, "Мои").single()
            assertTrue(custom.id > 0)
            assertTrue(after.matching("жим", "", "Нет такого", "Мои").isEmpty())
            repo.save(custom.copy(name = "Вариант жима"))
            assertEquals("Вариант жима", db.exercises().find(custom.id)?.name)
        } finally { db.close() }
    }
}

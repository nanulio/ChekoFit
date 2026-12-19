package com.chekofit.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class FitDatabaseTest {
    @Test
    fun exerciseSurvivesReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "fit-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, FitDatabase::class.java, file).build()
        val row = ExerciseEntity(
            name = "Жим лёжа",
            primaryMuscleGroup = "Грудь",
            exerciseType = ExerciseType.WEIGHT_REPS,
            secondaryMuscleGroups = listOf("Трицепс", "Плечи, передняя часть"),
            isCustom = true,
            isFavorite = true,
        )
        try {
            val first = open()
            val id = try { first.exercises().insert(row) } finally { first.close() }
            val second = open()
            try {
                assertEquals(1L, second.exercises().count())
                assertEquals(row.copy(id = id), second.exercises().find(id))
            } finally {
                second.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
    }
}

package com.chekofit.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class BodyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = "body-test-${UUID.randomUUID()}.db"
    private val weight = BodyMeasurement(recordedAt = 20000L, measurementType = BodyType.WEIGHT, value = 7265)

    private inline fun <T> withDb(block: (FitDatabase) -> T): T {
        val db = Room.databaseBuilder(context, FitDatabase::class.java, file).build()
        return try { block(db) } finally { db.close() }
    }

    @After fun cleanup() { context.deleteDatabase(file) }

    @Test fun measurementsSurviveReopenAndRejectConflictingEdits() = runBlocking {
        val id = withDb { db ->
            val body = BodyRepository(db)
            val id = body.save(weight)
            assertEquals(id, body.save(weight.copy(value = 7240)))
            body.save(weight.copy(measurementType = BodyType.WAIST, value = 8000))
            body.save(weight.copy(recordedAt = 20001L, value = 7250))
            id
        }
        withDb { db ->
            val body = BodyRepository(db)
            val rows = body.entries.first()
            assertEquals(3, rows.size)
            assertEquals(20001L, rows.first().recordedAt)
            val saved = rows.single { it.id == id }
            assertEquals(7240, saved.value)
            assertTrue(runCatching { body.save(saved.copy(recordedAt = 20001L)) }.isFailure)
            assertTrue(runCatching { body.save(saved.copy(value = 0)) }.isFailure)
            assertEquals(rows, body.entries.first())
            val edited = saved.copy(recordedAt = 19999L, value = 7305)
            body.save(edited)
            assertEquals(edited, body.entries.first().last())
            body.delete(id)
        }
        withDb { db ->
            val rows = BodyRepository(db).entries.first()
            assertEquals(2, rows.size)
            assertFalse(rows.any { it.id == id })
        }
    }

    @Test fun exportRestoreAndReadLegacyPrograms() = runBlocking {
        withDb { db ->
            ExerciseRepository(db.exercises()).seed(context.assets)
            val repo = WorkoutRepository(db)
            repo.addExample(0)
            val programs = repo.programs.first()
            val backup = Backup(db)
            val old = backup.export().decodeToString()
                .replace(""""version":3""", """"version":2""")
                .replace(""","measurements":[]""", "").toByteArray()
            assertFalse(old.decodeToString().contains("measurements"))
            val body = BodyRepository(db)
            val id = body.save(weight)
            val current = backup.export()
            val expected = listOf(weight.copy(id = id))
            assertTrue(backup.preview(old).contains("Программ: 1"))
            assertEquals(expected, body.entries.first())
            backup.restore(old)
            assertTrue(body.entries.first().isEmpty())
            assertEquals(programs, repo.programs.first())
            backup.restore(current)
            assertEquals(expected, body.entries.first())
            val unknown = current.decodeToString().replace("\"WEIGHT\"", "\"UNKNOWN\"").toByteArray()
            assertTrue(runCatching { backup.restore(unknown) }.isFailure)
            assertEquals(expected, body.entries.first())
        }
    }
}

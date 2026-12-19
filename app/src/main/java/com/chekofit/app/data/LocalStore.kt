package com.chekofit.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.chekofit.app.domain.ThemeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settings by preferencesDataStore(name = "appearance")
private val themeKey = stringPreferencesKey("theme")
private val supported = setOf("DARK", "LIGHT", "SYSTEM")

class LocalStore(context: Context) : ThemeRepository {
    private val app = context.applicationContext
    private val database by lazy {
        instance ?: synchronized(LocalStore::class.java) {
            instance ?: Room.databaseBuilder(app, FitDatabase::class.java, "chekofit.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build().also { instance = it }
        }
    }

    val backup by lazy { Backup(database) }
    val body by lazy { BodyRepository(database) }
    val workouts by lazy { WorkoutRepository(database) }
    val catalog by lazy { ExerciseRepository(database.exercises()) }

    suspend fun initialize() {
        // Room opens lazily. Read the real table before showing the first screen.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            catalog.seed(app.assets)
            val imports = app.getSharedPreferences("program_imports", Context.MODE_PRIVATE)
            if (!imports.getBoolean("full_body_v1", false)) {
                workouts.importFullBody(app.assets)
                imports.edit().putBoolean("full_body_v1", true).apply()
            }
        }
    }

    override val theme: Flow<String> = app.settings.data.map { preferences ->
        preferences[themeKey]?.takeIf { it in supported } ?: "DARK"
    }.distinctUntilChanged()

    override suspend fun setTheme(value: String) {
        require(value in supported)
        app.settings.edit { it[themeKey] = value }
    }

    private companion object {
        @Volatile var instance: FitDatabase? = null
    }
}

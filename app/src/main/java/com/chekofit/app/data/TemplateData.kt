package com.chekofit.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

data class Plan(
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val items: List<PlanItem>
)

data class PlanItem(
    val exerciseId: Long,
    val name: String,
    val exerciseType: ExerciseType,
    val plannedSets: Int = 3,
    val targetRepsMin: Int? = null,
    val targetRepsMax: Int? = null,
    val restSeconds: Int? = null,
    val guidance: String? = null
) {
    fun targets(): String = listOfNotNull(
        "Подходы: $plannedSets",
        when {
            targetRepsMin != null && targetRepsMax != null && targetRepsMin != targetRepsMax ->
                "Повторения: $targetRepsMin–$targetRepsMax"
            targetRepsMin != null && targetRepsMax != null -> "Повторения: $targetRepsMin"
            targetRepsMin != null -> "От $targetRepsMin повт."
            targetRepsMax != null -> "До $targetRepsMax повт."
            else -> null
        },
        restSeconds?.let { "Отдых: $it с" }
    ).joinToString(" · ") + guidance?.let { "\n" + it }.orEmpty()
}

@Entity(tableName = "templates")
data class TemplateRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "template_items", primaryKeys = ["templateId", "position"],
    foreignKeys = [ForeignKey(entity = TemplateRow::class, parentColumns = ["id"],
        childColumns = ["templateId"], onDelete = ForeignKey.CASCADE)])
data class TemplateItemRow(val templateId: Long, val position: Int, @Embedded val item: PlanItem)

data class TemplateLog(
    @Embedded val header: TemplateRow,
    @Relation(parentColumn = "id", entityColumn = "templateId") val rows: List<TemplateItemRow>
) {
    fun snapshot() = Plan(header.id, header.name, header.description, rows.sortedBy { it.position }.map { it.item })
}

@Dao
interface TemplateDao {
    @Transaction
    @Query("SELECT * FROM templates ORDER BY updatedAt DESC, id DESC")
    fun observe(): Flow<List<TemplateLog>>

    @Transaction
    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun find(id: Long): TemplateLog?

    @Insert suspend fun insertHeader(row: TemplateRow): Long
    @Insert suspend fun insertRows(rows: List<TemplateItemRow>)
    @Update suspend fun updateHeader(row: TemplateRow)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM template_items WHERE templateId = :id")
    suspend fun clearItems(id: Long)

    @Transaction
    @Query("SELECT * FROM sessions WHERE id = :id AND status = 'COMPLETED'")
    suspend fun history(id: Long): SessionLog?

    @Update suspend fun updateSession(value: WorkoutSession)
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN repeatedFrom INTEGER")
        db.execSQL("""CREATE TABLE templates (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL,
            description TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE template_items (
            templateId INTEGER NOT NULL, position INTEGER NOT NULL,
            exerciseId INTEGER NOT NULL, name TEXT NOT NULL, exerciseType TEXT NOT NULL,
            plannedSets INTEGER NOT NULL, targetRepsMin INTEGER, targetRepsMax INTEGER, restSeconds INTEGER,
            PRIMARY KEY(templateId, position),
            FOREIGN KEY(templateId) REFERENCES templates(id) ON DELETE CASCADE)""")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE moves ADD COLUMN plannedSets INTEGER")
        // v4 stored the frozen target in the first part of the Russian exercise note.
        db.execSQL("""UPDATE moves SET plannedSets = CAST(substr(notes, 10) AS INTEGER)
            WHERE notes LIKE 'Подходы: %' AND CAST(substr(notes, 10) AS INTEGER) BETWEEN 1 AND 99""")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE template_items ADD COLUMN guidance TEXT")
    }
}

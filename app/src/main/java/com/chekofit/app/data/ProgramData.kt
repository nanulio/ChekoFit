package com.chekofit.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

data class Program(
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val days: List<ProgramDay>
)

data class ProgramDay(val name: String, val templateId: Long)

@Entity(tableName = "programs")
data class ProgramRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val description: String
)

@Entity(tableName = "program_days", primaryKeys = ["programId", "position"],
    indices = [Index("templateId")],
    foreignKeys = [
        ForeignKey(entity = ProgramRow::class, parentColumns = ["id"],
            childColumns = ["programId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TemplateRow::class, parentColumns = ["id"],
            childColumns = ["templateId"], onDelete = ForeignKey.RESTRICT)
    ])
data class DayRow(val programId: Long, val position: Int, @Embedded val day: ProgramDay)

data class ProgramLog(
    @Embedded val header: ProgramRow,
    @Relation(parentColumn = "id", entityColumn = "programId") val rows: List<DayRow>
) {
    fun snapshot() = Program(header.id, header.name, header.description, rows.sortedBy { it.position }.map { it.day })
}

@Dao
interface ProgramDao {
    @Query("SELECT id FROM programs WHERE description = :rules LIMIT 1")
    suspend fun imported(rules: String): Long?

    @Transaction
    @Query("SELECT * FROM programs ORDER BY id DESC")
    fun observe(): Flow<List<ProgramLog>>

    @Transaction
    @Query("SELECT * FROM programs WHERE id = :id")
    suspend fun find(id: Long): ProgramLog?

    @Query("SELECT EXISTS(SELECT 1 FROM program_days WHERE templateId = :id)")
    suspend fun uses(id: Long): Boolean

    @Insert suspend fun insert(row: ProgramRow): Long
    @Update suspend fun update(row: ProgramRow): Int
    @Insert suspend fun insertDays(rows: List<DayRow>)

    @Query("DELETE FROM program_days WHERE programId = :id")
    suspend fun clearDays(id: Long)

    @Query("DELETE FROM programs WHERE id = :id")
    suspend fun delete(id: Long): Int
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE programs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            name TEXT NOT NULL, description TEXT NOT NULL)""")
        db.execSQL("""CREATE TABLE program_days (
            programId INTEGER NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL,
            templateId INTEGER NOT NULL, PRIMARY KEY(programId, position),
            FOREIGN KEY(programId) REFERENCES programs(id) ON DELETE CASCADE,
            FOREIGN KEY(templateId) REFERENCES templates(id) ON DELETE RESTRICT)""")
        db.execSQL("CREATE INDEX index_program_days_templateId ON program_days(templateId)")
    }
}

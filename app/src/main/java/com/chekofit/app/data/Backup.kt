package com.chekofit.app.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.StringReader

private typealias Rows = Map<String, List<ContentValues>>

class Backup(private val db: FitDatabase) {
    companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
        private const val MAX_ROWS = 50000
        // Fixed v3 field order. ? = nullable, + = string, ~ = real, otherwise integer.
        private val layout = linkedMapOf(
            "exercises" to "id +name +primaryMuscleGroup +exerciseType +secondaryMuscleGroups ?+equipment +description isCustom isFavorite isArchived",
            "templates" to "id +name +description createdAt updatedAt",
            "template_items" to "templateId position exerciseId +name +exerciseType plannedSets ?targetRepsMin ?targetRepsMax ?restSeconds ?+guidance",
            "sessions" to "id +name ?templateId startedAt ?finishedAt +status ?repeatedFrom +notes",
            "moves" to "id workoutSessionId exerciseId position +name +exerciseType ?plannedSets +notes",
            "workout_sets" to "id workoutExerciseId position +setType ?weight ?repetitions ?durationSeconds ?distanceMeters ?~rpe ?rir isCompleted ?completedAt",
            "set_draft" to "moveId ?setId +kg +reps +meters +minutes +seconds +kind done id",
            "programs" to "id +name +description",
            "program_days" to "programId position +name templateId",
            "measurements" to "id recordedAt +measurementType value"
        ).mapValues { it.value.split(' ') }
        private fun field(key: String) = key.trimStart('?', '+', '~')
    }

    suspend fun export(): ByteArray = db.withTransaction {
        val bytes = ByteArrayOutputStream()
        val sql = db.openHelper.writableDatabase
        var count = 0
        JsonWriter(bytes.writer(Charsets.UTF_8)).use { out ->
            out.beginObject().name("format").value("ChekoFit").name("version").value(3L)
            for ((table, keys) in layout) {
                out.name(table).beginArray()
                val columns = keys.joinToString(",") { field(it) }
                sql.query("SELECT $columns FROM $table ORDER BY rowid").use { c ->
                    while (c.moveToNext()) {
                        require(++count <= MAX_ROWS && bytes.size() <= MAX_BYTES)
                        out.beginArray()
                        for (i in keys.indices) when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> out.nullValue()
                            Cursor.FIELD_TYPE_INTEGER -> out.value(c.getLong(i))
                            Cursor.FIELD_TYPE_FLOAT -> out.value(c.getDouble(i))
                            else -> out.value(c.getString(i))
                        }
                        out.endArray()
                    }
                }
                out.endArray()
            }
            out.name("count").value(count.toLong()).endObject()
        }
        require(bytes.size() <= MAX_BYTES)
        bytes.toByteArray().also { parse(it) }
    }

    suspend fun preview(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val data = parse(bytes)
        fun size(key: String) = data.getValue(key).size
        "Чекофит · дневник\nЗамеров: ${size("measurements")}\nПрограмм: ${size("programs")}\nУпражнений: ${size("exercises")}\nШаблонов: ${size("templates")}\n" +
            "Завершённых тренировок: ${data.getValue("sessions").count { it["status"] == "COMPLETED" }}\n" +
            "Подходов всего: ${size("workout_sets")}\nЧерновиков: ${size("set_draft")}"
    }

    suspend fun restore(bytes: ByteArray) {
        val data = withContext(Dispatchers.IO) { parse(bytes) }
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            for (name in layout.keys.reversed()) sql.execSQL("DELETE FROM $name")
            for ((name, rows) in data) for (row in rows)
                sql.insert(name, SQLiteDatabase.CONFLICT_ABORT, row)
        }
    }

    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER)
        return nextString().toLong()
    }

    private fun parse(bytes: ByteArray): Rows {
        require(bytes.size in 1..MAX_BYTES)
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        return JsonReader(StringReader(text)).use { reader ->
            reader.beginObject()
            require(reader.nextName() == "format" && reader.nextString() == "ChekoFit")
            require(reader.nextName() == "version")
            val version = reader.integer()
            require(version in 1L..3L)
            var count = 0
            val data = layout.mapValues { (table, keys) ->
                if (version < 3L && table == "measurements") return@mapValues emptyList<ContentValues>()
                if (version == 1L && table in setOf("programs", "program_days")) return@mapValues emptyList<ContentValues>()
                require(reader.nextName() == table)
                reader.beginArray()
                val rows = mutableListOf<ContentValues>()
                while (reader.hasNext()) {
                    require(++count <= MAX_ROWS)
                    reader.beginArray()
                    val row = ContentValues(keys.size)
                    for (key in keys) {
                        if (version == 1L && key == "?+guidance") continue
                        val name = field(key)
                        when {
                            key.startsWith('?') && reader.peek() == JsonToken.NULL -> {
                                reader.nextNull()
                                row.putNull(name)
                            }
                            '+' in key -> {
                                require(reader.peek() == JsonToken.STRING)
                                val value = reader.nextString()
                                require(value.length <= 65536 && '\u0000' !in value)
                                row.put(name, value)
                            }
                            '~' in key -> {
                                require(reader.peek() == JsonToken.NUMBER)
                                row.put(name, reader.nextDouble().also { require(it in 0.0..10.0) })
                            }
                            else -> {
                                val n = reader.integer()
                                when (name) {
                                    "id", "exerciseId" -> require(n != 0L && n in -9007199254740991L..9007199254740991L)
                                    "isCustom", "isFavorite", "isArchived", "isCompleted", "done" -> require(n in 0L..1L)
                                    "recordedAt" -> require(n in bodyDates)
                                    "value" -> require(n in 1L..99999L)
                                    "plannedSets" -> require(n in 1L..99L)
                                    "targetRepsMin", "targetRepsMax" -> require(n in 1L..999L)
                                    "restSeconds" -> require(n in 0L..3600L)
                                    "position", "weight", "rir", "durationSeconds", "distanceMeters", "repetitions" ->
                                        require(n in 0L..Int.MAX_VALUE.toLong())
                                    else -> require(n in 1L..9007199254740991L)
                                }
                                row.put(name, n)
                            }
                        }
                    }
                    reader.endArray()
                    rows += row
                }
                reader.endArray()
                rows
            }
            require(reader.nextName() == "count" && reader.integer() == count.toLong())
            reader.endObject()
            require(reader.peek() == JsonToken.END_DOCUMENT)
            validate(data)
            data
        }
    }

    private fun validate(rows: Rows) {
        fun ContentValues.n(key: String) = getAsLong(key)!!
        fun index(table: String): Map<Long, ContentValues> {
            val source = rows.getValue(table)
            return source.associateBy { it.n("id") }.also { require(it.size == source.size) }
        }
        val exercises = index("exercises")
        val sessions = index("sessions")
        val moves = index("moves")
        val sets = index("workout_sets")
        val plans = index("templates")
        val kinds = setOf("NORMAL", "WARMUP", "FAILURE", "DROPSET")
        for ((table, list) in rows) for (row in list) {
            if (row.containsKey("name")) require(row.getAsString("name").isNotBlank())
            if (row.containsKey("exerciseType")) ExerciseType.valueOf(row.getAsString("exerciseType"))
            if (row.containsKey("exerciseId")) require(row.n("exerciseId") in exercises)
            if (table != "exercises" && row.containsKey("id")) require(row.n("id") > 0)
        }
        for ((id, row) in exercises) {
            require((id > 0) == (row.n("isCustom") == 1L))
            JsonReader(StringReader(row.getAsString("secondaryMuscleGroups"))).use { r ->
                r.beginArray()
                while (r.hasNext()) { require(r.peek() == JsonToken.STRING); r.nextString() }
                r.endArray()
                require(r.peek() == JsonToken.END_DOCUMENT)
            }
        }
        fun positions(table: String, parent: String, ids: Set<Long>): Set<Long> {
            val groups = rows.getValue(table).groupBy { it.n(parent) }
            for ((id, list) in groups) {
                require(id in ids)
                require(list.map { it.getAsInteger("position") }.sorted() == list.indices.toList())
            }
            return groups.keys
        }
        val days = mutableSetOf<Pair<Long, BodyType>>()
        for (row in index("measurements").values) {
            require(days.add(row.n("recordedAt") to BodyType.valueOf(row.getAsString("measurementType"))))
        }
        val programs = index("programs")
        require(positions("program_days", "programId", programs.keys) == programs.keys)
        require(rows.getValue("program_days").all { it.n("templateId") in plans })
        require(positions("template_items", "templateId", plans.keys) == plans.keys)
        for (item in rows.getValue("template_items"))
            require((item.getAsLong("targetRepsMin") ?: 1L) <= (item.getAsLong("targetRepsMax") ?: 999L))
        positions("moves", "workoutSessionId", sessions.keys)
        positions("workout_sets", "workoutExerciseId", moves.keys)
        val completed = mutableSetOf<Long>()
        for (set in sets.values) {
            val move = moves.getValue(set.n("workoutExerciseId"))
            val type = ExerciseType.valueOf(move.getAsString("exerciseType"))
            val timed = type == ExerciseType.DURATION || type == ExerciseType.DISTANCE_DURATION
            require(set.getAsString("setType") in kinds)
            require((set["weight"] != null) == (type == ExerciseType.WEIGHT_REPS))
            fun metric(key: String, needed: Boolean) {
                require(if (needed) (set.getAsLong(key) ?: 0L) > 0L else set[key] == null)
            }
            metric("durationSeconds", timed)
            metric("distanceMeters", type == ExerciseType.DISTANCE_DURATION)
            metric("repetitions", !timed)
            require((set.n("isCompleted") == 1L) == (set["completedAt"] != null))
            if (set["completedAt"] != null) completed += move.n("workoutSessionId")
        }
        require(sessions.values.count { it["status"] == "ACTIVE" } <= 1)
        for ((id, row) in sessions) {
            require(row.getAsString("status") in setOf("ACTIVE", "CANCELLED", "COMPLETED"))
            require((row["status"] == "ACTIVE") == (row["finishedAt"] == null))
            if (row["status"] == "COMPLETED") require(id in completed)
            row.getAsLong("repeatedFrom")?.let { require(it < id && sessions[it]?.get("status") == "COMPLETED") }
            // templateId is a snapshot reference: deleting a template must not invalidate history.
        }
        for ((id, d) in index("set_draft")) {
            require(id == 1L && d.getAsString("kind") in kinds)
            val move = moves.getValue(d.n("moveId"))
            require(sessions.getValue(move.n("workoutSessionId"))["status"] == "ACTIVE")
            d.getAsLong("setId")?.let { require(sets.getValue(it).n("workoutExerciseId") == d.n("moveId")) }
            for (field in listOf("kg", "reps", "meters", "minutes", "seconds")) require(d.getAsString(field).length <= 12)
        }
    }
}

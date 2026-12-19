package com.chekofit.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chekofit.app.data.ExerciseType
import com.chekofit.app.data.WorkoutExercise
import com.chekofit.app.data.WorkoutSet
import com.chekofit.app.data.SetDraft
import java.math.BigDecimal

private val kinds = mapOf(
    "NORMAL" to "Обычный", "WARMUP" to "Разминка",
    "FAILURE" to "До отказа", "DROPSET" to "Дроп-сет"
)

fun WorkoutSet.typeTitle(): String = kinds.getValue(setType)

private fun Int.kilos() = BigDecimal.valueOf(toLong(), 3).stripTrailingZeros()
    .toPlainString().replace('.', ',')

fun WorkoutSet.summary(): String = listOfNotNull(
    weight?.let { "${it.kilos()} кг" },
    repetitions?.let { "$it повт." },
    distanceMeters?.let { "$it м" },
    durationSeconds?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
).joinToString(if (weight != null) " × " else " · ")

@Composable
private fun Metric(label: String, value: String, decimal: Boolean = false, update: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= 12) update(it) },
        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number)
    )
}

fun newDraft(move: WorkoutExercise, original: WorkoutSet?, previous: WorkoutSet?): SetDraft {
    val seed = original ?: previous
    return SetDraft(moveId = move.id, setId = original?.id,
        kg = seed?.weight?.kilos().orEmpty(), reps = seed?.repetitions?.toString().orEmpty(),
        meters = seed?.distanceMeters?.toString().orEmpty(),
        minutes = seed?.durationSeconds?.let { (it / 60).toString() }.orEmpty(),
        seconds = seed?.durationSeconds?.let { (it % 60).toString() }.orEmpty(),
        kind = seed?.setType ?: "NORMAL", done = original?.isCompleted ?: true)
}

@Composable
fun SetEditor(move: WorkoutExercise, original: WorkoutSet?, previous: WorkoutSet?, model: FitModel, form: SetDraft,
    historySave: ((WorkoutSet) -> Unit)? = null, historyCancel: () -> Unit = {},
    stage: (SetDraft) -> Unit = model::stage) =
    key(move.id, original?.id) {
    val weighted = move.exerciseType == ExerciseType.WEIGHT_REPS
    val counted = weighted || move.exerciseType == ExerciseType.BODYWEIGHT_REPS
    val measured = move.exerciseType == ExerciseType.DISTANCE_DURATION
    val kg = form.kg
    val reps = form.reps
    val meters = form.meters
    val minutes = form.minutes
    val seconds = form.seconds
    val kind = form.kind
    val done = form.done
    var deleting by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    val grams = kg.takeIf { weighted && it.matches(Regex("[0-9]+([.,][0-9]{1,3})?")) }
        ?.replace(',', '.')?.toBigDecimal()?.movePointRight(3)?.toPlainString()?.toIntOrNull()
    val count = reps.toIntOrNull()?.takeIf { counted && it > 0 }
    val distance = meters.toIntOrNull()?.takeIf { measured && it > 0 }
    val min = minutes.ifEmpty { "0" }.toIntOrNull()
    val sec = seconds.ifEmpty { "0" }.toIntOrNull()
    val duration = if (!counted && min != null && min >= 0 && sec != null && sec in 0..59)
        (min * 60L + sec).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt() else null
    val error = when {
        weighted && grams == null -> "Укажи вес в кг, например 12,5"
        counted && count == null -> "Укажи число повторений больше нуля"
        measured && distance == null -> "Укажи дистанцию в целых метрах больше нуля"
        !counted && duration == null -> "Укажи время больше нуля. Секунды от 0 до 59"
        else -> null
    }

    fun discard() = if (historySave != null) historyCancel() else model.closeDraft { discardDraft() }
    fun commit() {
        val base = original ?: WorkoutSet(workoutExerciseId = move.id)
        val value = base.copy(weight = grams, repetitions = count, durationSeconds = duration,
            distanceMeters = distance, setType = kind, isCompleted = done)
        if (historySave != null) historySave(value) else model.closeDraft(move.takeIf { done && original?.isCompleted != true }) { commitDraft(value) }
    }

    if (deleting) {
        AlertDialog(onDismissRequest = { deleting = false },
            title = { Text("Удалить подход?") }, text = { Text(move.name) },
            confirmButton = { TextButton({ original?.let { model.closeDraft { delete(it.id) } } }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = false }) { Text("Отмена") } })
    } else {
        AlertDialog(onDismissRequest = {
            if (historySave != null) historyCancel()
            else if (form == newDraft(move, original, previous)) discard()
            else if (error == null) commit()
            else android.widget.Toast.makeText(model.getApplication<android.app.Application>(),
                "Заполни поля или нажми «Отмена», чтобы удалить черновик.", android.widget.Toast.LENGTH_SHORT).show()
        }, containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (original == null) "Новый подход" else "Изменить подход") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(move.name, style = MaterialTheme.typography.titleMedium)
                    if (historySave == null) Text(if (model.draftSaved) "Черновик сохранён" else "Сохраняю…",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Box {
                        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                            Text("Тип · ${kinds.getValue(kind)} ▾")
                        }
                        DropdownMenu(expanded, { expanded = false }) {
                            kinds.forEach { (code, title) ->
                                DropdownMenuItem(text = { Text(title) }, onClick = { stage(form.copy(kind = code)); expanded = false })
                            }
                        }
                    }
                    if (weighted) Metric("Вес, кг", kg, true) { stage(form.copy(kg = it)) }
                    if (counted) Metric("Повторения", reps) { stage(form.copy(reps = it)) }
                    if (measured) Metric("Дистанция, м", meters) { stage(form.copy(meters = it)) }
                    if (!counted) {
                        Metric("Минуты", minutes) { stage(form.copy(minutes = it)) }
                        Metric("Секунды", seconds) { stage(form.copy(seconds = it)) }
                    }
                    if (error != null) Text(error, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().toggleable(done, role = Role.Switch, onValueChange = { stage(form.copy(done = it)) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Выполнен", Modifier.weight(1f))
                        Switch(done, onCheckedChange = null)
                    }
                    if (original != null && historySave == null) TextButton({ deleting = true }) {
                        Text("Удалить подход", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = { TextButton({ discard() }) { Text("Отмена") } },
            confirmButton = {
                Button(enabled = error == null && !model.closing, onClick = { commit() }) { Text(if (historySave == null) "Готово" else "Сохранить") }
            })
    }
}

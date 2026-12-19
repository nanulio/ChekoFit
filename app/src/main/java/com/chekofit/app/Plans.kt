package com.chekofit.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chekofit.app.data.*
import java.io.Serializable

private data class LineDraft(
    val exerciseId: Long, val title: String, val type: ExerciseType,
    val sets: String = "3", val min: String = "", val max: String = "", val rest: String = "", val guidance: String? = null
) : Serializable {
    val counted get() = type == ExerciseType.WEIGHT_REPS || type == ExerciseType.BODYWEIGHT_REPS

    fun error(): String? {
        val low = min.toIntOrNull()
        val high = max.toIntOrNull()
        return when {
            (sets.toIntOrNull() ?: 0) !in 1..99 -> "Число подходов от 1 до 99"
            rest.isNotEmpty() && (rest.toIntOrNull() ?: -1) !in 0..3600 -> "Отдых от 0 до 3600 секунд"
            (min.isNotEmpty() || max.isNotEmpty()) &&
                (low == null || low !in 1..999 || high == null || high !in low..999) ->
                "Укажи обе границы от 1 до 999 по возрастанию или оставь обе пустыми"
            else -> null
        }
    }

    fun item() = PlanItem(exerciseId = exerciseId, name = title, exerciseType = type,
        plannedSets = sets.toInt(), targetRepsMin = min.toIntOrNull(),
        targetRepsMax = max.toIntOrNull(), restSeconds = rest.toIntOrNull(), guidance = guidance)
}

private data class PlanDraft(val id: Long = 0, val name: String = "", val description: String = "",
    val lines: List<LineDraft> = emptyList()) : Serializable

private fun Plan.draft() = PlanDraft(id, name, description, items.map {
    LineDraft(it.exerciseId, it.name, it.exerciseType, it.plannedSets.toString(),
        it.targetRepsMin?.toString().orEmpty(), it.targetRepsMax?.toString().orEmpty(),
        it.restSeconds?.toString().orEmpty(), it.guidance)
})

@Composable
fun Plans(model: FitModel, canStart: Boolean, onStarted: () -> Unit) {
    val plans by model.plans.collectAsStateWithLifecycle()
    val programs by model.programs.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf<PlanDraft?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

        plans.forEach { plan ->
            Surface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(plan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Упражнений  ${plan.items.size}   ·   Подходов  ${plan.items.sumOf { it.plannedSets }}",
                        style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    if (plan.description.isNotBlank()) Text(plan.description, maxLines = 2)
                    Text(plan.items.joinToString(" · ") { it.name }, maxLines = 3,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button({ model.record(onStarted, key = "start") { startPlan(plan.id) } },
                            enabled = canStart) { Text("Начать") }
                        Spacer(Modifier.weight(1f))
                        IconButton({ draft = plan.draft() }) { Icon(Icons.Outlined.Edit, "Изменить шаблон") }
                        IconButton({ deleting = plan.id }) { Icon(Icons.Outlined.DeleteOutline, "Удалить шаблон") }
                    }
                }
            }
        }
        OutlinedButton({ draft = PlanDraft() }, Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("Новый шаблон")
        }
    }
    plans.find { it.id == deleting }?.let { plan ->
        val linked = programs.filter { p -> p.days.any { it.templateId == plan.id } }
        if (linked.isNotEmpty()) {
            AlertDialog(onDismissRequest = { deleting = null }, containerColor = colors.surface,
                title = { Text("Шаблон используется") },
                text = { Text("Сначала убери его из программ — " + linked.joinToString { it.name }) },
                confirmButton = { TextButton({ deleting = null }) { Text("Понятно") } })
        } else AlertDialog(onDismissRequest = { deleting = null }, containerColor = colors.surface,
            title = { Text("Удалить шаблон?") },
            text = { Text("«${plan.name}» исчезнет из списка. Прежние тренировки останутся в истории.") },
            dismissButton = { TextButton({ deleting = null }) { Text("Отмена") } },
            confirmButton = { TextButton({
                model.record({ deleting = null }, key = "deletePlan") { deletePlan(plan.id) }
            }) { Text("Удалить") } })
    }
    draft?.let { edit ->
        PlanEditor(model, edit, { draft = it }, { draft = null }) {
            val value = Plan(id = edit.id, name = edit.name.trim(), description = edit.description.trim(),
                items = edit.lines.map { it.item() })
            model.record({ draft = null }, key = "savePlan") { savePlan(value) }
        }
    }
}

@Composable
private fun PlanEditor(model: FitModel, draft: PlanDraft, update: (PlanDraft) -> Unit,
    dismiss: () -> Unit, save: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var picking by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    var added by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(added, scroll.maxValue) {
        if (added && scroll.maxValue != Int.MAX_VALUE) {
            scroll.scrollTo(scroll.maxValue)
            added = false
        }
    }
    val valid = draft.name.isNotBlank() && draft.lines.isNotEmpty() && draft.lines.all { it.error() == null }
    AlertDialog(onDismissRequest = dismiss, containerColor = colors.surface,
        title = { Text(if (draft.id == 0L) "Новый шаблон" else "Изменить шаблон") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(draft.name, { update(draft.copy(name = it)) }, Modifier.fillMaxWidth(),
                    label = { Text("Название") }, singleLine = true)
                OutlinedTextField(draft.description, { update(draft.copy(description = it)) }, Modifier.fillMaxWidth(),
                    label = { Text("Описание") }, maxLines = 3)
                draft.lines.forEachIndexed { i, line ->
                    fun change(block: MutableList<LineDraft>.() -> Unit) {
                        update(draft.copy(lines = draft.lines.toMutableList().apply(block)))
                    }
                    HorizontalDivider()
                    Text("${i + 1}. ${line.title}", color = colors.primary, fontWeight = FontWeight.Bold)
                    Row {
                        IconButton({ change { add(i - 1, removeAt(i)) } }, enabled = i > 0) {
                            Icon(Icons.Outlined.KeyboardArrowUp, "Выше")
                        }
                        IconButton({ change { add(i + 1, removeAt(i)) } }, enabled = i < draft.lines.lastIndex) {
                            Icon(Icons.Outlined.KeyboardArrowDown, "Ниже")
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton({ change { removeAt(i) } }) { Icon(Icons.Outlined.DeleteOutline, "Убрать упражнение") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberBox("Подходы", line.sets, Modifier.weight(1f)) { change { this[i] = line.copy(sets = it) } }
                        NumberBox("Отдых, с", line.rest, Modifier.weight(1f)) { change { this[i] = line.copy(rest = it) } }
                    }
                    if (line.counted) {
                        Text("Повторения · по желанию", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberBox("От", line.min, Modifier.weight(1f)) { change { this[i] = line.copy(min = it) } }
                            NumberBox("До", line.max, Modifier.weight(1f)) { change { this[i] = line.copy(max = it) } }
                        }
                    }
                    line.guidance?.let { Text(it.substringBefore("\n"), style = MaterialTheme.typography.bodySmall) }
                    line.error()?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
                }
                OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text("Добавить упражнение") }
            }
        },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } },
        confirmButton = { Button(save, enabled = valid) { Text("Сохранить") } })
    if (picking) MovePicker(model, { picking = false }) { exercise ->
        update(draft.copy(lines = draft.lines + LineDraft(exercise.id, exercise.name, exercise.exerciseType)))
        picking = false
        added = true
    }
}

@Composable
private fun NumberBox(label: String, text: String, modifier: Modifier, update: (String) -> Unit) {
    OutlinedTextField(text, { if (it.all(Char::isDigit)) update(it) }, modifier, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(label) })
}

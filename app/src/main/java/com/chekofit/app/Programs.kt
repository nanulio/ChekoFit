package com.chekofit.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chekofit.app.data.Plan
import com.chekofit.app.data.Program
import com.chekofit.app.data.ProgramDay
import java.io.Serializable

private data class DayInput(val name: String, val templateId: Long) : Serializable
private data class ProgramInput(
    val id: Long = 0, val name: String = "", val description: String = "",
    val days: List<DayInput> = emptyList()
) : Serializable

@Composable
fun Programs(model: FitModel) {
    val programs by model.programs.collectAsStateWithLifecycle()
    val plans by model.plans.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    var draft by rememberSaveable { mutableStateOf<ProgramInput?>(null) }
    var examples by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Программы", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton({ examples = true }) { Text("Примеры") }
        }
        programs.forEach { program ->
            val open = expanded == program.id || (expanded == null && programs.first() == program)
            Surface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().clickable { expanded = if (open) 0L else program.id }
                        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(program.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Тренировочных дней  ${program.days.size}", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            if (open) "Свернуть программу" else "Раскрыть программу")
                    }
                    if (open) {
                        if (program.description.isNotBlank()) {
                            var showRules by rememberSaveable(program.id) { mutableStateOf(false) }
                            Text(program.description.lineSequence().first(), Modifier.padding(horizontal = 16.dp), color = colors.onSurfaceVariant)
                            if (program.description.contains("\n")) {
                                TextButton({ showRules = true }, Modifier.padding(horizontal = 8.dp)) { Text("Правила и прогрессия") }
                                if (showRules) AlertDialog(onDismissRequest = { showRules = false }, containerColor = colors.surface,
                                    title = { Text(program.name) },
                                    text = { Text(program.description, Modifier.verticalScroll(rememberScrollState())) },
                                    confirmButton = { TextButton({ showRules = false }) { Text("Закрыть") } })
                            }
                        }
                        program.days.forEachIndexed { i, day ->
                            val plan = plans.find { it.id == day.templateId }
                            HorizontalDivider(color = colors.onSurface.copy(alpha = .1f))
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${i + 1}. ${day.name}", fontWeight = FontWeight.SemiBold)
                                    Text(plan?.name ?: "Шаблон недоступен", style = MaterialTheme.typography.bodySmall, color = colors.primary)
                                }
                                TextButton({ model.record(key = "start") { startDay(program.id, i) } }, enabled = plan != null) {
                                    Icon(Icons.Outlined.PlayArrow, null)
                                    Text("Начать")
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ draft = ProgramInput(program.id, program.name, program.description,
                                program.days.map { DayInput(it.name, it.templateId) }) }) { Text("Изменить") }
                            Spacer(Modifier.weight(1f))
                            IconButton({
                                var copy = 0L
                                model.record({ expanded = copy }, key = "copyProgram") { copy = duplicateProgram(program.id) }
                            }) { Icon(Icons.Outlined.ContentCopy, "Дублировать программу") }
                            IconButton({ deleting = program.id }) { Icon(Icons.Outlined.DeleteOutline, "Удалить программу") }
                        }
                    }
                }
            }
        }
        OutlinedButton({ draft = ProgramInput() }, Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("Новая программа")
        }
    }
    if (examples) AlertDialog(onDismissRequest = { examples = false }, containerColor = colors.surface,
        title = { Text("Готовые программы") }, text = {
            Column {
                Text("Выбери пример. Его шаблоны добавятся в зал, и ты сможешь их изменить.")
                listOf("Верх / низ", "Всё тело × 3").forEachIndexed { i, name ->
                    OutlinedButton({
                        var id = 0L
                        model.record({ expanded = id; examples = false }, key = "example") { id = addExample(i) }
                    }, Modifier.fillMaxWidth()) { Text(name) }
                }
            }
        }, confirmButton = { TextButton({ examples = false }) { Text("Закрыть") } })
    programs.find { it.id == deleting }?.let { program ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = colors.surface,
            title = { Text("Удалить программу?") },
            text = { Text("«${program.name}» исчезнет из списка. Шаблоны и история сохранятся.") },
            dismissButton = { TextButton({ deleting = null }) { Text("Отмена") } },
            confirmButton = { TextButton({
                model.record({ deleting = null; expanded = null }, key = "deleteProgram") { deleteProgram(program.id) }
            }) { Text("Удалить", color = colors.error) } })
    }
    draft?.let { edit ->
        ProgramForm(edit, plans, { draft = it }, { draft = null }) {
            val value = Program(id = edit.id, name = edit.name.trim(), description = edit.description.trim(),
                days = edit.days.map { ProgramDay(name = it.name.trim(), templateId = it.templateId) })
            var id = 0L
            model.record({ expanded = id; draft = null }, key = "saveProgram") { id = saveProgram(value) }
        }
    }
}

@Composable
private fun ProgramForm(draft: ProgramInput, plans: List<Plan>, change: (ProgramInput) -> Unit,
    dismiss: () -> Unit, save: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var choosing by rememberSaveable { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()
    var added by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(added, scroll.maxValue) {
        if (added && scroll.maxValue != Int.MAX_VALUE) {
            scroll.scrollTo(scroll.maxValue)
            added = false
        }
    }
    fun modify(block: MutableList<DayInput>.() -> Unit) {
        change(draft.copy(days = draft.days.toMutableList().apply(block)))
    }
    val valid = draft.name.isNotBlank() && draft.days.isNotEmpty() &&
        draft.days.all { day -> day.name.isNotBlank() && plans.any { it.id == day.templateId } }
    AlertDialog(onDismissRequest = dismiss, containerColor = colors.surface,
        title = { Text(if (draft.id == 0L) "Новая программа" else "Изменить программу") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.name, { change(draft.copy(name = it)) }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(draft.description, { change(draft.copy(description = it)) }, label = { Text("Описание") }, maxLines = 3)
                draft.days.forEachIndexed { i, day ->
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("День ${i + 1}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        IconButton({ modify { add(i - 1, removeAt(i)) } }, enabled = i > 0) {
                            Icon(Icons.Outlined.KeyboardArrowUp, "Выше")
                        }
                        IconButton({ modify { add(i + 1, removeAt(i)) } }, enabled = i < draft.days.lastIndex) {
                            Icon(Icons.Outlined.KeyboardArrowDown, "Ниже")
                        }
                        IconButton({ modify { removeAt(i) } }) { Icon(Icons.Outlined.DeleteOutline, "Убрать день") }
                    }
                    OutlinedTextField(day.name, { modify { this[i] = day.copy(name = it) } },
                        label = { Text("Название дня") }, singleLine = true)
                    OutlinedButton({ choosing = i }, Modifier.fillMaxWidth()) {
                        Text(plans.find { it.id == day.templateId }?.name ?: "Выбрать шаблон", Modifier.weight(1f))
                        Icon(Icons.Outlined.ArrowDropDown, null)
                    }
                }
                if (plans.isEmpty()) Text("Сначала создай шаблон в зале или выбери готовую программу в примерах.")
                else OutlinedButton({ choosing = draft.days.size }, Modifier.fillMaxWidth()) { Text("Добавить день") }
            }
        }, dismissButton = { TextButton(dismiss) { Text("Отмена") } },
        confirmButton = { Button(save, enabled = valid) { Text("Сохранить") } })
    choosing?.let { index ->
        AlertDialog(onDismissRequest = { choosing = null }, containerColor = colors.surface,
            title = { Text("Шаблон дня") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    plans.forEach { plan ->
                        Column(Modifier.fillMaxWidth().clickable {
                            if (index == draft.days.size) {
                                modify { add(DayInput(plan.name, plan.id)) }
                                added = true
                            } else modify { this[index] = this[index].copy(templateId = plan.id) }
                            choosing = null
                        }.padding(vertical = 12.dp)) {
                            Text(plan.name, fontWeight = FontWeight.Bold)
                            Text(plan.items.joinToString(" · ") { it.name }, maxLines = 2,
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }, confirmButton = { TextButton({ choosing = null }) { Text("Отмена") } })
    }
}

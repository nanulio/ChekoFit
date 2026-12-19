package com.chekofit.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.chekofit.app.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val stampFormat = DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.forLanguageTag("ru"))
fun SessionLog.stamp(): String = Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault()).format(stampFormat)
private fun SessionLog.completed() = exercises.sumOf { it.sets.count { s -> s.isCompleted } }
private fun SessionLog.targetCount() = exercises.sumOf { maxOf(it.sets.size, it.move.plannedSets ?: 0) }
fun SessionLog.overview(): String {
    val sets = exercises.flatMap { it.sets }
    val volume = sets.filter { it.isCompleted }.sumOf { (it.weight ?: 0).toLong() * (it.repetitions ?: 0) }
    val suffix = if (volume > 0) "  ·  " + java.math.BigDecimal.valueOf(volume, 3).stripTrailingZeros().toPlainString().replace('.', ',') + " кг" else ""
    return "Подходы  ${completed()} из ${targetCount()}$suffix"
}

@Composable
fun Gym(model: FitModel, sessions: List<SessionLog>?) {
    if (sessions == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val active = sessions.find { it.session.status == "ACTIVE" }
    val history = sessions.filter { it.session.status == "COMPLETED" }
    val sid = active?.session?.id
    val palette = MaterialTheme.colorScheme
    var picker by rememberSaveable(sid) { mutableStateOf(active?.exercises?.isEmpty() == true) }
    var removeId by rememberSaveable(sid) { mutableStateOf<Long?>(null) }
    var confirmation by rememberSaveable(sid) { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf<Long?>(null) }
    var programMode by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    var previousSession by rememberSaveable { mutableStateOf(sid) }
    LaunchedEffect(sid) {
        if (sid != previousSession) {
            scroll.scrollToItem(0)
            previousSession = sid
        }
    }
    val comparison = remember(active, history) {
        history.firstOrNull { it.session.id == active?.session?.repeatedFrom }
    }
    var pendingScroll by remember { mutableStateOf(-1) }
    LaunchedEffect(active?.exercises?.size, pendingScroll) {
        if (pendingScroll >= 0 && active != null && active.exercises.size > pendingScroll) {
            scroll.animateScrollToItem(1 + pendingScroll)
            pendingScroll = -1
        }
    }

    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (active == null) {
            item {
                Text("Мои тренировки", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Button({ model.record(key = "start") { start() } }, Modifier.fillMaxWidth()) { Text("Начать тренировку") }
                history.firstOrNull()?.let { last ->
                    OutlinedButton({ model.record(key = "start") { repeatSession(last.session.id) } },
                        Modifier.fillMaxWidth()) { Text("Повторить последнюю") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Шаблоны", "Программы").forEachIndexed { index, label ->
                        FilterChip(programMode == (index == 1), { programMode = index == 1 }, { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(selectedLabelColor = palette.onSurface))
                    }
                }
            }
            if (programMode) item { Programs(model) }
            else item { Plans(model, true) {} }
            item {
                Text("История тренировок", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (history.isEmpty()) Text("Здесь появятся завершённые тренировки.", Modifier.padding(vertical = 20.dp),
                    color = palette.onSurfaceVariant)
            }
        } else {
            item {
                Text(active.session.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(active.stamp(), color = palette.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(20.dp), color = palette.secondaryContainer, contentColor = palette.onSurface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(active.overview(), fontWeight = FontWeight.Bold)
                        val total = active.targetCount()
                        LinearProgressIndicator(progress = { active.completed().toFloat() / total.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth(), trackColor = palette.onSurface.copy(alpha = .12f))
                    }
                }
            }
            itemsIndexed(active.exercises, key = { _, log -> log.move.id }) { index, log ->
                Surface(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("${index + 1}.  ${log.move.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(log.move.exerciseType.label(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = palette.primary)
                            IconButton({ model.record { move(log.move.id, -1) } }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Выше") }
                            IconButton({ model.record { move(log.move.id, 1) } }, enabled = index < active.exercises.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Ниже") }
                            IconButton({ removeId = log.move.id }) { Icon(Icons.Outlined.DeleteOutline, "Убрать упражнение") }
                        }
                        if (log.move.notes.isNotBlank()) {
                            val parts = log.move.notes.split("\n", limit = 3)
                            Text(parts.take(2).joinToString("\n"), style = MaterialTheme.typography.bodyMedium,
                                color = palette.primary, modifier = Modifier.padding(bottom = 8.dp))
                            if (parts.size == 3) {
                                var show by rememberSaveable(log.move.id) { mutableStateOf(false) }
                                TextButton({ show = !show }) { Text(if (show) "Скрыть технику" else "Техника выполнения") }
                                if (show) Text(parts.last(), Modifier.padding(bottom = 10.dp))
                            }
                        }
                        val prior = comparison ?: history.firstOrNull { h ->
                            h.exercises.any { it.move.exerciseId == log.move.exerciseId && it.move.exerciseType == log.move.exerciseType && it.sets.any { s -> s.isCompleted } }
                        }
                        val previous = prior?.exercises?.filter { it.move.exerciseId == log.move.exerciseId &&
                            it.move.exerciseType == log.move.exerciseType }?.flatMap { it.sets }?.filter { it.isCompleted }.orEmpty()
                        if (previous.isNotEmpty()) {
                            Text("В прошлый раз · " + prior!!.stamp(), style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                            Text(previous.joinToString("  /  ") { it.summary() }, style = MaterialTheme.typography.bodySmall,
                                color = palette.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                        }
                        log.sets.forEachIndexed { i, set ->
                            HorizontalDivider(color = palette.onSurface.copy(alpha = .1f))
                            Row(Modifier.fillMaxWidth().clickable { model.stage(newDraft(log.move, set, null)) }.heightIn(min = 58.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("${i + 1}", Modifier.width(28.dp), color = palette.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    Text(set.summary(), fontWeight = FontWeight.Bold, color = if (set.isCompleted) palette.primary else palette.onSurface)
                                    Text(if (set.isCompleted) set.typeTitle() + " · Готово" else set.typeTitle() + " · В плане",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.Outlined.Edit, "Изменить подход", Modifier.size(16.dp), tint = palette.onSurfaceVariant)
                                Checkbox(set.isCompleted, { checked -> model.record({ if (checked) model.beginRest(log.move) }) { save(set.copy(isCompleted = checked)) } })
                            }
                        }
                        OutlinedButton({ model.stage(newDraft(log.move, null, log.sets.lastOrNull())) }, Modifier.fillMaxWidth()) { Text("+ Подход") }
                    }
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FilledTonalButton({ picker = true }, Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(contentColor = palette.onSurface)) { Text("Добавить упражнение") }
                    Button({ confirmation = "finish" }, Modifier.fillMaxWidth(), enabled = active.completed() > 0) { Text("Завершить тренировку") }
                    if (active.completed() == 0) Text("Отметь хотя бы один подход выполненным.", style = MaterialTheme.typography.bodySmall)
                    TextButton({ confirmation = "cancel" }) { Text("Отменить тренировку") }
                }
                Text("История тренировок", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        items(history, key = { "history" + it.session.id }) { entry ->
            Surface(onClick = { details = entry.session.id }, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.stamp(), color = palette.primary, style = MaterialTheme.typography.labelLarge)
                    Text(entry.session.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(entry.exercises.joinToString(" · ") { it.move.name }, maxLines = 2, fontWeight = FontWeight.SemiBold)
                    Text(entry.overview())
                    if (entry.session.notes.isNotBlank()) Text(entry.session.notes, maxLines = 2, color = palette.onSurfaceVariant)
                }
            }
        }
    }
    history.find { it.session.id == details }?.let { record ->
        HistoryDetails(model, record, active == null) { details = null }
    }
    if (active == null) return
    if (picker) MovePicker(model, { picker = false }) { exercise ->
        model.record({
            pendingScroll = active.exercises.size
            picker = false
        }, key = "add") { add(active.session.id, exercise.id) }
    }
    model.draft?.let { form ->
        active.exercises.find { it.move.id == form.moveId }?.let { log ->
            val original = log.sets.find { it.id == form.setId }
            SetEditor(log.move, original, log.sets.lastOrNull(), model, form)
        }
    }
    if (confirmation.isNotEmpty() || removeId != null) {
        val remove = removeId
        val finish = confirmation == "finish"
        val dismiss = { confirmation = ""; removeId = null }
        AlertDialog(onDismissRequest = dismiss, containerColor = palette.surface, title = {
            Text(if (remove != null) "Убрать упражнение?" else if (finish) "Завершить тренировку?" else "Отменить тренировку?")
        }, text = {
            Text(if (remove != null) "Удалятся и все подходы этого упражнения."
                else if (finish) active.overview() + "\nВ истории останутся план и записанные подходы."
                else "Эта тренировка не попадёт в историю. Вернуть её из приложения не получится.")
        }, dismissButton = { TextButton(dismiss) { Text("Назад") } }, confirmButton = {
            TextButton({
                model.record({ dismiss(); if (remove == null) model.endRest() }, key = "confirmation") {
                    if (remove != null) this.remove(remove)
                    else if (finish) this.finish(active.session.id)
                    else cancel(active.session.id)
                }
            }) { Text(if (remove != null) "Убрать" else if (finish) "Завершить" else "Отменить") }
        })
    }
}

@Composable
internal fun MovePicker(model: FitModel, dismiss: () -> Unit, choose: (ExerciseEntity) -> Unit) {
    val catalog by model.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    val rows = remember(query, catalog) { catalog.matching(query, "", "", "Все").sortedByDescending { it.isFavorite } }
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = dismiss, containerColor = colors.surface,
        title = { Text("Выбери упражнение") }, text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск") }, singleLine = true)
                if (rows.isEmpty()) Text("Ничего не найдено", Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(rows, key = { it.id }) { exercise ->
                        Column(Modifier.fillMaxWidth().clickable { choose(exercise) }.padding(vertical = 12.dp)) {
                            Text(exercise.name, fontWeight = FontWeight.Bold, color = colors.onSurface)
                            Text((if (exercise.isFavorite) "★  " else "") + listOfNotNull(exercise.primaryMuscleGroup, exercise.equipment).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = colors.primary)
                        }
                        HorizontalDivider(color = colors.onSurface.copy(alpha = .12f))
                    }
                }
            }
        }, confirmButton = { TextButton(dismiss) { Text("Закрыть") } })
}

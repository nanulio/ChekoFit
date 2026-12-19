package com.chekofit.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chekofit.app.data.*

@Composable
fun HistoryDetails(model: FitModel, log: SessionLog, canRepeat: Boolean, dismiss: () -> Unit) {
    val session = log.session
    val colors = MaterialTheme.colorScheme
    val sets = log.exercises.flatMap { it.sets }
    var title by rememberSaveable(session.id) { mutableStateOf(session.name) }
    var notes by rememberSaveable(session.id) { mutableStateOf(session.notes) }
    var renaming by rememberSaveable(session.id) { mutableStateOf(false) }
    var editing by rememberSaveable(session.id) { mutableStateOf<Long?>(null) }

    var deleting by rememberSaveable(session.id) { mutableStateOf(false) }
    if (deleting) {
        AlertDialog(onDismissRequest = { deleting = false }, containerColor = colors.surface,
            title = { Text("Удалить тренировку?") },
            text = { Text("«${session.name}» · ${log.stamp()}\n\nВсе подходы этой тренировки исчезнут из истории. Шаблон и другие тренировки сохранятся.") },
            dismissButton = { TextButton({ deleting = false }) { Text("Отмена") } },
            confirmButton = { TextButton({ model.record(dismiss, key = "deleteHistory") { deleteHistory(session.id) } }) {
                Text("Удалить", color = colors.error)
            } })
        return
    }
    AlertDialog(onDismissRequest = dismiss, containerColor = colors.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Результаты", Modifier.weight(1f))
                IconButton({ deleting = true }) {
                    Icon(Icons.Outlined.DeleteOutline, "Удалить тренировку", tint = colors.error)
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(log.stamp(), color = colors.primary)
                Text(log.overview(), fontWeight = FontWeight.Bold)
                if (renaming) {
                    OutlinedTextField(title, { title = it }, label = { Text("Название") }, singleLine = true)
                    OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") }, maxLines = 4)
                    Row {
                        TextButton({ renaming = false }) { Text("Отмена") }
                        TextButton({
                            model.record({ renaming = false }, key = "metadata") {
                                editHistory(session.id, title, notes, sets)
                            }
                        }, enabled = title.isNotBlank()) { Text("Сохранить") }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(session.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton({ title = session.name; notes = session.notes; renaming = true }) {
                            Icon(Icons.Outlined.Edit, "Название и заметки")
                        }
                    }
                    if (session.notes.isNotBlank()) Text(session.notes)
                }
                log.exercises.forEach { entry ->
                    HorizontalDivider()
                    Text(entry.move.name, fontWeight = FontWeight.Bold)
                    if (entry.move.notes.isNotBlank()) Text(entry.move.notes, color = colors.primary)
                    entry.sets.forEachIndexed { i, set ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !renaming) { editing = set.id }
                            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${i+1}.  ${set.summary()}")
                                Text(set.typeTitle() + if (set.isCompleted) " · Выполнен" else " · Пропущен",
                                    style = MaterialTheme.typography.bodySmall, color = colors.primary)
                            }
                            Icon(Icons.Outlined.Edit, "Исправить подход", Modifier.size(18.dp))
                        }
                    }
                    if (entry.sets.isEmpty()) Text("Без подходов")
                }
            }
        }, dismissButton = { TextButton(dismiss) { Text("Закрыть") } },
        confirmButton = {
            if (canRepeat) Button({ model.record(dismiss, key = "start") { repeatSession(session.id) } },
                enabled = !renaming) { Text("Повторить") }
        })

    val original = sets.find { it.id == editing } ?: return
    val move = log.exercises.first { it.move.id == original.workoutExerciseId }.move
    var form by remember(original.id) { mutableStateOf(newDraft(move, original, null)) }
    SetEditor(move, original, null, model, form, historySave = { changed ->
        val updated = sets.map { if (it.id == changed.id) changed else it }
        if (updated.none { it.isCompleted }) {
            model.failure = "В завершённой тренировке нужен хотя бы один выполненный подход."
        } else model.record({ editing = null }, key = "history") {
            editHistory(session.id, session.name, session.notes, updated)
        }
    }, historyCancel = { editing = null }, stage = { form = it })
}

package com.chekofit.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
fun BackupControls(model: FitModel) {
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::exportDiary)
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::inspectDiary)
    }
    Text("Резервная копия", style = MaterialTheme.typography.titleMedium)
    Text("Дневник, каталог, шаблоны, программы, замеры тела и черновик. Файл JSON без пароля. Для локальной копии выбери папку на устройстве.",
        style = MaterialTheme.typography.bodySmall)
    Button({ create.launch("Чекофит-${LocalDate.now()}.json") }, Modifier.fillMaxWidth()) { Text("Сохранить копию") }
    OutlinedButton({ choose.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Проверить и восстановить") }
    Text("Чекофит 0.1.4", style = MaterialTheme.typography.labelMedium)
}

@Composable
fun BackupDialogs(model: FitModel) {
    when {
        model.backupBusy -> AlertDialog(containerColor = MaterialTheme.colorScheme.surface, onDismissRequest = {}, title = { Text("Обработка копии") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
        model.preview != null -> AlertDialog(containerColor = MaterialTheme.colorScheme.surface, onDismissRequest = model::dropPreview,
            title = { Text("Заменить дневник?") },
            text = { Text(model.preview.orEmpty() + "\n\nТекущие данные, включая активную тренировку, будут заменены содержимым файла. Таймер остановится. Сохрани текущую копию заранее.",
                Modifier.verticalScroll(rememberScrollState())) },
            dismissButton = { TextButton(model::dropPreview) { Text("Отмена") } },
            confirmButton = { TextButton(model::restoreDiary) { Text("Заменить данные", color = MaterialTheme.colorScheme.error) } })
        model.backupMessage != null -> AlertDialog(containerColor = MaterialTheme.colorScheme.surface, onDismissRequest = { model.backupMessage = null },
            title = { Text("Резервная копия") }, text = { Text(model.backupMessage.orEmpty()) },
            confirmButton = { TextButton({ model.backupMessage = null }) { Text("Закрыть") } })
    }
}

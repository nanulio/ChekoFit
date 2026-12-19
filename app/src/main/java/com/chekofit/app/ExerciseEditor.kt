package com.chekofit.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chekofit.app.data.ExerciseEntity
import com.chekofit.app.data.ExerciseType

@Composable
fun ExerciseEditor(
    original: ExerciseEntity?,
    onDismiss: () -> Unit,
    onSave: (ExerciseEntity) -> Unit
) {
    var name by rememberSaveable(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var primary by rememberSaveable(original?.id) { mutableStateOf(original?.primaryMuscleGroup.orEmpty()) }
    var secondary by rememberSaveable(original?.id) {
        mutableStateOf<List<String>>(original?.secondaryMuscleGroups.orEmpty())
    }
    var equipment by rememberSaveable(original?.id) { mutableStateOf(original?.equipment.orEmpty()) }
    var type by rememberSaveable(original?.id) {
        mutableStateOf(original?.exerciseType ?: ExerciseType.WEIGHT_REPS)
    }
    var description by rememberSaveable(original?.id) { mutableStateOf(original?.description.orEmpty()) }
    val valid = name.isNotBlank() && primary.isNotBlank() && equipment.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(if (original == null) "Новое упражнение" else "Изменить упражнение") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Название") }, placeholder = { Text("Жим в Смите") }
                )
                EditorChoice("Основная группа мышц", primary, muscleGroups) {
                    primary = it
                    secondary = if (it == "Всё тело") emptyList() else secondary - it
                }
                EditorChoice("Оборудование", equipment, equipmentOptions) { equipment = it }
                EditorChoice("Тип нагрузки", type.label(), ExerciseType.entries.map { it.label() }) { label ->
                    type = ExerciseType.entries.first { it.label() == label }
                }
                val others = muscleGroups.filter { it != primary && it != "Всё тело" }
                if (primary.isNotEmpty() && primary != "Всё тело") {
                    EditorChoice(
                        "Дополнительные мышцы",
                        secondary.joinToString().ifEmpty { "Не выбраны" },
                        others,
                        checked = secondary
                    ) {
                        secondary = if (it in secondary) secondary - it else secondary + it
                    }
                }
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 3,
                    label = { Text("Техника (необязательно)") }
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
        confirmButton = {
            Button(enabled = valid, onClick = {
                val base = original ?: ExerciseEntity(
                    name = name.trim(), primaryMuscleGroup = primary, exerciseType = type, isCustom = true
                )
                onSave(base.copy(
                    name = name.trim(), primaryMuscleGroup = primary,
                    secondaryMuscleGroups = if (primary == "Всё тело") emptyList() else secondary - primary,
                    equipment = equipment, exerciseType = type, description = description.trim()
                ))
            }) { Text("Сохранить") }
        }
    )
}

@Composable
private fun EditorChoice(
    label: String,
    value: String,
    options: List<String>,
    checked: List<String>? = null,
    onChoose: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(value.ifEmpty { "Выбрать" }, color = MaterialTheme.colorScheme.onSurface)
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    trailingIcon = if (checked != null) {
                        { Checkbox(checked = option in checked, onCheckedChange = null) }
                    } else null,
                    onClick = {
                        onChoose(option)
                        if (checked == null) expanded = false
                    }
                )
            }
            if (checked != null) {
                DropdownMenuItem(text = { Text("Готово", color = MaterialTheme.colorScheme.primary) },
                    onClick = { expanded = false })
            }
        }
    }
}

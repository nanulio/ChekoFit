package com.chekofit.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chekofit.app.data.*

val muscleGroups = listOf("Грудь", "Спина", "Плечи", "Бицепс", "Трицепс", "Пресс", "Ягодицы",
    "Квадрицепс", "Задняя поверхность бедра", "Икры", "Предплечья", "Всё тело")
val equipmentOptions = listOf("Штанга", "Гантели", "Гиря", "Тренажёр", "Блок", "Турник",
    "Брусья", "Резинка", "Без оборудования", "Другое")

fun ExerciseType.label() = when (this) {
    ExerciseType.WEIGHT_REPS -> "Вес и повторения"
    ExerciseType.BODYWEIGHT_REPS -> "Повторения"
    ExerciseType.DURATION -> "Время"
    ExerciseType.DISTANCE_DURATION -> "Дистанция и время"
}

private fun String.normal() = lowercase().replace('ё','е')
internal fun List<ExerciseEntity>.matching(query: String, muscle: String, gear: String, section: String): List<ExerciseEntity> {
    val words = query.normal().split(Regex("\\s+"))
    return filter { row ->
        row.isArchived == (section == "Архив") &&
            (section != "Мои" || row.isCustom) &&
            (section != "Избранное" || row.isFavorite) &&
            (muscle.isEmpty() || muscle == row.primaryMuscleGroup || muscle in row.secondaryMuscleGroups) &&
            (gear.isEmpty() || gear == row.equipment) &&
            words.all { it in row.name.normal() }
    }
}

@Composable
fun Catalog(model: FitModel) {
    val rows by model.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var muscle by rememberSaveable { mutableStateOf("") }
    var gear by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf("Все") }
    var filters by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val current = rows.find { it.id == selected }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val results = remember(rows, query, muscle, gear, section) { rows.matching(query, muscle, gear, section) }
    val list = rememberLazyListState()
    LaunchedEffect(query, muscle, gear, section) { list.scrollToItem(0) }
    fun reset() { query = ""; muscle = ""; gear = ""; section = "Все" }

    LazyColumn(state = list, modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Каталог упражнений", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                FilledIconButton(onClick = { selected = null; editing = true },
                    colors = IconButtonDefaults.filledIconButtonColors(contentColor = colors.background)) {
                    Icon(Icons.Outlined.Add, "Добавить упражнение")
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Найти упражнение") }, shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Очистить") } })
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (name in listOf("Все", "Избранное", "Мои", "Архив")) {
                    FilterChip(section == name, { section = name; focus.clearFocus() }, { Text(name) },
                        colors = FilterChipDefaults.filterChipColors(selectedLabelColor = colors.onSurface))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ filters = true; focus.clearFocus() }, Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.Tune, null)
                    Spacer(Modifier.width(8.dp))
                    Text(listOf(muscle, gear).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "Мышцы и оборудование" })
                    Spacer(Modifier.weight(1f))
                }
                Text("Найдено  ${results.size}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        if (results.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Здесь пока пусто")
                TextButton({ reset() }) { Text("Показать все упражнения") }
            }
        }
        items(results, key = { it.id }) { row ->
            Surface(shape = RoundedCornerShape(18.dp), onClick = { selected = row.id; focus.clearFocus() }) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(row.name, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(row.primaryMuscleGroup, row.equipment).joinToString("  ·  "),
                            style = MaterialTheme.typography.bodySmall, color = colors.primary)
                    }
                    IconButton({ model.change { favorite(row.id) } }) {
                        if (row.isFavorite) Icon(Icons.Filled.Star, "Убрать из избранного", tint = colors.primary)
                        else Icon(Icons.Outlined.StarBorder, "В избранное", tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (filters) FilterDialog(muscle, gear, { filters = false }) { m, g ->
        muscle = m; gear = g; filters = false
    }
    if (editing && (selected == null || current != null)) {
        ExerciseEditor(current, { editing = false }) { value ->
            model.change { save(value) }
            if (current == null) { reset(); section = "Мои" }
            editing = false
            selected = null
        }
    } else if (current != null) {
        AlertDialog(onDismissRequest = { selected = null }, containerColor = colors.surface,
            title = { Text(current.name) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(listOfNotNull(current.equipment, current.exerciseType.label()).joinToString(" · "), color = colors.primary)
                    MuscleMap(current.primaryMuscleGroup, current.secondaryMuscleGroups)
                    if (current.description.isNotBlank()) {
                        Text("Техника", fontWeight = FontWeight.Bold)
                        Text(current.description)
                    }
                    if (current.isCustom) TextButton({ editing = true }) { Text("Редактировать") }
                }
            }, dismissButton = {
                TextButton({
                    model.change { archive(current.id, !current.isArchived) }
                    selected = null
                }) { Text(if (current.isArchived) "Восстановить" else "В архив") }
            }, confirmButton = { TextButton({ selected = null }) { Text("Закрыть") } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterDialog(initialMuscle: String, initialGear: String, dismiss: () -> Unit, apply: (String, String) -> Unit) {
    var muscle by rememberSaveable { mutableStateOf(initialMuscle) }
    var gear by rememberSaveable { mutableStateOf(initialGear) }
    AlertDialog(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Фильтры") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((title, choices) in listOf("Оборудование" to equipmentOptions, "Мышцы" to muscleGroups)) {
                    Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (name in choices) {
                            val active = if (choices === muscleGroups) muscle == name else gear == name
                            FilterChip(active, {
                                val next = if (active) "" else name
                                if (choices === muscleGroups) muscle = next else gear = next
                            }, { Text(name) }, colors = FilterChipDefaults.filterChipColors(
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface))
                        }
                    }
                }
            }
        }, dismissButton = { TextButton({ apply("", "") }) { Text("Сбросить") } },
        confirmButton = { TextButton({ apply(muscle, gear) }) { Text("Применить") } })
}

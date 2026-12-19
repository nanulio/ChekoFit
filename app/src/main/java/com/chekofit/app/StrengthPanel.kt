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
import com.chekofit.app.data.*
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val kgFormat = NumberFormat.getNumberInstance(Locale.forLanguageTag("ru")).apply {
    maximumFractionDigits = 3
}
private fun Double.label(metric: StrengthMetric) = if (metric == StrengthMetric.MAX)
    String.format(Locale.forLanguageTag("ru"), "%.1f", this) else kgFormat.format(this)
private fun Double.kg(metric: StrengthMetric) = label(metric) + " кг"

@Composable
fun StrengthPanel(all: List<SessionLog>, stats: TrainingStats, zone: ZoneId, open: (Long) -> Unit) {
    val choices = remember(all) {
        all.asSequence().filter { it.session.status == "COMPLETED" && it.session.finishedAt != null }
            .flatMap { it.exercises.asSequence() }.filter { log ->
                log.move.exerciseType == ExerciseType.WEIGHT_REPS && log.sets.any {
                    it.isCompleted && it.setType != "WARMUP" && (it.weight ?: 0) > 0
                }
            }.map { it.move }.distinctBy { it.exerciseId }.toList()
    }
    val colors = MaterialTheme.colorScheme
    if (choices.isEmpty()) {
        Text("Заверши тренировку с рабочим весом. Здесь появятся графики и первые рекорды. Разминка не учитывается.")
        return
    }
    var exercise by rememberSaveable { mutableLongStateOf(choices.first().exerciseId) }
    val chosen = choices.find { it.exerciseId == exercise } ?: choices.first()
    var picking by rememberSaveable { mutableStateOf(false) }
    var metric by rememberSaveable { mutableStateOf(StrengthMetric.LOAD) }
    val series = remember(all, chosen.exerciseId) { strengthHistory(all, chosen.exerciseId) }
    val visible = remember(series, stats, metric) {
        val ids = stats.logs.mapTo(mutableSetOf()) { it.session.id }
        series.filter { it.log.session.id in ids && it.value(metric) != null }
    }
    val best = series.lastOrNull { metric in it.records }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) {
            Text(chosen.name, Modifier.weight(1f))
            Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать упражнение")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StrengthMetric.entries.forEach { option ->
                FilterChip(option == metric, { metric = option }, { Text(option.title) },
                    colors = FilterChipDefaults.filterChipColors(selectedLabelColor = colors.onSurface))
            }
        }
        if (best != null) Surface(shape = RoundedCornerShape(20.dp), color = colors.secondaryContainer,
            contentColor = colors.onSurface, onClick = { open(best.log.session.id) }) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.EmojiEvents, null, tint = colors.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Рекорд за всё время", style = MaterialTheme.typography.labelLarge)
                }
                Text(best.value(metric)!!.kg(metric), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(best.detail(metric) + "  ·  " + best.log.stamp(), style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(when (metric) {
            StrengthMetric.LOAD -> "Самый тяжёлый рабочий подход за каждую тренировку."
            StrengthMetric.VOLUME -> "Вес × повторения по всем рабочим подходам этого упражнения."
            StrengthMetric.MAX -> "Оценка максимума на одно повторение по Эпли для 2–10 повторов. При одном повторе берём фактический вес."
        } + " Разминка не учитывается.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (visible.isEmpty()) {
            Text(if (metric == StrengthMetric.MAX) "Нет подходов на 1–10 повторов за период." else "За период нет рабочих подходов.")
        } else {
            key(chosen.exerciseId, metric, stats.start, visible.size) {
                LiftChart(visible, metric, zone, open)
            }
            Text("История рекордов за период", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val records = visible.asReversed().filter { metric in it.records }
            if (records.isEmpty()) Text("Новых рекордов за этот период нет.")
            var limit by rememberSaveable(chosen.exerciseId, metric, stats.start) { mutableIntStateOf(8) }
            records.take(limit).forEach { point ->
                Surface(onClick = { open(point.log.session.id) }, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(point.log.stamp(), style = MaterialTheme.typography.bodySmall, color = colors.primary)
                            Text(point.detail(metric))
                        }
                        Text(point.value(metric)!!.kg(metric), fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (limit < records.size) TextButton({ limit += 8 }) { Text("Ещё рекорды") }
        }
    }
    if (picking) {
        var query by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picking = false }, containerColor = colors.surface,
            title = { Text("Упражнение") }, text = {
                Column {
                    OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Поиск") })
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(choices.filter { it.name.contains(query.trim(), ignoreCase = true) }) { move ->
                            Text(move.name, Modifier.fillMaxWidth().clickable {
                                exercise = move.exerciseId
                                picking = false
                            }.padding(vertical = 16.dp))
                        }
                    }
                }
            }, confirmButton = { TextButton({ picking = false }) { Text("Закрыть") } })
    }
}

@Composable
private fun LiftChart(points: List<LiftPoint>, metric: StrengthMetric, zone: ZoneId, open: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val peak = points.maxOf { it.value(metric)!! }
    val state = rememberLazyListState()
    val date = DateTimeFormatter.ofPattern("dd.MM")
    Surface(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("По тренировкам · новые слева", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(points.asReversed(), key = { it.log.session.id }) { point ->
                    val value = point.value(metric)!!
                    Column(Modifier.widthIn(min = 70.dp).clickable { open(point.log.session.id) }.padding(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(112.dp), contentAlignment = Alignment.BottomCenter) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(value.label(metric), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.width(32.dp).height((value / peak * 80).coerceAtLeast(2.0).dp)
                                    .background(if (metric in point.records) colors.primary else colors.primary.copy(alpha = .55f),
                                        RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)))
                            }
                        }
                        Text(point.log.day(zone).format(date), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

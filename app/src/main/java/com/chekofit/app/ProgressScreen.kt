package com.chekofit.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.chekofit.app.data.SessionLog
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val ru = Locale.forLanguageTag("ru")
private val shortDay = DateTimeFormatter.ofPattern("d MMM", ru)
private val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy", ru)
private fun Long.elapsedLabel(): String {
    val seconds = this / 1000
    return when {
        seconds < 60 -> "$seconds с"
        seconds < 3600 -> "${seconds / 60} мин ${seconds % 60} с"
        else -> "${seconds / 3600} ч ${seconds / 60 % 60} мин"
    }
}

@Composable
fun ProgressScreen(model: FitModel, sessions: List<SessionLog>?) {
    if (sessions == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(LocalDate.now(zone)) }
    LifecycleResumeEffect(Unit) {
        zone = ZoneId.systemDefault()
        today = LocalDate.now(zone)
        onPauseOrDispose {}
    }
    LaunchedEffect(today, zone) {
        val tomorrow = today.plusDays(1).atStartOfDay(zone).toInstant()
        delay(Duration.between(Instant.now(), tomorrow).toMillis().coerceAtLeast(0) + 250)
        today = LocalDate.now(zone)
    }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var days by rememberSaveable { mutableIntStateOf(30) }
    val stats = remember(sessions, days, today, zone) { statistics(sessions, today, days, zone) }
    val colors = MaterialTheme.colorScheme
    var selected by rememberSaveable(days, today) { mutableStateOf<Long?>(null) }
    val day = selected?.let { LocalDate.ofEpochDay(it) }?.takeIf { it in stats.byDay }
    var detail by rememberSaveable { mutableStateOf<Long?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    val shown = remember(stats, day, zone) { if (day == null) stats.logs else stats.logs.filter { it.day(zone) == day } }
    val kg = remember(stats.volumeGrams) {
        NumberFormat.getNumberInstance(ru).apply { maximumFractionDigits = 3 }
            .format(BigDecimal.valueOf(stats.volumeGrams, 3))
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Мои результаты", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                IconButton({ help = true }) { Icon(Icons.Outlined.Info, "Как считаются показатели") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Сводка", "Сила и рекорды", "Тело").forEachIndexed { i, label ->
                    FilterChip(section == i, { section = i }, { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedLabelColor = colors.onSurface))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in listOf(7, 30, 90, 0)) {
                    FilterChip(days == n, { days = n }, { Text(if (n == 0) "Всё время" else "$n дней") },
                        colors = FilterChipDefaults.filterChipColors(selectedLabelColor = colors.onSurface))
                }
            }
        }
        if (section == 2) {
            item { BodyPanel(model, today, days) { days = 0 } }
            return@LazyColumn
        }
        if (section == 1) {
            item { StrengthPanel(sessions, stats, zone) { detail = it } }
            return@LazyColumn
        }
        item {
            Surface(shape = RoundedCornerShape(22.dp), color = colors.secondaryContainer, contentColor = colors.onSurface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.FitnessCenter, null, Modifier.size(20.dp), tint = colors.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Объём", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text(if (days == 0) "Всё время" else "${stats.start.format(shortDay)} — ${today.format(shortDay)}",
                            style = MaterialTheme.typography.labelMedium)
                    }
                    Text("$kg кг", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    HorizontalDivider(color = colors.onSurface.copy(alpha = .16f))
                    Row {
                        MetricCell("Тренировок", stats.logs.size.toString())
                        MetricCell("Подходов", stats.sets.toString())
                        MetricCell("Дней в зале", stats.activeDays.toString())
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((label, value) in listOf("Время в зале" to stats.durationMillis.elapsedLabel(),
                    "В неделю" to if (stats.perWeek in 0.0000001..0.049999) "< 0,1" else String.format(ru, "%.1f", stats.perWeek))) {
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (stats.logs.isEmpty()) item {
            Text("За этот период нет завершённых тренировок. Выбери другой период или закончи тренировку в зале.",
                Modifier.padding(vertical = 12.dp), color = colors.onSurfaceVariant)
        } else {
            item {
                key(days, today) {
                    ActivityMonth(stats, today, day) { selected = if (it == day) null else it.toEpochDay() }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(day?.format(shortDay) ?: "История активности", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (day != null) TextButton({ selected = null }) { Text("Все дни") }
                }
            }
            items(shown, key = { it.session.id }) { log ->
                Surface(onClick = { detail = log.session.id }, shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(log.stamp() + "  ·  " + log.durationMillis().elapsedLabel(),
                            color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        Text(log.session.name, fontWeight = FontWeight.Bold)
                        Text(log.overview(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    sessions.find { it.session.status == "COMPLETED" && it.session.id == detail }?.let {
        HistoryDetails(model, it, false) { detail = null }
    }
    if (help) AlertDialog(onDismissRequest = { help = false }, containerColor = colors.surface,
        title = { Text("Как считаем") }, text = {
            Text(if (section == 2) "Один замер каждого показателя на дату. Выбери параметр и период. Изменение считается от первого до последнего замера за этот период. Нажми точку на графике, чтобы увидеть значение, или запись в истории, чтобы её исправить." else "Берём завершённые тренировки по местной дате старта. Время включает отдых.\n\nОбъём — сумма веса × повторения выполненных подходов с отягощением. Кардио и собственный вес учитываются в числе подходов.\n\nЧастота — тренировки за период в пересчёте на неделю. Для всего времени считаем с первой тренировки по сегодня, минимум одну неделю.\n\nВыбор дня меняет только список под календарём.",
                Modifier.verticalScroll(rememberScrollState()))
        }, confirmButton = { TextButton({ help = false }) { Text("Понятно") } })
}

@Composable
private fun RowScope.MetricCell(label: String, value: String) {
    Column(Modifier.weight(1f)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ActivityMonth(stats: TrainingStats, today: LocalDate, selected: LocalDate?, pick: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val newest = YearMonth.from(today)
    val oldest = YearMonth.from(stats.start)
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = newest.minusMonths(offset.toLong()).coerceAtLeast(oldest)
    val first = month.atDay(1)
    val pad = first.dayOfWeek.value - 1
    Surface(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(month.format(monthTitle).replaceFirstChar { it.titlecase(ru) },
                    Modifier.weight(1f).padding(start = 6.dp), fontWeight = FontWeight.Bold)
                IconButton({ offset++; selected?.let(pick) }, enabled = month > oldest) {
                    Icon(Icons.Outlined.ChevronLeft, "Предыдущий месяц")
                }
                IconButton({ offset--; selected?.let(pick) }, enabled = month < newest) {
                    Icon(Icons.Outlined.ChevronRight, "Следующий месяц")
                }
            }
            Row {
                listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс").forEach {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            repeat((pad + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { dow ->
                        val number = week * 7 + dow - pad + 1
                        Box(Modifier.weight(1f).height(41.dp), contentAlignment = Alignment.Center) {
                            if (number in 1..month.lengthOfMonth()) {
                                val date = month.atDay(number)
                                val count = stats.byDay[date] ?: 0
                                val active = count > 0
                                val ink = when {
                                    active -> colors.onPrimary
                                    date in stats.start..today -> colors.onSurface
                                    else -> colors.onSurface.copy(alpha = .32f)
                                }
                                val outline = when (date) {
                                    selected -> Modifier.border(2.dp, colors.primary, CircleShape)
                                    today -> Modifier.border(1.dp, colors.onSurfaceVariant, CircleShape)
                                    else -> Modifier
                                }
                                Box(Modifier.size(39.dp).clip(CircleShape).then(outline)
                                    .clickable(enabled = active) { pick(date) }
                                    .semantics { contentDescription = "${date.format(shortDay)}, тренировок $count" }
                                    .padding(4.dp).then(if (active) Modifier.background(colors.primary, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center) {
                                    Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = ink)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.chekofit.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chekofit.app.data.*
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val bodyDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("ru"))
private fun Long.asDay() = LocalDate.ofEpochDay(this).format(bodyDate)
private fun Int.decimal() = BigDecimal.valueOf(toLong(), 2).stripTrailingZeros().toPlainString().replace('.', ',')
private fun Int.change() = (if (this > 0) "+" else "") + decimal()

internal fun parseBodyValue(input: String): Int? {
    val text = input.trim().replace(',', '.')
    if (!text.matches(Regex("[0-9]{1,3}([.][0-9]{1,2})?"))) return null
    return text.toBigDecimal().movePointRight(2).intValueExact().takeIf { it in 1..99999 }
}

internal fun bodyPeriod(entries: List<BodyMeasurement>, type: BodyType, today: Long, days: Int) =
    entries.filter { it.measurementType == type && it.recordedAt <= today &&
        (days == 0 || it.recordedAt > today - days) }.sortedByDescending { it.recordedAt }

@Composable
fun BodyPanel(model: FitModel, today: LocalDate, days: Int, reveal: () -> Unit) {
    val data by model.measurements.collectAsStateWithLifecycle()
    val all = data ?: run { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    val now = today.toEpochDay()
    var type by rememberSaveable { mutableStateOf(BodyType.WEIGHT) }
    var editor by rememberSaveable { mutableStateOf<Long?>(null) }
    val values = remember(all, type, now, days) { bodyPeriod(all, type, now, days) }
    val current = values.firstOrNull()

    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BodyChoice(type) { type = it }
        Surface(shape = RoundedCornerShape(22.dp), color = colors.secondaryContainer, contentColor = colors.onSurface) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current == null) {
                    Text("Нет замеров за этот период", style = MaterialTheme.typography.titleMedium)
                    Text("Можно добавить сегодняшний или выбрать прошлую дату.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Последний замер  ·  " + current.recordedAt.asDay(), style = MaterialTheme.typography.labelLarge)
                    Text(current.value.decimal() + " " + type.unit, style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold)
                    if (values.size > 1) {
                        val first = values.last()
                        Text("С ${first.recordedAt.asDay()}  ·  ${(current.value - first.value).change()} ${type.unit}")
                    } else Text("Ещё один замер в другой день — и появится график.", style = MaterialTheme.typography.bodySmall)
                }
                Button({ editor = 0L }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить замер")
                }
            }
        }
        if (values.size >= 2) BodyChart(values, type)
        if (values.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("История замеров", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(values.size.toString(), color = colors.primary)
            }
            var limit by rememberSaveable(type, days) { mutableIntStateOf(12) }
            values.take(limit).forEachIndexed { index, entry ->
                val previous = values.getOrNull(index + 1)
                Surface(onClick = { editor = entry.id }, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.recordedAt.asDay(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            Text("${entry.value.decimal()} ${type.unit}", style = MaterialTheme.typography.titleMedium)
                        }
                        if (previous != null) Text("${(entry.value - previous.value).change()} ${type.unit}", color = colors.primary)
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Outlined.Edit, "Исправить замер", Modifier.size(18.dp))
                    }
                }
            }
            if (limit < values.size) TextButton({ limit += 12 }) { Text("Показать ещё") }
        }
    }
    val id = editor ?: return
    val original = all.find { it.id == id }
    if (id != 0L && original == null) { LaunchedEffect(id) { editor = null }; return }
    key(id) {
        BodyForm(original, type, now, all, { editor = null }, { editor = it },
            { row ->
                model.updateBody({
                    if (days > 0 && row.recordedAt <= now - days) reveal()
                    type = row.measurementType
                    editor = null
                }) { save(row) }
            }, { model.updateBody({ editor = null }) { delete(id) } })
    }
}

@Composable
private fun BodyChoice(type: BodyType, choose: (BodyType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Straighten, null)
            Spacer(Modifier.width(10.dp))
            Text("${type.title} · ${type.unit}", Modifier.weight(1f))
            Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать показатель")
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 350.dp)) {
            BodyType.entries.forEach { option ->
                DropdownMenuItem(text = { Text(option.title) }, onClick = { choose(option); open = false })
            }
        }
    }
}

@Composable
private fun BodyChart(values: List<BodyMeasurement>, type: BodyType) {
    val colors = MaterialTheme.colorScheme
    val first = values.last()
    val latest = values.first()
    val low = values.minOf { it.value }
    val high = values.maxOf { it.value }
    var focus by rememberSaveable(type, first.recordedAt, latest.recordedAt) { mutableLongStateOf(latest.id) }
    val point = values.firstOrNull { it.id == focus } ?: latest
    fun x(row: BodyMeasurement) = (row.recordedAt - first.recordedAt).toFloat() / (latest.recordedAt - first.recordedAt)
    fun y(row: BodyMeasurement) = if (high == low) .5f else (high - row.value).toFloat() / (high - low)
    Surface(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${point.recordedAt.asDay()}  ·  ${point.value.decimal()} ${type.unit}", fontWeight = FontWeight.Bold)
            Canvas(Modifier.fillMaxWidth().height(132.dp).padding(8.dp)
                .semantics { contentDescription = "График, ${type.title}. Минимум ${low.decimal()}, максимум ${high.decimal()} ${type.unit}" }
                .pointerInput(values) {
                    detectTapGestures { pos ->
                        focus = values.minBy { abs(pos.x - x(it) * size.width) }.id
                    }
                }) {
                fun pos(row: BodyMeasurement) = Offset(x(row) * size.width, y(row) * size.height)
                repeat(4) { i ->
                    val h = size.height * i / 3f
                    drawLine(colors.onSurface.copy(alpha = .12f), Offset(0f, h), Offset(size.width, h), 1.dp.toPx())
                }
                val path = Path()
                values.forEachIndexed { i, row ->
                    val p = pos(row)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, colors.primary, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                if (values.size < 40) values.forEach { drawCircle(colors.primary, 3.dp.toPx(), pos(it)) }
                drawCircle(colors.surface, 7.dp.toPx(), pos(point))
                drawCircle(colors.primary, 5.dp.toPx(), pos(point))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(first.recordedAt.asDay(), style = MaterialTheme.typography.bodySmall)
                Text(latest.recordedAt.asDay(), style = MaterialTheme.typography.bodySmall)
            }
            Text("Мин. ${low.decimal()}  ·  Макс. ${high.decimal()} ${type.unit}", color = colors.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BodyForm(original: BodyMeasurement?, initial: BodyType, now: Long, all: List<BodyMeasurement>,
    close: () -> Unit, edit: (Long) -> Unit, save: (BodyMeasurement) -> Unit, delete: () -> Unit) {
    var type by rememberSaveable { mutableStateOf(original?.measurementType ?: initial) }
    var day by rememberSaveable { mutableLongStateOf(original?.recordedAt ?: now) }
    var input by rememberSaveable { mutableStateOf(original?.value?.decimal().orEmpty()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val number = parseBodyValue(input)
    val conflict = all.find { it.recordedAt == day && it.measurementType == type && it.id != original?.id }
    val colors = MaterialTheme.colorScheme
    if (deleting) {
        AlertDialog(onDismissRequest = { deleting = false }, containerColor = colors.surface,
            title = { Text("Удалить замер?") },
            text = { original?.let { Text("${it.measurementType.title} · ${it.value.decimal()} ${it.measurementType.unit}\n${it.recordedAt.asDay()}") } },
            dismissButton = { TextButton({ deleting = false }) { Text("Назад") } },
            confirmButton = { TextButton(delete) { Text("Удалить", color = colors.error) } })
        return
    }
    AlertDialog(onDismissRequest = close, containerColor = colors.surface,
        title = { Text(if (original == null) "Новый замер" else "Изменить замер") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BodyChoice(type) { type = it }
                OutlinedButton({ calendar = true }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.CalendarToday, null)
                    Spacer(Modifier.width(10.dp))
                    Text(day.asDay())
                }
                if (conflict != null) {
                    Text("На эту дату уже есть замер — ${conflict.value.decimal()} ${type.unit}.")
                    if (original == null) TextButton({ edit(conflict.id) }) { Text("Изменить существующий") }
                } else {
                    OutlinedTextField(input, { if (it.length <= 12) input = it }, Modifier.fillMaxWidth(),
                        label = { Text("${type.title}, ${type.unit}") }, singleLine = true,
                        isError = input.isNotEmpty() && number == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (input.isNotEmpty() && number == null) Text("Введи от 0,01 до 999,99", color = colors.error)
                }
                if (original != null) TextButton({ deleting = true }) { Text("Удалить замер", color = colors.error) }
            }
        }, dismissButton = { TextButton(close) { Text("Отмена") } },
        confirmButton = {
            Button({ number?.let { save(BodyMeasurement(original?.id ?: 0L, day, type, it)) } },
                enabled = number != null && conflict == null && day <= now) { Text("Сохранить") }
        })
    if (calendar) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * 86400000L,
            yearRange = 1900..LocalDate.ofEpochDay(now).year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= now * 86400000L
            })
        DatePickerDialog(onDismissRequest = { calendar = false },
            confirmButton = { TextButton({
                state.selectedDateMillis?.let { day = it / 86400000L }
                calendar = false
            }, enabled = state.selectedDateMillis != null) { Text("Выбрать") } },
            dismissButton = { TextButton({ calendar = false }) { Text("Отмена") } }) {
            DatePicker(state, title = null, headline = null, showModeToggle = false)
        }
    }
}

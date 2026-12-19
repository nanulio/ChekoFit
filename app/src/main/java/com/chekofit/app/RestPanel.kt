package com.chekofit.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chekofit.app.data.WorkoutExercise
import kotlinx.coroutines.delay

private fun Context.restPrefs() = getSharedPreferences("rest_options", Context.MODE_PRIVATE)
private fun Int.clock() = "%02d:%02d".format(this / 60, this % 60)

fun autoRest(context: Context, move: WorkoutExercise) {
    val prefs = context.restPrefs()
    if (!prefs.getBoolean("auto", false)) return
    val seconds = Regex("Отдых: ([0-9]+) с").find(move.notes)?.groupValues?.get(1)?.toIntOrNull()
        ?: prefs.getInt("seconds", 90)
    if (seconds > 0) RestTimer.start(context, seconds) else RestTimer.reset(context)
}

@Composable
fun RestPanel() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { context.restPrefs() }
    var state by remember { mutableStateOf(RestTimer.state(context)) }
    var open by rememberSaveable { mutableStateOf(false) }
    var duration by rememberSaveable { mutableIntStateOf(prefs.getInt("seconds", 90)) }
    var input by rememberSaveable { mutableStateOf(duration.toString()) }
    var auto by rememberSaveable { mutableStateOf(prefs.getBoolean("auto", false)) }
    val alerts = context.getSystemService(NotificationManager::class.java)!!
    val alarms = context.getSystemService(AlarmManager::class.java)!!
    var enabled by remember { mutableStateOf(alerts.areNotificationsEnabled()) }
    var exact by remember { mutableStateOf(true) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { enabled = it }
    fun permission() {
        if (Build.VERSION.SDK_INT >= 33 && !enabled && !prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            enabled = alerts.areNotificationsEnabled()
            exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
            while (true) {
                RestTimer.tick(context)
                state = RestTimer.state(context)
                delay(300)
            }
        }
    }
    fun update(action: () -> Unit) {
        action()
        state = RestTimer.state(context)
    }
    val active = state.running || state.paused
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.secondaryContainer, contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ input = duration.toString(); open = true }, Modifier.weight(1f)) {
                Icon(Icons.Outlined.Timer, null)
                Spacer(Modifier.width(8.dp))
                Text(when {
                    state.finished -> "Отдых окончен"
                    state.paused -> "Пауза  " + state.remaining.clock()
                    else -> "Отдых  " + (if (active) state.remaining else duration).clock()
                }, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.Tune, "Настроить отдых")
            }
            IconButton({
                if (!active) permission()
                update {
                    when {
                        state.running -> RestTimer.pause(context)
                        state.paused -> RestTimer.resume(context)
                        else -> RestTimer.start(context, duration)
                    }
                }
            }) {
                if (state.running) Icon(Icons.Outlined.Pause, "Пауза")
                else Icon(Icons.Outlined.PlayArrow, if (state.paused) "Продолжить" else "Запустить таймер")
            }
            IconButton({ update { RestTimer.reset(context) } }, enabled = active || state.finished) {
                Icon(Icons.Outlined.Refresh, "Сбросить таймер")
            }
        }
    }
    if (open) {
        val seconds = input.toIntOrNull()?.takeIf { it in 1..3600 }
        AlertDialog(onDismissRequest = { open = false }, containerColor = colors.surface,
            title = { Text("Отдых между подходами") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(input, { if (it.length <= 4 && it.all(Char::isDigit)) input = it },
                        label = { Text("Секунды от 1 до 3600") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = seconds == null)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf(60, 90, 120).forEach { n -> TextButton({ input = n.toString() }) { Text(n.clock()) } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Старт после выполненного подхода", Modifier.weight(1f))
                        Switch(auto, { auto = it; prefs.edit().putBoolean("auto", it).apply(); if (it) permission() })
                    }
                    Text("При автостарте время из шаблона имеет приоритет. Изменение интервала действует со следующего старта.",
                        style = MaterialTheme.typography.bodySmall)
                    if (!enabled) {
                        Text("Для сигнала в фоне включи уведомления.")
                        TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Настроить уведомления") }
                    }
                    if (!exact && Build.VERSION.SDK_INT >= 31) {
                        Text("Без разрешения на точные сигналы Android может задержать уведомление в фоне.")
                        TextButton({
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                            try { context.startActivity(intent) }
                            catch (_: android.content.ActivityNotFoundException) {
                                android.widget.Toast.makeText(context, "Открой настройки будильников и напоминаний телефона.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }) { Text("Точные сигналы") }
                    }
                }
            },
            confirmButton = { Button({
                duration = seconds ?: duration
                prefs.edit().putInt("seconds", duration).apply()
                open = false
            }, enabled = seconds != null) { Text("Готово") } })
    }
}

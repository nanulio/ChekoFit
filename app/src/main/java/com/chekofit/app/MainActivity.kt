package com.chekofit.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.chekofit.app.data.LocalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chekofit.app.data.Backup
import android.net.Uri
import kotlinx.coroutines.sync.withLock
import com.chekofit.app.data.SetDraft
import com.chekofit.app.data.WorkoutRepository
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class FitModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val retry = MutableStateFlow(0)
    var draft by mutableStateOf<SetDraft?>(null)
        private set
    var draftSaved by mutableStateOf(false)
        private set
    var closing by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
    var readFailed by mutableStateOf(false)
        private set
    private var revision = 0L
    private val writing = kotlinx.coroutines.sync.Mutex()
    private val pending = mutableSetOf<String>()

    val theme = flow {
        retry.collect {
            try {
                store.initialize()
                draft = store.workouts.draft()
                draftSaved = draft != null
                emitAll(store.theme)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { emit("ERROR") }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "LOADING")
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val sessions by lazy {
        retry.flatMapLatest {
            store.workouts.entries.catch { e ->
                android.util.Log.e("ChekoFit", "Workout read failed", e)
                readFailed = true
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val plans by lazy {
        retry.flatMapLatest {
            store.workouts.templates.catch { e ->
                android.util.Log.e("ChekoFit", "Template read failed", e)
                readFailed = true
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val programs by lazy {
        retry.flatMapLatest {
            store.workouts.programs.catch { e ->
                android.util.Log.e("ChekoFit", "Program read failed", e)
                readFailed = true
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val measurements by lazy {
        retry.flatMapLatest {
            store.body.entries.catch { e ->
                android.util.Log.e("ChekoFit", "Measurement read failed", e)
                readFailed = true
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun updateBody(done: () -> Unit, block: suspend com.chekofit.app.data.BodyRepository.() -> Unit) {
        record(done, key = "body") { store.body.block() }
    }

    fun beginRest(move: com.chekofit.app.data.WorkoutExercise) = autoRest(getApplication(), move)
    fun endRest() = RestTimer.reset(getApplication())

    var generation by mutableStateOf(0)
        private set
    var backupBusy by mutableStateOf(false)
        private set
    var backupMessage by mutableStateOf<String?>(null)
    var preview by mutableStateOf<String?>(null)
        private set
    private var checkedCopy: ByteArray? = null

    fun dropPreview() { preview = null; checkedCopy = null }

    private fun backupJob(error: String, block: suspend () -> Unit) {
        if (backupBusy) return
        backupBusy = true
        viewModelScope.launch {
            try { writing.withLock { block() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                android.util.Log.e("ChekoFit", "Backup error", e)
                backupMessage = error
                dropPreview()
            } finally { backupBusy = false }
        }
    }

    fun exportDiary(uri: Uri) = backupJob("Не удалось записать файл. Проверь свободное место и доступ к папке.") {
        withContext(Dispatchers.IO) {
            val bytes = store.backup.export()
            val resolver = getApplication<Application>().contentResolver
            requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        }
        backupMessage = "Копия дневника сохранена."
    }

    fun inspectDiary(uri: Uri) = backupJob("Файл повреждён, недоступен или не подходит. Максимальный размер 8 МБ.") {
        val bytes = withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            requireNotNull(resolver.openInputStream(uri)).use { stream ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val size = stream.read(buffer)
                    if (size < 0) break
                    require(output.size() + size <= Backup.MAX_BYTES)
                    output.write(buffer, 0, size)
                }
                output.toByteArray()
            }
        }
        val summary = store.backup.preview(bytes)
        checkedCopy = bytes
        preview = summary
    }

    fun restoreDiary() = backupJob("Не удалось открыть восстановленный дневник. Проверь файл и свободное место.") {
        store.backup.restore(requireNotNull(checkedCopy))
        dropPreview()
        endRest()
        store.initialize()
        draft = store.workouts.draft()
        draftSaved = draft != null
        generation++
        backupMessage = "Дневник восстановлен."
    }

    fun retryReading() {
        readFailed = false
        retry.value++
    }

    fun stage(value: SetDraft) {
        if (closing) return
        draft = value
        draftSaved = false
        val ticket = ++revision
        record({
            if (ticket == revision) draftSaved = true
        }) {
            if (ticket == revision) writeDraft(value)
        }
    }

    fun closeDraft(rest: com.chekofit.app.data.WorkoutExercise? = null, action: suspend WorkoutRepository.() -> Unit) {
        if (closing) return
        closing = true
        record({
            draft = null
            draftSaved = false
            closing = false
            if (rest != null) beginRest(rest)
        }, key = "editor", action = action)
    }

    fun record(done: () -> Unit = {}, key: String? = null, action: suspend WorkoutRepository.() -> Unit) {
        if (key != null && !pending.add(key)) return
        viewModelScope.launch {
            try {
                writing.withLock { store.workouts.action() }
                done()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (key == "editor") closing = false
                android.util.Log.e("ChekoFit", "Workout save failed", e)
                failure = "Изменения не сохранены. Проверь свободное место и повтори действие."
            } finally {
                if (key != null) pending.remove(key)
            }
        }
    }

    val exercises by lazy { store.catalog.entries }
    fun change(block: suspend com.chekofit.app.data.ExerciseRepository.() -> Unit) {
        viewModelScope.launch {
            try { store.catalog.block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                android.widget.Toast.makeText(getApplication<Application>(), "Не удалось сохранить изменение", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun reload() { retry.value++ }
    fun select(value: String) {
        viewModelScope.launch {
            try { store.setTheme(value) }
            catch (_: java.io.IOException) {
                android.widget.Toast.makeText(getApplication<Application>(), "Не удалось сохранить тему", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<FitModel>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme by model.theme.collectAsStateWithLifecycle()
            when (theme) {
                "LOADING", "ERROR" -> Surface(Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        if (theme == "LOADING") CircularProgressIndicator()
                        else Button(onClick = model::reload) { Text("Не удалось открыть дневник. Повторить") }
                    }
                }
                else -> {
                    androidx.compose.runtime.key(model.generation) { Forest(theme, model::select, model) }

                    if (model.readFailed || model.failure != null) {
                        val read = model.readFailed
                        AlertDialog(onDismissRequest = { if (!read) model.failure = null },
                            title = { Text(if (read) "Не удалось открыть тренировки" else "Ошибка записи") },
                            text = { Text(if (read) "Повтори чтение данных." else model.failure.orEmpty()) },
                            confirmButton = { TextButton({
                                if (read) model.retryReading() else {
                                    model.failure = null
                                    if (!model.draftSaved) model.draft?.let(model::stage)
                                }
                            }) { Text(if (read) "Повторить" else "Понятно") } })
                    }
                }
            }
        }
    }
}

package app.habitlog

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import app.habitlog.data.LocalBackup
import app.habitlog.data.LogRepository
import app.habitlog.data.LogSnapshot
import app.habitlog.data.TaskCategory
import app.habitlog.model.AppAccent
import app.habitlog.model.AppAppearance
import app.habitlog.model.ThemeMode
import app.habitlog.model.isSystemDark
import app.habitlog.model.today
import app.habitlog.system.DeviceFeatures
import app.habitlog.ui.PivotApp
import app.habitlog.ui.PivotTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var model: LogViewModel
    private var darkChrome = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(transparent, transparent)
        model = ViewModelProvider(this)[LogViewModel::class.java]
        setBarIcons(model.appearance.value.mode.isDark(isSystemDark()))
        if (savedInstanceState == null) openFromIntent(intent)
        setContent {
            val appearance by model.appearance.collectAsStateWithLifecycle()
            val dark = appearance.mode.isDark(isSystemInDarkTheme())
            SideEffect { setBarIcons(dark) }
            PivotTheme(dark, appearance.accent) {
                PivotApp(model, appearance, dark)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    model.now.value = today()
                    delay(5_000)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::model.isInitialized) {
            model.now.value = today()
            model.refreshDevice()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setBarIcons(darkChrome)
    }

    private fun setBarIcons(dark: Boolean) {
        darkChrome = dark
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    private fun openFromIntent(intent: Intent) {
        val habitId = intent.getLongExtra(OPEN_HABIT, 0)
        if (habitId > 0) model.requestedHabit.value = habitId
    }

    companion object {
        const val OPEN_HABIT = "app.habitlog.OPEN_HABIT"
    }
}

sealed interface FeedbackAction {
    data class AddHabitNote(val habitId: Long, val day: Long) : FeedbackAction
    data class ReopenTask(val taskId: Long) : FeedbackAction
}

data class Feedback(val text: String, val action: FeedbackAction? = null)

class LogViewModel(private val application: Application) : AndroidViewModel(application) {
    private val repository = LogRepository(application)
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val now = MutableStateFlow(today())
    private val selectedAppearance = MutableStateFlow(AppAppearance.load(application))
    val appearance = selectedAppearance.asStateFlow()
    private val taskPreferences = application.getSharedPreferences("task_view", Application.MODE_PRIVATE)
    private val completedVisibility = MutableStateFlow(taskPreferences.getBoolean("show_completed", true))
    val showCompletedTasks = completedVisibility.asStateFlow()
    val requestedHabit = MutableStateFlow<Long?>(null)
    val pendingBackup = MutableStateFlow<LogSnapshot?>(null)
    private val messageChannel = Channel<Feedback>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    fun write(message: String? = null, operation: suspend LogRepository.() -> Unit) {
        launch("Couldn’t save that change.") {
            repository.operation()
            message?.let { messageChannel.send(Feedback(it)) }
            updateDevice()
        }
    }

    fun checkIn(id: Long, name: String, day: Long) = launch("Couldn’t save the check-in.") {
        if (day != today()) {
            now.value = today()
            return@launch
        }
        if (repository.quickCheckIn(id, day)) {
            messageChannel.send(Feedback("$name checked in", FeedbackAction.AddHabitNote(id, day)))
        }
        updateDevice()
    }

    fun setShowCompletedTasks(show: Boolean) {
        taskPreferences.edit { putBoolean("show_completed", show) }
        completedVisibility.value = show
    }

    fun setTaskCompleted(id: Long, completed: Boolean) = launch("Couldn’t update the task.") {
        if (repository.setTaskCompleted(id, completed) && completed && !completedVisibility.value) {
            messageChannel.send(Feedback("Task completed", FeedbackAction.ReopenTask(id)))
        }
    }

    fun saveTaskCategory(id: Long?, name: String, onResult: (TaskCategory?) -> Unit) =
        launch("Couldn’t save the category.", onFailure = { onResult(null) }) {
            onResult(repository.saveTaskCategory(id, name))
        }

    fun message(text: String) {
        messageChannel.trySend(Feedback(text))
    }

    fun export(uri: Uri) = launch("Couldn’t write the backup file.") {
        LocalBackup.write(application, uri, repository.snapshot())
        messageChannel.send(Feedback("Backup saved"))
    }

    fun previewBackup(uri: Uri) = launch("That file isn’t a valid Pivot backup.") {
        pendingBackup.value = LocalBackup.read(application, uri)
    }

    fun restore() {
        val snapshot = pendingBackup.value ?: return
        pendingBackup.value = null
        write("Backup restored") { restore(snapshot) }
    }

    fun selectMode(mode: ThemeMode) = updateAppearance(appearance.value.copy(mode = mode))

    fun selectAccent(accent: AppAccent) = updateAppearance(appearance.value.copy(accent = accent))

    private fun updateAppearance(appearance: AppAppearance) {
        if (selectedAppearance.value == appearance) return
        appearance.save(application)
        selectedAppearance.value = appearance
        refreshDevice()
    }

    fun refreshDevice() {
        viewModelScope.launch { updateDevice() }
    }

    private suspend fun updateDevice() {
        try {
            DeviceFeatures.refresh(application)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("Pivot", "Unable to refresh Android device features", error)
        }
    }

    private fun launch(failureText: String, onFailure: (() -> Unit)? = null, operation: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("Pivot", failureText, error)
                if (onFailure == null) messageChannel.send(Feedback(failureText)) else onFailure()
            }
        }
    }
}

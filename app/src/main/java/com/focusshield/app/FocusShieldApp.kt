package com.focusshield.app

import android.app.Application
import com.focusshield.app.core.data.BlockRepository
import com.focusshield.app.core.data.FocusDatabase
import com.focusshield.app.core.data.QuickActionsStore
import com.focusshield.app.core.data.TakeBreakStore
import com.focusshield.app.engine.UsageMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FocusTimerState(
    val isRunning: Boolean = false,
    val totalSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val linkedProfileId: Long? = null
)

class FocusTimerController(private val repository: BlockRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(FocusTimerState())
    val state: StateFlow<FocusTimerState> = _state.asStateFlow()

    fun start(durationMinutes: Int, profileId: Long?) {
        tickerJob?.cancel()
        val total = durationMinutes * 60
        _state.value = FocusTimerState(
            isRunning = true,
            totalSeconds = total,
            remainingSeconds = total,
            linkedProfileId = profileId
        )
        scope.launch {
            if (profileId != null) {
                repository.setProfileEnabled(profileId, true)
            }
        }
        tickerJob = scope.launch {
            while (_state.value.remainingSeconds > 0 && _state.value.isRunning) {
                delay(1_000L)
                val next = _state.value.remainingSeconds - 1
                _state.value = _state.value.copy(remainingSeconds = next)
            }
            if (_state.value.remainingSeconds == 0) {
                stop()
            }
        }
    }

    fun stop() {
        tickerJob?.cancel()
        val linkedId = _state.value.linkedProfileId
        _state.value = _state.value.copy(isRunning = false, remainingSeconds = _state.value.totalSeconds)
        if (linkedId != null) {
            scope.launch {
                repository.setProfileEnabled(linkedId, false)
            }
        }
    }
}

class AppContainer(application: Application) {
    val database: FocusDatabase = FocusDatabase.getInstance(application)
    val repository: BlockRepository = BlockRepository(database)
    val takeBreakStore: TakeBreakStore = TakeBreakStore(application)
    val quickActionsStore: QuickActionsStore = QuickActionsStore(application)
    val usageMonitor: UsageMonitor = UsageMonitor(application)
    val focusTimer: FocusTimerController = FocusTimerController(repository)
}

class FocusShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

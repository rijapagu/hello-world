package com.dailystrength.presentation.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dailystrength.domain.avatar.AvatarStageCalculator
import com.dailystrength.domain.model.ExerciseCategory
import com.dailystrength.domain.model.MuscleGroup
import com.dailystrength.domain.repository.ExerciseRepository
import com.dailystrength.domain.repository.StreakRepository
import com.dailystrength.domain.repository.WorkoutRepository
import com.dailystrength.domain.streak.StreakCalculator
import com.dailystrength.domain.usecase.CompleteWorkoutUseCase
import com.dailystrength.domain.util.DateProvider
import com.dailystrength.presentation.navigation.Routes
import com.dailystrength.widget.WidgetUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A single exercise as presented during execution. */
data class WorkoutItemUi(
    val workoutExerciseId: Long,
    val exerciseId: String,
    val category: ExerciseCategory?,
    val targetMuscles: Set<MuscleGroup>,
    val name: String,
    val instructions: List<String>,
    val commonMistakes: List<String>,
    val targetSets: Int,
    val targetReps: Int?,
    val targetHoldSeconds: Int?,
    val restSeconds: Int,
)

data class WorkoutUiState(
    val loading: Boolean = true,
    val items: List<WorkoutItemUi> = emptyList(),
    val currentIndex: Int = 0,
    val currentSet: Int = 1,
    val repInput: Int = 0,
    val resting: Boolean = false,
    val restLeft: Int = 0,
    /** Seconds left in the current isometric hold; null for rep-based exercises. */
    val holdLeft: Int? = null,
    val holdRunning: Boolean = false,
    val finishing: Boolean = false,
    /** "Get ready" preview of the upcoming exercise, shown before its first set. */
    val intro: Boolean = false,
    val introLeft: Int = 0,
    /** Current streak, shown during the workout to keep the goal in sight. */
    val streak: Int = 0,
    /** Avatar muscularity 0..1 from the evolution stage; drives how strong the coach looks. */
    val muscle: Float = 0.3f,
) {
    val current: WorkoutItemUi? get() = items.getOrNull(currentIndex)
    val totalExercises: Int get() = items.size
    val holdDone: Boolean get() = holdLeft == 0
}

sealed interface WorkoutEvent {
    data class Finished(val currentStreak: Int) : WorkoutEvent
}

@HiltViewModel
class WorkoutViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workoutRepository: WorkoutRepository,
    private val exerciseRepository: ExerciseRepository,
    private val streakRepository: StreakRepository,
    private val dateProvider: DateProvider,
    private val completeWorkout: CompleteWorkoutUseCase,
    private val widgetUpdater: WidgetUpdater,
) : ViewModel() {

    private val workoutId: Long = checkNotNull(savedStateHandle[Routes.ARG_WORKOUT_ID])

    private val _uiState = MutableStateFlow(WorkoutUiState())
    val uiState: StateFlow<WorkoutUiState> = _uiState.asStateFlow()

    private val _events = Channel<WorkoutEvent>(Channel.BUFFERED)
    val events: Flow<WorkoutEvent> = _events.receiveAsFlow()

    private var restJob: Job? = null
    private var holdJob: Job? = null
    private var introJob: Job? = null
    private var introPending = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val streak = StreakCalculator.reconcile(streakRepository.getStreak(), dateProvider.todayEpochDay())
        val muscle = AvatarStageCalculator.stageFor(streak).definition

        val workout = workoutRepository.getWorkout(workoutId)
        if (workout == null) {
            _uiState.update { it.copy(loading = false, streak = streak.currentStreak, muscle = muscle) }
            return
        }
        val library = exerciseRepository.getAll().associateBy { it.id }
        val items = workout.exercises.map { we ->
            val exercise = library[we.exerciseId]
            WorkoutItemUi(
                workoutExerciseId = we.id,
                exerciseId = we.exerciseId,
                category = exercise?.category,
                targetMuscles = exercise?.targetMuscles ?: emptySet(),
                name = exercise?.name ?: we.exerciseId,
                instructions = exercise?.instructions ?: emptyList(),
                commonMistakes = exercise?.commonMistakes ?: emptyList(),
                targetSets = we.targetSets,
                targetReps = we.targetReps,
                targetHoldSeconds = we.targetHoldSeconds,
                restSeconds = we.restSeconds,
            )
        }
        val first = items.firstOrNull()
        _uiState.update {
            it.copy(
                loading = false,
                items = items,
                repInput = first?.targetReps ?: 0,
                holdLeft = first?.targetHoldSeconds,
                streak = streak.currentStreak,
                muscle = muscle,
            )
        }
        if (items.isNotEmpty()) startIntro(FIRST_INTRO_SECONDS)
    }

    /** Shows the upcoming exercise (demo, cues, mistakes) with a short countdown before the set. */
    private fun startIntro(seconds: Int) {
        introJob?.cancel()
        _uiState.update { it.copy(intro = true, introLeft = seconds) }
        introJob = viewModelScope.launch {
            var left = seconds
            while (left > 0) {
                delay(1000)
                left--
                _uiState.update { it.copy(introLeft = left) }
            }
            _uiState.update { it.copy(intro = false) }
        }
    }

    /** Skips the remaining "get ready" countdown. */
    fun startNow() {
        introJob?.cancel()
        _uiState.update { it.copy(intro = false, introLeft = 0) }
    }

    fun increment() = _uiState.update { it.copy(repInput = (it.repInput + 1).coerceAtMost(99)) }
    fun decrement() = _uiState.update { it.copy(repInput = (it.repInput - 1).coerceAtLeast(0)) }

    /** Starts or pauses the countdown for an isometric hold (plank, hang, wall sit…). */
    fun toggleHold() {
        val state = _uiState.value
        val left = state.holdLeft ?: return
        if (state.holdRunning) {
            holdJob?.cancel()
            _uiState.update { it.copy(holdRunning = false) }
            return
        }
        if (left <= 0) return
        _uiState.update { it.copy(holdRunning = true) }
        holdJob = viewModelScope.launch {
            var remaining = left
            while (remaining > 0) {
                delay(1000)
                remaining--
                _uiState.update { it.copy(holdLeft = remaining) }
            }
            _uiState.update { it.copy(holdRunning = false) }
        }
    }

    /** Logs the current set and advances the state machine (next set, rest, next exercise, or finish). */
    fun logCurrentSet() {
        val state = _uiState.value
        val item = state.current ?: return
        holdJob?.cancel()
        val target = item.targetHoldSeconds
        // Record the time actually held when the timer was used; otherwise trust the target.
        val held = target?.let { t -> state.holdLeft?.let { left -> (t - left).takeIf { it > 0 } } ?: t }
        val reps = if (target == null) state.repInput else null

        viewModelScope.launch {
            workoutRepository.logSet(
                workoutExerciseId = item.workoutExerciseId,
                setNumber = state.currentSet,
                reps = reps,
                holdSeconds = held,
            )
            advance(item)
        }
    }

    private fun advance(item: WorkoutItemUi) {
        val state = _uiState.value
        if (state.currentSet < item.targetSets) {
            _uiState.update {
                it.copy(currentSet = it.currentSet + 1, holdLeft = item.targetHoldSeconds, holdRunning = false)
            }
            startRest(item.restSeconds)
        } else {
            val nextIndex = state.currentIndex + 1
            if (nextIndex >= state.items.size) {
                finish()
            } else {
                val next = state.items[nextIndex]
                _uiState.update {
                    it.copy(
                        currentIndex = nextIndex,
                        currentSet = 1,
                        repInput = next.targetReps ?: 0,
                        holdLeft = next.targetHoldSeconds,
                        holdRunning = false,
                    )
                }
                introPending = true
                startRest(item.restSeconds)
            }
        }
    }

    private fun startRest(seconds: Int) {
        restJob?.cancel()
        if (seconds <= 0) {
            onRestDone()
            return
        }
        _uiState.update { it.copy(resting = true, restLeft = seconds) }
        restJob = viewModelScope.launch {
            var left = seconds
            while (left > 0) {
                delay(1000)
                left--
                _uiState.update { it.copy(restLeft = left) }
            }
            onRestDone()
        }
    }

    fun skipRest() {
        restJob?.cancel()
        onRestDone()
    }

    private fun onRestDone() {
        _uiState.update { it.copy(resting = false, restLeft = 0) }
        if (introPending) {
            introPending = false
            startIntro(NEXT_INTRO_SECONDS)
        }
    }

    private fun finish() {
        _uiState.update { it.copy(finishing = true) }
        viewModelScope.launch {
            val streak = completeWorkout(workoutId)
            widgetUpdater.updateAll()
            _events.send(WorkoutEvent.Finished(streak.currentStreak))
        }
    }

    override fun onCleared() {
        restJob?.cancel()
        holdJob?.cancel()
        introJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val FIRST_INTRO_SECONDS = 10
        const val NEXT_INTRO_SECONDS = 6
    }
}

package com.dailystrength.presentation.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.dailystrength.presentation.coach.CoachAnimation
import kotlinx.coroutines.flow.collectLatest

@Composable
fun WorkoutScreen(
    onFinished: (Int) -> Unit,
    viewModel: WorkoutViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(viewModel, lifecycleOwner) {
        viewModel.events.flowWithLifecycle(lifecycleOwner.lifecycle).collectLatest { event ->
            when (event) {
                is WorkoutEvent.Finished -> onFinished(event.currentStreak)
            }
        }
    }
    // A long buzz when an isometric hold reaches zero, so the user doesn't need to watch the screen.
    LaunchedEffect(state.holdDone) {
        if (state.holdDone) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        when {
            state.loading || state.finishing -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )
            state.current == null -> Text(
                "No hay entrenamiento para hoy.",
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.onBackground,
            )
            state.resting -> RestView(state = state, onSkip = viewModel::skipRest)
            state.intro -> IntroView(state = state, onStart = viewModel::startNow)
            else -> ExerciseView(
                state = state,
                onIncrement = viewModel::increment,
                onDecrement = viewModel::decrement,
                onToggleHold = viewModel::toggleHold,
                onLog = viewModel::logCurrentSet,
            )
        }
    }
}

@Composable
private fun Header(state: WorkoutUiState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { (state.currentIndex + 1).toFloat() / state.totalExercises.coerceAtLeast(1) },
            modifier = Modifier.weight(1f).height(6.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(12.dp))
        StreakChip(state.streak)
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Ejercicio ${state.currentIndex + 1}/${state.totalExercises}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
    )
}

@Composable
private fun StreakChip(streak: Int) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = "Racha de $streak días" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🔥", fontSize = 16.sp)
        Spacer(Modifier.width(4.dp))
        Text("$streak", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 16.sp)
    }
}

@Composable
private fun ExerciseView(
    state: WorkoutUiState,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onToggleHold: () -> Unit,
    onLog: () -> Unit,
) {
    val item = state.current ?: return
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(state)

        Spacer(Modifier.height(8.dp))
        Text(
            item.name,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            "Serie ${state.currentSet} de ${item.targetSets}",
            color = MaterialTheme.colorScheme.secondary,
            fontWeight = FontWeight.Bold,
        )

        Spacer(Modifier.height(12.dp))
        // The coach demonstrates the movement: start position → movement → end position, looping.
        CoachAnimation(
            exerciseId = item.exerciseId,
            category = item.category,
            targetMuscles = item.targetMuscles,
            muscle = state.muscle,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp))
                .padding(12.dp),
        )
        Spacer(Modifier.height(16.dp))

        if (item.targetHoldSeconds != null) {
            HoldTimer(left = state.holdLeft ?: item.targetHoldSeconds, running = state.holdRunning, onToggle = onToggleHold)
        } else {
            RepCounter(reps = state.repInput, onIncrement = onIncrement, onDecrement = onDecrement, target = item.targetReps)
        }

        if (item.instructions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                item.instructions.first(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onLog,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Text("Registrar serie", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun RepCounter(reps: Int, onIncrement: () -> Unit, onDecrement: () -> Unit, target: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        RoundButton("−", "Quitar repetición", onDecrement)
        Spacer(Modifier.width(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$reps", color = MaterialTheme.colorScheme.primary, fontSize = 56.sp, fontWeight = FontWeight.Black)
            Text(
                "reps" + (target?.let { " · objetivo $it" } ?: ""),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.width(24.dp))
        RoundButton("+", "Añadir repetición", onIncrement)
    }
}

@Composable
private fun RoundButton(label: String, contentDescription: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier
            .size(60.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(label, fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HoldTimer(left: Int, running: Boolean, onToggle: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$left s", color = MaterialTheme.colorScheme.primary, fontSize = 56.sp, fontWeight = FontWeight.Black)
        when {
            left == 0 -> Text(
                "¡Bien! Registra la serie",
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold,
            )
            else -> OutlinedButton(onClick = onToggle) {
                Text(if (running) "⏸  Pausar" else "▶  Iniciar cuenta atrás")
            }
        }
    }
}

@Composable
private fun RestView(state: WorkoutUiState, onSkip: () -> Unit) {
    val next = state.current
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(state)
        Spacer(Modifier.height(16.dp))
        Text("Descanso", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        Text("${state.restLeft}", color = MaterialTheme.colorScheme.primary, fontSize = 80.sp, fontWeight = FontWeight.Black)
        if (next != null) {
            Text(
                "Siguiente: ${next.name} · Serie ${state.currentSet} de ${next.targetSets}",
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            CoachAnimation(
                exerciseId = next.exerciseId,
                category = next.category,
                targetMuscles = next.targetMuscles,
                muscle = state.muscle,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp))
                    .padding(12.dp),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Saltar descanso")
        }
    }
}

/** "Prepárate": watch the movement and read the key cues before doing it. */
@Composable
private fun IntroView(state: WorkoutUiState, onStart: () -> Unit) {
    val item = state.current ?: return
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(state)
        Spacer(Modifier.height(8.dp))
        Text("PREPÁRATE", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Black, fontSize = 13.sp)
        Text(
            item.name,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        val target = item.targetHoldSeconds?.let { "$it s" } ?: item.targetReps?.let { "$it reps" } ?: ""
        Text(
            "${item.targetSets} series × $target",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(10.dp))
        CoachAnimation(
            exerciseId = item.exerciseId,
            category = item.category,
            targetMuscles = item.targetMuscles,
            muscle = state.muscle,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp))
                .padding(12.dp),
        )
        Spacer(Modifier.height(10.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            item.instructions.take(3).forEachIndexed { i, step ->
                Text(
                    "${i + 1}. $step",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.commonMistakes.take(2).forEach { mistake ->
                Text(
                    "✕ Evita: $mistake",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Text("Empezar ya  ·  ${state.introLeft}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

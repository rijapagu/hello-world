package com.dailystrength.presentation.coach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dailystrength.domain.model.ExerciseCategory
import com.dailystrength.domain.model.MuscleGroup

/**
 * The exercise demonstration shown everywhere (workout, "prepárate", rest preview, library):
 * the realistic 3D coach when the exercise has a clip, otherwise — or if 3D fails to load — the
 * anatomical 2D coach. Nunca cero: there is always a working demonstration.
 */
@Composable
fun ExerciseDemo(
    exerciseId: String?,
    category: ExerciseCategory?,
    modifier: Modifier = Modifier,
    targetMuscles: Set<MuscleGroup> = emptySet(),
    muscle: Float = 0.3f,
    playing: Boolean = true,
) {
    val clip = Coach3dLibrary.clipFor(exerciseId)
    var failed3d by remember(exerciseId) { mutableStateOf(false) }
    if (clip != null && !failed3d) {
        Coach3dView(clip = clip, modifier = modifier, playing = playing, onFailed = { failed3d = true })
    } else {
        CoachAnimation(
            exerciseId = exerciseId,
            category = category,
            targetMuscles = targetMuscles,
            muscle = muscle,
            playing = playing,
            modifier = modifier,
        )
    }
}

package com.dailystrength.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import com.dailystrength.domain.model.ExerciseCategory
import com.dailystrength.domain.model.MuscleGroup
import com.dailystrength.presentation.coach.ExerciseDemo
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Renders the demonstration animation for an exercise.
 *
 * Shows the animated coach performing the exercise (start → movement → end, looping) with its
 * equipment. When [animationRef] points to a real glTF/glb asset it renders that model in interactive
 * 3D instead (SceneView/Filament: rotate, zoom, replay). See ARCHITECTURE.md §11.
 */
@Composable
fun ExerciseAnimationPlayer(
    animationRef: String?,
    modifier: Modifier = Modifier,
    exerciseId: String? = null,
    category: ExerciseCategory? = null,
    targetMuscles: Set<MuscleGroup> = emptySet(),
) {
    // `replayKey` restarts the looping transition when the user taps replay.
    var replayKey by remember { mutableIntStateOf(0) }

    // A real glTF/glb asset (URL or .glb path) renders in interactive 3D; otherwise we fall back to
    // our own demo: the realistic 3D coach when the exercise has a clip, else the anatomical 2D coach.
    val is3d = animationRef != null &&
        (animationRef.startsWith("http") || animationRef.endsWith(".glb"))

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (is3d) {
            Model3dView(
                modelUrl = animationRef!!,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                replayKey = replayKey,
            )
        } else {
            // Restart the coach loop on replay by keying it on replayKey.
            key(replayKey) {
                ExerciseDemo(
                    exerciseId = exerciseId,
                    category = category,
                    targetMuscles = targetMuscles,
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            IconButton(onClick = { replayKey++ }) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Repetir animación",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Text(
            text = "Demostración",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        )
    }
}

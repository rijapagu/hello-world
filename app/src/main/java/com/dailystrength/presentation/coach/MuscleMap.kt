package com.dailystrength.presentation.coach

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.dailystrength.R
import com.dailystrength.domain.model.MuscleGroup

/**
 * Hologram muscle map (front + back) with the exercise's target muscles glowing white.
 * Assets are rendered from the same CC0 athlete as the 3D coach (tools/coach3d/muscle_map.py):
 * a base outline per view plus one soft alpha mask per [MuscleGroup].
 */
@Composable
fun MuscleMap(targetMuscles: Set<MuscleGroup>, modifier: Modifier = Modifier) {
    val groups = if (MuscleGroup.FULL_BODY in targetMuscles) MuscleMapAssets.drawn else targetMuscles - MuscleGroup.FULL_BODY
    val pulse by rememberInfiniteTransition(label = "muscle-pulse").animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Row(modifier) {
        MapView(front = true, groups = groups, pulse = pulse, modifier = Modifier.weight(1f))
        MapView(front = false, groups = groups, pulse = pulse, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MapView(front: Boolean, groups: Set<MuscleGroup>, pulse: Float, modifier: Modifier) {
    Box(modifier) {
        Image(
            painter = painterResource(if (front) R.drawable.map_base_front else R.drawable.map_base_back),
            contentDescription = null,
            colorFilter = ColorFilter.tint(HoloBlue),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        groups.forEach { group ->
            val res = MuscleMapAssets.mask(group, front) ?: return@forEach
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Image( // soft glow halo (RenderEffect blur needs Android 12+)
                    painter = painterResource(res),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(HotWhite.copy(alpha = 0.9f * pulse)),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().blur(6.dp),
                )
            }
            Image(
                painter = painterResource(res),
                contentDescription = null,
                colorFilter = ColorFilter.tint(HotWhite.copy(alpha = pulse)),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** MuscleGroup → mask drawable per view. HIPS/ANKLES etc. are drawn where they are visible. */
internal object MuscleMapAssets {

    @DrawableRes
    fun mask(group: MuscleGroup, front: Boolean): Int? = when (group) {
        MuscleGroup.LATS -> if (front) R.drawable.map_lats_front else R.drawable.map_lats_back
        MuscleGroup.BICEPS -> if (front) R.drawable.map_biceps_front else R.drawable.map_biceps_back
        MuscleGroup.FOREARMS -> if (front) R.drawable.map_forearms_front else R.drawable.map_forearms_back
        MuscleGroup.UPPER_BACK -> if (front) R.drawable.map_upper_back_front else R.drawable.map_upper_back_back
        MuscleGroup.REAR_DELTS -> if (front) R.drawable.map_rear_delts_front else R.drawable.map_rear_delts_back
        MuscleGroup.CHEST -> if (front) R.drawable.map_chest_front else R.drawable.map_chest_back
        MuscleGroup.TRICEPS -> if (front) R.drawable.map_triceps_front else R.drawable.map_triceps_back
        MuscleGroup.FRONT_DELTS -> if (front) R.drawable.map_front_delts_front else R.drawable.map_front_delts_back
        MuscleGroup.SHOULDERS -> if (front) R.drawable.map_shoulders_front else R.drawable.map_shoulders_back
        MuscleGroup.QUADS -> if (front) R.drawable.map_quads_front else R.drawable.map_quads_back
        MuscleGroup.HAMSTRINGS -> if (front) R.drawable.map_hamstrings_front else R.drawable.map_hamstrings_back
        MuscleGroup.GLUTES -> if (front) R.drawable.map_glutes_front else R.drawable.map_glutes_back
        MuscleGroup.CALVES -> if (front) R.drawable.map_calves_front else R.drawable.map_calves_back
        MuscleGroup.ABS -> if (front) R.drawable.map_abs_front else R.drawable.map_abs_back
        MuscleGroup.OBLIQUES -> if (front) R.drawable.map_obliques_front else R.drawable.map_obliques_back
        MuscleGroup.LOWER_BACK -> if (front) R.drawable.map_lower_back_front else R.drawable.map_lower_back_back
        MuscleGroup.HIPS -> if (front) R.drawable.map_hips_front else R.drawable.map_hips_back
        MuscleGroup.ANKLES -> if (front) R.drawable.map_ankles_front else R.drawable.map_ankles_back
        MuscleGroup.FULL_BODY -> null
    }

    /** Every group that has its own mask (FULL_BODY lights all of them). */
    val drawn: Set<MuscleGroup> = MuscleGroup.entries.filter { it != MuscleGroup.FULL_BODY }.toSet()
}

private val HoloBlue = Color(0xFF2F7BFF)
private val HotWhite = Color(0xFFF2F7FF)

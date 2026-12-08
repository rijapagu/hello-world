package com.dailystrength.presentation.coach

import com.dailystrength.data.local.seed.ExerciseSeed
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CoachMovesTest {

    @Test
    fun `every library exercise has its own demonstration`() {
        ExerciseSeed.exercises.forEach { exercise ->
            assertNotSame(
                CoachMoves.idle,
                CoachMoves.sceneFor(exercise.id, null),
                "No coach animation for '${exercise.id}'",
            )
        }
    }

    @Test
    fun `limbs keep their real length through every animation`() {
        ExerciseSeed.exercises.map { CoachMoves.sceneFor(it.id, it.category) }.distinct().forEach { scene ->
            for (i in 0..40) {
                val s = scene.poseAt(scene.duration * i / 40).solve()
                s.points.forEach { assertTrue(it.x.isFinite() && it.y.isFinite()) }
                assertEquals(Body.UPPER_ARM, (s.elbowN - s.shoulder).length, 1e-3f)
                assertEquals(Body.UPPER_ARM, (s.elbowF - s.shoulder).length, 1e-3f)
                assertEquals(Body.THIGH, (s.kneeN - s.hip).length, 1e-3f)
                assertEquals(Body.THIGH, (s.kneeF - s.hip).length, 1e-3f)
                assertTrue((s.handN - s.elbowN).length <= Body.FOREARM + 1e-3f)
                assertTrue((s.ankleN - s.kneeN).length <= Body.SHIN + 1e-3f)
            }
        }
    }

    @Test
    fun `ik bends knees forward and elbows back`() {
        val (knee, _) = ik(P(0f, 0f), P(0f, 0.3f), Body.THIGH, Body.SHIN, -1f)
        assertTrue(knee.x > 0f, "knee should point forward (+x)")
        val (elbow, _) = ik(P(0f, 0f), P(0f, 0.2f), Body.UPPER_ARM, Body.FOREARM, 1f)
        assertTrue(elbow.x < 0f, "elbow should point backward (-x)")
    }
}

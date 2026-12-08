package com.dailystrength.presentation.coach

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry for the in-app animated coach.
 *
 * The world is a side view in normalized units: the floor is at `y = 1`, `y` grows downwards and the
 * figure (~0.9 tall when standing) faces `+x`. Poses are authored as a hip position, a torso angle and
 * hand/ankle *targets*; elbows and knees are solved with two-bone inverse kinematics, so limbs always
 * keep their real length and bend the anatomically correct way. That makes every movement read as a
 * real human body instead of a morphing stick figure.
 */
data class P(val x: Float, val y: Float) {
    operator fun plus(o: P) = P(x + o.x, y + o.y)
    operator fun minus(o: P) = P(x - o.x, y - o.y)
    operator fun times(s: Float) = P(x * s, y * s)
    val length: Float get() = sqrt(x * x + y * y)
}

fun p(x: Double, y: Double) = P(x.toFloat(), y.toFloat())

internal fun dir(deg: Float): P {
    val r = deg * (PI / 180.0)
    return P(cos(r).toFloat(), sin(r).toFloat())
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun lerp(a: P, b: P, t: Float) = P(lerp(a.x, b.x, t), lerp(a.y, b.y, t))

/** Interpolates angles along the shortest arc. */
internal fun lerpAngle(a: Float, b: Float, t: Float): Float {
    var d = (b - a) % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return a + d * t
}

/** Body segment lengths in world units. */
object Body {
    const val TORSO = 0.30f
    const val NECK = 0.085f
    const val HEAD_R = 0.058f
    const val UPPER_ARM = 0.15f
    const val FOREARM = 0.14f
    const val THIGH = 0.22f
    const val SHIN = 0.21f
    const val FOOT = 0.065f
}

/**
 * A keyframe pose. `N` limbs are the near side (closest to the viewer), `F` the far side; far limbs
 * default to a slightly offset copy of the near ones so the body has depth.
 *
 * Angles are degrees in screen space: 0 = +x (forward), 90 = down, -90 = up, 180 = backward.
 */
data class Pose(
    val hip: P,
    val torso: Float,
    val handN: P,
    val footN: P,
    val handF: P = handN + P(-0.025f, 0.004f),
    val footF: P = footN + P(-0.05f, 0f),
    /** Absolute head direction; null follows the torso. */
    val head: Float? = null,
    val toeN: Float = 0f,
    val toeF: Float = toeN,
) {
    fun lerpTo(o: Pose, t: Float): Pose {
        val h0 = head ?: torso
        val h1 = o.head ?: o.torso
        return Pose(
            hip = lerp(hip, o.hip, t),
            torso = lerpAngle(torso, o.torso, t),
            handN = lerp(handN, o.handN, t),
            footN = lerp(footN, o.footN, t),
            handF = lerp(handF, o.handF, t),
            footF = lerp(footF, o.footF, t),
            head = if (head == null && o.head == null) null else lerpAngle(h0, h1, t),
            toeN = lerpAngle(toeN, o.toeN, t),
            toeF = lerpAngle(toeF, o.toeF, t),
        )
    }

    fun solve(): Skeleton {
        val shoulder = hip + dir(torso) * Body.TORSO
        val headC = shoulder + dir(head ?: torso) * Body.NECK
        val (elbowN, wristN) = ik(shoulder, handN, Body.UPPER_ARM, Body.FOREARM, ARM_BEND)
        val (elbowF, wristF) = ik(shoulder, handF, Body.UPPER_ARM, Body.FOREARM, ARM_BEND)
        val (kneeN, ankleN) = ik(hip, footN, Body.THIGH, Body.SHIN, LEG_BEND)
        val (kneeF, ankleF) = ik(hip, footF, Body.THIGH, Body.SHIN, LEG_BEND)
        return Skeleton(
            hip = hip, shoulder = shoulder, head = headC,
            elbowN = elbowN, handN = wristN, elbowF = elbowF, handF = wristF,
            kneeN = kneeN, ankleN = ankleN, toeN = ankleN + dir(toeN) * Body.FOOT,
            kneeF = kneeF, ankleF = ankleF, toeF = ankleF + dir(toeF) * Body.FOOT,
        )
    }

    private companion object {
        // Elbows bend backwards/down, knees bend forwards (for a body facing +x).
        const val ARM_BEND = 1f
        const val LEG_BEND = -1f
    }
}

/** Solved joint positions for drawing. */
data class Skeleton(
    val hip: P, val shoulder: P, val head: P,
    val elbowN: P, val handN: P, val elbowF: P, val handF: P,
    val kneeN: P, val ankleN: P, val toeN: P,
    val kneeF: P, val ankleF: P, val toeF: P,
) {
    val points: List<P>
        get() = listOf(hip, shoulder, head, elbowN, handN, elbowF, handF, kneeN, ankleN, toeN, kneeF, ankleF, toeF)
}

/**
 * Two-bone IK. Returns (middle joint, end effector). If the target is out of reach the limb is fully
 * extended towards it; [bend] picks which side the middle joint folds to.
 */
internal fun ik(root: P, target: P, l1: Float, l2: Float, bend: Float): Pair<P, P> {
    val d = target - root
    val a = atan2(d.y, d.x)
    val dist = d.length.coerceIn(abs(l1 - l2) + 1e-3f, l1 + l2 - 1e-4f)
    val cosA = ((l1 * l1 + dist * dist - l2 * l2) / (2f * l1 * dist)).coerceIn(-1f, 1f)
    val alpha = acos(cosA)
    val ang = a + bend * alpha
    val joint = root + P(cos(ang), sin(ang)) * l1
    val end = root + P(cos(a), sin(a)) * dist
    return joint to end
}

/** A keyframe: move to [pose] in [move] seconds, then hold it for [hold] seconds. */
data class Key(val pose: Pose, val move: Float = 0.9f, val hold: Float = 0f)

/** Joints a prop can attach to. */
enum class Joint { HAND_N, KNEE_N }

/** Equipment and environment drawn around the coach. */
sealed interface Prop {
    /** Horizontal bar (pull-up bar, dip bars) with posts down to the floor. */
    data class Bar(val y: Float, val x1: Float, val x2: Float) : Prop
    data class Bench(val x1: Float, val x2: Float, val top: Float) : Prop
    data class Wall(val x: Float) : Prop
    data class Blocks(val x: Float, val top: Float) : Prop
    /** Ab wheel rolling under the hands. */
    data object Wheel : Prop
    data class Band(val anchor: P, val to: Joint) : Prop
    data class Roller(val center: P, val r: Float) : Prop
}

/** A looping exercise demonstration. */
data class Scene(val keys: List<Key>, val props: List<Prop> = emptyList()) {
    val duration: Float = keys.sumOf { (it.move + it.hold).toDouble() }.toFloat().coerceAtLeast(0.01f)

    /** Pose at time [t] (seconds), looping, with smooth easing between keyframes. */
    fun poseAt(t: Float): Pose {
        if (keys.size == 1) return keys[0].pose
        var time = t % duration
        for (i in keys.indices) {
            val key = keys[i]
            val prev = keys[(i - 1 + keys.size) % keys.size].pose
            if (time < key.move) return prev.lerpTo(key.pose, ease(time / key.move))
            time -= key.move
            if (time < key.hold) return key.pose
            time -= key.hold
        }
        return keys.last().pose
    }

    private fun ease(t: Float): Float = (0.5f - 0.5f * cos(PI.toFloat() * t.coerceIn(0f, 1f)))
}

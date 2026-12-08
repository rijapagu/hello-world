package com.dailystrength.presentation.coach

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.dailystrength.domain.model.ExerciseCategory

/**
 * The animated coach: a stylized athletic figure performing [exerciseId] in a loop, with the
 * equipment the movement needs (bar, dip bars, bench, wheel, band…). Muscles worked by the exercise's
 * [category] glow in the accent color. [muscle] (0..1, from the avatar's evolution stage) makes the
 * coach visibly more muscular as the user's streak grows — the coach *is* the user's avatar.
 *
 * Pure Compose + Canvas: works offline, no assets, no 3D engine.
 */
@Composable
fun CoachAnimation(
    exerciseId: String?,
    category: ExerciseCategory?,
    modifier: Modifier = Modifier,
    muscle: Float = 0.3f,
    playing: Boolean = true,
    scene: Scene? = null,
) {
    val activeScene = remember(exerciseId, category, scene) { scene ?: CoachMoves.sceneFor(exerciseId, category) }
    val frame = remember(activeScene) { activeScene.frame() }
    val highlight = remember(category) { highlightFor(category) }
    var time by remember(activeScene) { mutableFloatStateOf(0f) }

    LaunchedEffect(activeScene, playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }

    Canvas(modifier.semantics { contentDescription = "Demostración animada del ejercicio" }) {
        val pose = activeScene.poseAt(time)
        drawCoach(activeScene, pose.solve(), frame, highlight, muscle.coerceIn(0f, 1f))
    }
}

/** Body regions that can glow to show which muscles an exercise trains. */
private enum class Region { ARMS, TORSO, LEGS }

private fun highlightFor(category: ExerciseCategory?): Set<Region> = when (category) {
    ExerciseCategory.PUSH -> setOf(Region.ARMS, Region.TORSO)
    ExerciseCategory.PULL -> setOf(Region.ARMS, Region.TORSO)
    ExerciseCategory.LEGS -> setOf(Region.LEGS)
    ExerciseCategory.CORE -> setOf(Region.TORSO)
    else -> emptySet()
}

/** World-space bounds of a scene, used to frame the camera so the whole movement stays in view. */
private data class Frame(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

private fun Scene.frame(): Frame {
    var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = 1f
    fun include(p: P) {
        x0 = minOf(x0, p.x); x1 = maxOf(x1, p.x); y0 = minOf(y0, p.y); y1 = maxOf(y1, p.y)
    }
    // Sample the loop so in-between frames (arm circles, jumps) are framed too.
    val steps = 48
    for (i in 0..steps) poseAt(duration * i / steps).solve().points.forEach(::include)
    props.forEach { prop ->
        when (prop) {
            is Prop.Bar -> { include(P(prop.x1, prop.y)); include(P(prop.x2, prop.y)) }
            is Prop.Bench -> { include(P(prop.x1, prop.top)); include(P(prop.x2, prop.top)) }
            is Prop.Band -> include(prop.anchor)
            is Prop.Roller -> include(prop.center)
            else -> Unit
        }
    }
    val pad = 0.09f
    return Frame(x0 - pad, y0 - pad, x1 + pad, y1 + 0.035f)
}

private val Near = Color(0xFFE8EBF2)
private val Far = Color(0xFF7D8496)
private val GlowNear = Color(0xFFFF6A2C)
private val GlowFar = Color(0xFFA84A22)
private val Metal = Color(0xFF9AA3B5)
private val MetalDark = Color(0xFF5A6070)
private val Furniture = Color(0xFF3A3F4D)
private val Band = Color(0xFF35C77A)
private val FloorLine = Color(0xFF2E3240)

private fun DrawScope.drawCoach(scene: Scene, s: Skeleton, f: Frame, glow: Set<Region>, muscle: Float) {
    val scale = minOf(size.width / (f.x1 - f.x0), size.height / (f.y1 - f.y0))
    val ox = (size.width - (f.x1 - f.x0) * scale) / 2f
    val oy = (size.height - (f.y1 - f.y0) * scale) / 2f
    fun t(p: P) = Offset(ox + (p.x - f.x0) * scale, oy + (p.y - f.y0) * scale)
    fun w(units: Float) = units * scale

    // Muscularity grows with the avatar stage.
    val build = 0.86f + 0.34f * muscle

    // Floor + contact shadow.
    val floorY = t(P(0f, 1f)).y
    drawLine(FloorLine, Offset(0f, floorY), Offset(size.width, floorY), strokeWidth = w(0.008f))
    val shadowX = t(P((s.ankleN.x + s.hip.x) / 2f, 1f)).x
    drawOval(
        brush = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), Offset(shadowX, floorY), w(0.28f)),
        topLeft = Offset(shadowX - w(0.28f), floorY - w(0.03f)),
        size = Size(w(0.56f), w(0.06f)),
    )

    // Props behind the body.
    scene.props.forEach { prop ->
        when (prop) {
            is Prop.Bar -> {
                drawLine(MetalDark, t(P(prop.x1, prop.y)), t(P(prop.x1, 1f)), w(0.018f), StrokeCap.Round)
                drawLine(MetalDark, t(P(prop.x2, prop.y)), t(P(prop.x2, 1f)), w(0.018f), StrokeCap.Round)
                drawLine(Metal, t(P(prop.x1 - 0.02f, prop.y)), t(P(prop.x2 + 0.02f, prop.y)), w(0.024f), StrokeCap.Round)
            }
            is Prop.Bench -> {
                val tl = t(P(prop.x1, prop.top))
                drawRoundRect(Furniture, tl, Size(w(prop.x2 - prop.x1), w(0.05f)), CornerRadius(w(0.012f)))
                drawLine(Furniture, t(P(prop.x1 + 0.025f, prop.top)), t(P(prop.x1 + 0.025f, 1f)), w(0.02f))
                drawLine(Furniture, t(P(prop.x2 - 0.025f, prop.top)), t(P(prop.x2 - 0.025f, 1f)), w(0.02f))
            }
            is Prop.Wall -> drawRect(
                Color(0xFF232733),
                topLeft = Offset(t(P(prop.x - 0.05f, 0f)).x, 0f),
                size = Size(w(0.05f), floorY),
            )
            is Prop.Blocks -> drawRoundRect(
                Furniture, t(P(prop.x - 0.06f, prop.top)), Size(w(0.12f), floorY - t(P(0f, prop.top)).y), CornerRadius(w(0.01f)),
            )
            is Prop.Roller -> drawCircle(Color(0xFF3A6EA5), w(prop.r), t(prop.center))
            else -> Unit
        }
    }

    fun limb(a: P, b: P, width: Float, color: Color) =
        drawLine(color, t(a), t(b), strokeWidth = w(width), cap = StrokeCap.Round)

    val arms = Region.ARMS in glow
    val legs = Region.LEGS in glow
    val core = Region.TORSO in glow
    val armFar = if (arms) GlowFar else Far
    val armNear = if (arms) GlowNear else Near
    val legFar = if (legs) GlowFar else Far
    val legNear = if (legs) GlowNear else Near

    // Far side first (depth), then torso/head, then near side.
    limb(s.hip, s.kneeF, 0.085f * build, legFar)
    limb(s.kneeF, s.ankleF, 0.060f * build, legFar)
    limb(s.ankleF, s.toeF, 0.045f, Far)
    limb(s.shoulder, s.elbowF, 0.058f * build, armFar)
    limb(s.elbowF, s.handF, 0.048f * build, armFar)

    // Torso: tapered (narrow waist, broader chest) as two overlapping segments.
    val chest = P(s.hip.x + (s.shoulder.x - s.hip.x) * 0.62f, s.hip.y + (s.shoulder.y - s.hip.y) * 0.62f)
    limb(s.hip, chest, 0.105f * build, if (core) GlowNear else Near)
    limb(chest, s.shoulder, 0.132f * build, Near)
    if (core) limb(chest, s.shoulder, 0.07f * build, GlowNear)
    limb(s.shoulder, s.head, 0.045f, Near)
    drawCircle(Near, w(Body.HEAD_R), t(s.head))

    limb(s.hip, s.kneeN, 0.085f * build, legNear)
    limb(s.kneeN, s.ankleN, 0.060f * build, legNear)
    limb(s.ankleN, s.toeN, 0.045f, Near)
    limb(s.shoulder, s.elbowN, 0.058f * build, armNear)
    limb(s.elbowN, s.handN, 0.048f * build, armNear)

    // Props in front of the body.
    scene.props.forEach { prop ->
        when (prop) {
            is Prop.Wheel -> {
                val c = t(P(s.handN.x, s.handN.y + 0.035f))
                drawCircle(Metal, w(0.045f), c, style = Stroke(w(0.016f)))
                drawCircle(MetalDark, w(0.012f), c)
            }
            is Prop.Band -> {
                val end = when (prop.to) {
                    Joint.HAND_N -> s.handN
                    Joint.KNEE_N -> s.kneeN
                }
                drawLine(Band, t(prop.anchor), t(end), strokeWidth = w(0.012f), cap = StrokeCap.Round)
            }
            else -> Unit
        }
    }
}

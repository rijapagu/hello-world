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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.dailystrength.domain.model.ExerciseCategory
import com.dailystrength.domain.model.MuscleGroup
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The animated coach: an anatomically proportioned athlete (muscle-shaped limbs, profile face,
 * clothing, shading) performing [exerciseId] in a loop with the equipment it needs. The exact muscles
 * the exercise trains ([targetMuscles], or the [category]'s defaults) are tinted in the accent color,
 * so the user sees both *how* to move and *what* should work. [muscle] (0..1, from the avatar stage)
 * makes the coach visibly stronger as the streak grows — the coach *is* the user's avatar.
 *
 * Pure Compose + Canvas: works offline, no assets, no 3D engine.
 */
@Composable
fun CoachAnimation(
    exerciseId: String?,
    category: ExerciseCategory?,
    modifier: Modifier = Modifier,
    targetMuscles: Set<MuscleGroup> = emptySet(),
    muscle: Float = 0.3f,
    playing: Boolean = true,
    scene: Scene? = null,
) {
    val activeScene = remember(exerciseId, category, scene) { scene ?: CoachMoves.sceneFor(exerciseId, category) }
    val frame = remember(activeScene) { activeScene.frame() }
    val glow = remember(targetMuscles, category) { highlightFor(targetMuscles, category) }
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
        drawScene(activeScene, pose.solve(), frame, glow, 0.9f + 0.25f * muscle.coerceIn(0f, 1f))
    }
}

// ------------------------------------------------------------------------------------------------
// Muscles
// ------------------------------------------------------------------------------------------------

private enum class Hl { CHEST, LATS, BICEPS, TRICEPS, DELTS, FOREARMS, ABS, LOWBACK, GLUTES, QUADS, HAMS, CALVES }

private fun highlightFor(groups: Set<MuscleGroup>, category: ExerciseCategory?): Set<Hl> {
    val fromGroups = groups.flatMap { g ->
        when (g) {
            MuscleGroup.LATS, MuscleGroup.UPPER_BACK -> listOf(Hl.LATS)
            MuscleGroup.BICEPS -> listOf(Hl.BICEPS)
            MuscleGroup.FOREARMS -> listOf(Hl.FOREARMS)
            MuscleGroup.TRICEPS -> listOf(Hl.TRICEPS)
            MuscleGroup.CHEST -> listOf(Hl.CHEST)
            MuscleGroup.FRONT_DELTS, MuscleGroup.REAR_DELTS, MuscleGroup.SHOULDERS -> listOf(Hl.DELTS)
            MuscleGroup.QUADS -> listOf(Hl.QUADS)
            MuscleGroup.HAMSTRINGS -> listOf(Hl.HAMS)
            MuscleGroup.GLUTES -> listOf(Hl.GLUTES)
            MuscleGroup.CALVES -> listOf(Hl.CALVES)
            MuscleGroup.ABS, MuscleGroup.OBLIQUES -> listOf(Hl.ABS)
            MuscleGroup.LOWER_BACK -> listOf(Hl.LOWBACK)
            else -> emptyList()
        }
    }.toSet()
    if (fromGroups.isNotEmpty()) return fromGroups
    return when (category) {
        ExerciseCategory.PUSH -> setOf(Hl.CHEST, Hl.TRICEPS, Hl.DELTS)
        ExerciseCategory.PULL -> setOf(Hl.LATS, Hl.BICEPS)
        ExerciseCategory.LEGS -> setOf(Hl.QUADS, Hl.GLUTES)
        ExerciseCategory.CORE -> setOf(Hl.ABS)
        else -> emptySet()
    }
}

// ------------------------------------------------------------------------------------------------
// Anatomy: width profiles (t along the bone, front half-width, back half-width) in world units.
// "Front" is the anterior side for a body facing +x (quads, biceps, chest, abs).
// ------------------------------------------------------------------------------------------------

private class W(val t: Float, val f: Float, val b: Float)

private fun prof(vararg v: Float) = (v.indices step 3).map { W(v[it], v[it + 1], v[it + 2]) }

private val THIGH = prof(0f, .046f, .058f, .18f, .050f, .050f, .5f, .044f, .038f, .82f, .034f, .030f, 1f, .027f, .026f)
private val SHIN = prof(0f, .025f, .027f, .22f, .024f, .042f, .45f, .021f, .034f, .8f, .016f, .020f, 1f, .015f, .016f)
private val UPPER = prof(0f, .034f, .034f, .2f, .036f, .031f, .55f, .031f, .028f, 1f, .022f, .022f)
private val FORE = prof(0f, .024f, .025f, .25f, .027f, .025f, .7f, .019f, .018f, 1f, .015f, .014f)
private val TORSO = prof(
    0f, .050f, .062f, .14f, .047f, .060f, .32f, .043f, .045f, .5f, .048f, .044f,
    .68f, .062f, .051f, .83f, .064f, .054f, .94f, .052f, .050f, 1f, .036f, .042f,
)
private val NECK = prof(0f, .026f, .030f, 1f, .022f, .024f)
private val HAND = prof(0f, .016f, .016f, .6f, .018f, .017f, 1f, .011f, .012f)
private val FOOT = prof(-.35f, .024f, .010f, 0f, .026f, .010f, .55f, .018f, .010f, 1f, .010f, .010f)

private enum class Side { BOTH, FRONT, BACK }

/**
 * Closed contour of a body segment from [a] to [b] following a muscle profile, with rounded caps and
 * Catmull-Rom smoothing. [sign] selects which side is anterior (+1 limbs, -1 torso/neck/foot).
 */
private fun contour(
    a: P,
    b: P,
    profile: List<W>,
    sign: Float,
    scale: Float = 1f,
    from: Float = -1f,
    to: Float = 2f,
    side: Side = Side.BOTH,
    length: Float? = null,
): List<P> {
    val d = b - a
    val len0 = d.length.coerceAtLeast(1e-5f)
    val u = P(d.x / len0, d.y / len0)
    val len = length ?: len0
    val n = P(u.y * sign, -u.x * sign)
    val ws = profile.filter { it.t >= from - 1e-4f && it.t <= to + 1e-4f }.map {
        val f = it.f * scale
        val bk = it.b * scale
        when (side) {
            Side.BOTH -> W(it.t, f, bk)
            Side.FRONT -> W(it.t, f, -f * 0.05f)
            Side.BACK -> W(it.t, -bk * 0.05f, bk)
        }
    }
    fun at(t: Float, off: Float) = a + u * (len * t) + n * off
    val front = ws.map { at(it.t, it.f) }
    val back = ws.map { at(it.t, -it.b) }.reversed()

    fun cap(w: W, end: Boolean): List<P> {
        val c = at(w.t, (w.f - w.b) / 2f)
        val r = (w.f + w.b) / 2f
        val start = if (end) atan2(n.y, n.x) else atan2(-n.y, -n.x)
        val out = if (end) u else u * -1f
        val mid = start + (PI / 2).toFloat()
        val sgn = if (cos(mid) * out.x + sin(mid) * out.y > 0f) 1f else -1f
        return (1..7).map { k ->
            val ang = start + sgn * PI.toFloat() * k / 8f
            P(c.x + cos(ang) * r, c.y + sin(ang) * r)
        }
    }
    return catmull(front) + cap(ws.last(), true) + catmull(back) + cap(ws.first(), false)
}

private fun catmull(pts: List<P>, steps: Int = 5): List<P> {
    if (pts.size < 2) return pts
    val out = ArrayList<P>(pts.size * steps + 1)
    for (i in 0 until pts.size - 1) {
        val p0 = pts[maxOf(i - 1, 0)]
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = pts[minOf(i + 2, pts.size - 1)]
        for (k in 0 until steps) {
            val t = k.toFloat() / steps
            val t2 = t * t
            val t3 = t2 * t
            fun c(a: Float, b: Float, c: Float, d: Float) =
                0.5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
            out += P(c(p0.x, p1.x, p2.x, p3.x), c(p0.y, p1.y, p2.y, p3.y))
        }
    }
    out += pts.last()
    return out
}

private fun circle(c: P, r: Float, steps: Int = 28) =
    (0 until steps).map { i -> val a = 2 * PI.toFloat() * i / steps; P(c.x + cos(a) * r, c.y + sin(a) * r) }

// ------------------------------------------------------------------------------------------------
// Rendering
// ------------------------------------------------------------------------------------------------

private val Skin = Color(0xFFE0AC87)
private val Shirt = Color(0xFF3C4862)
private val Shorts = Color(0xFF242A38)
private val Shoe = Color(0xFFE1E4EB)
private val Hair = Color(0xFF2D2420)
private val Glow = Color(0xFFFF6A2C)
private val Contour = Color(0xFF0C0C10)
private val Metal = Color(0xFF9AA3B5)
private val MetalDark = Color(0xFF5A6070)
private val Furniture = Color(0xFF3A3F4D)
private val BandGreen = Color(0xFF35C77A)
private val FloorLine = Color(0xFF3A3F4F)

private fun Color.shade(k: Float) = Color(
    (red * k).coerceIn(0f, 1f), (green * k).coerceIn(0f, 1f), (blue * k).coerceIn(0f, 1f), alpha,
)

/** A filled body part. Shaded parts get a cylindrical gradient across their axis. */
private class Part(val pts: List<P>, val color: Color, val axisA: P? = null, val axisB: P? = null, val sign: Float = 1f)

/** World-space bounds of a scene, used to frame the camera so the whole movement stays in view. */
private data class Frame(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

private fun Scene.frame(): Frame {
    var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = 1f
    fun include(p: P) {
        x0 = minOf(x0, p.x); x1 = maxOf(x1, p.x); y0 = minOf(y0, p.y); y1 = maxOf(y1, p.y)
    }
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
    val pad = 0.11f
    return Frame(x0 - pad, y0 - pad, x1 + pad, y1 + 0.035f)
}

private fun DrawScope.drawScene(scene: Scene, s: Skeleton, f: Frame, glow: Set<Hl>, build: Float) {
    val scale = minOf(size.width / (f.x1 - f.x0), size.height / (f.y1 - f.y0))
    val ox = (size.width - (f.x1 - f.x0) * scale) / 2f
    val oy = (size.height - (f.y1 - f.y0) * scale) / 2f
    fun t(p: P) = Offset(ox + (p.x - f.x0) * scale, oy + (p.y - f.y0) * scale)
    fun w(units: Float) = units * scale

    fun path(pts: List<P>) = Path().apply {
        pts.forEachIndexed { i, p -> val o = t(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
        close()
    }

    /** Contour pass for the whole group, then fills: only the outer silhouette gets an edge. */
    fun group(parts: List<Part>) {
        val paths = parts.map { path(it.pts) }
        val edge = Stroke(width = w(0.012f), join = StrokeJoin.Round)
        paths.forEach { drawPath(it, Contour, style = edge) }
        parts.forEachIndexed { i, part ->
            val a = part.axisA
            val b = part.axisB
            if (a != null && b != null) {
                val d = b - a
                val len = d.length.coerceAtLeast(1e-5f)
                val n = P(d.y / len * part.sign, -d.x / len * part.sign)
                val mid = P((a.x + b.x) / 2, (a.y + b.y) / 2)
                drawPath(
                    paths[i],
                    Brush.linearGradient(
                        listOf(part.color.shade(1.14f), part.color, part.color.shade(0.72f)),
                        start = t(mid + n * 0.06f),
                        end = t(mid - n * 0.06f),
                    ),
                )
            } else {
                drawPath(paths[i], part.color)
            }
        }
    }

    // Floor + contact shadow.
    val floorY = t(P(0f, 1f)).y
    drawLine(FloorLine, Offset(0f, floorY), Offset(size.width, floorY), strokeWidth = w(0.006f))
    val shadowX = t(P((s.ankleN.x + s.hip.x) / 2f, 1f)).x
    drawOval(
        brush = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), Offset(shadowX, floorY), w(0.3f)),
        topLeft = Offset(shadowX - w(0.3f), floorY - w(0.03f)),
        size = Size(w(0.6f), w(0.06f)),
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
                drawRoundRect(Furniture, t(P(prop.x1, prop.top)), Size(w(prop.x2 - prop.x1), w(0.05f)), CornerRadius(w(0.012f)))
                drawLine(Furniture, t(P(prop.x1 + 0.025f, prop.top)), t(P(prop.x1 + 0.025f, 1f)), w(0.02f))
                drawLine(Furniture, t(P(prop.x2 - 0.025f, prop.top)), t(P(prop.x2 - 0.025f, 1f)), w(0.02f))
            }
            is Prop.Wall -> drawRect(
                Color(0xFF262A36), topLeft = Offset(t(P(prop.x - 0.05f, 0f)).x, 0f), size = Size(w(0.05f), floorY),
            )
            is Prop.Blocks -> drawRoundRect(
                Furniture, t(P(prop.x - 0.06f, prop.top)), Size(w(0.12f), floorY - t(P(0f, prop.top)).y), CornerRadius(w(0.01f)),
            )
            is Prop.Roller -> drawCircle(Color(0xFF3A6EA5), w(prop.r), t(prop.center))
            else -> Unit
        }
    }

    val glowA = Glow.copy(alpha = 0.78f)

    fun handTip(el: P, wr: P): P {
        val d = wr - el
        val l = d.length.coerceAtLeast(1e-5f)
        return wr + P(d.x / l * 0.06f, d.y / l * 0.06f)
    }

    fun arm(sh: P, el: P, wr: P, far: Boolean) {
        val skin = if (far) Skin.shade(0.68f) else Skin
        val parts = mutableListOf(
            Part(contour(sh, el, UPPER, 1f, build), skin, sh, el),
            Part(contour(el, wr, FORE, 1f, build), skin, el, wr),
            Part(contour(wr, handTip(el, wr), HAND, 1f), skin, wr, handTip(el, wr)),
        )
        if (!far) {
            if (Hl.BICEPS in glow) parts += Part(contour(sh, el, UPPER, 1f, build, .1f, .85f, Side.FRONT), glowA)
            if (Hl.TRICEPS in glow) parts += Part(contour(sh, el, UPPER, 1f, build, .1f, .9f, Side.BACK), glowA)
            if (Hl.FOREARMS in glow) parts += Part(contour(el, wr, FORE, 1f, build, 0f, .7f, Side.FRONT), glowA)
            if (Hl.DELTS in glow) parts += Part(contour(sh, el, UPPER, 1f, build, 0f, .32f), glowA)
        }
        group(parts)
    }

    fun leg(hip: P, kn: P, an: P, toe: P, far: Boolean) {
        val k = if (far) 0.68f else 1f
        val skin = Skin.shade(k)
        val shorts = Shorts.shade(k)
        val shoe = Shoe.shade(k)
        val parts = mutableListOf(
            Part(contour(hip, kn, THIGH, 1f, build), skin, hip, kn),
            Part(contour(kn, an, SHIN, 1f, build), skin, kn, an),
            Part(contour(an, toe, FOOT, -1f, length = 0.075f), shoe),
        )
        if (!far) {
            if (Hl.QUADS in glow) parts += Part(contour(hip, kn, THIGH, 1f, build, .45f, 2f, Side.FRONT), glowA)
            if (Hl.HAMS in glow) parts += Part(contour(hip, kn, THIGH, 1f, build, .45f, 2f, Side.BACK), glowA)
            if (Hl.CALVES in glow) parts += Part(contour(kn, an, SHIN, 1f, build, .08f, .7f, Side.BACK), glowA)
        }
        parts += Part(contour(hip, kn, THIGH, 1f, build, to = .5f), shorts, hip, kn)
        if (!far && Hl.QUADS in glow) parts += Part(contour(hip, kn, THIGH, 1f, build, .18f, .5f, Side.FRONT), Glow.copy(alpha = 0.5f))
        group(parts)
        drawLine(shoe.shade(0.55f), t(an), t(toe), w(0.005f))
    }

    // Far side first for depth.
    arm(s.shoulder, s.elbowF, s.handF, far = true)
    leg(s.hip, s.kneeF, s.ankleF, s.toeF, far = true)

    // Torso, neck and head share one silhouette.
    val axis = s.head - s.shoulder
    val al = axis.length.coerceAtLeast(1e-5f)
    val hu = P(axis.x / al, axis.y / al)
    val face = P(-hu.y, hu.x)
    val r = Body.HEAD_R
    val c = s.head + hu * 0.012f
    val chin = c + face * (r * 0.5f) - hu * (r * 0.55f)
    val nose = listOf(
        c + face * (r * 0.85f) + hu * (r * 0.08f),
        c + face * (r * 1.22f) - hu * (r * 0.12f),
        c + face * (r * 0.85f) - hu * (r * 0.30f),
    )
    val torso = mutableListOf(
        Part(contour(s.hip, s.shoulder, TORSO, -1f, build), Shirt, s.hip, s.shoulder, -1f),
        Part(contour(s.shoulder, s.head, NECK, -1f), Skin),
        Part(circle(c, r), Skin),
        Part(circle(chin, r * 0.45f, 18), Skin),
        Part(nose, Skin),
    )
    if (Hl.CHEST in glow) torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, .6f, .94f, Side.FRONT), glowA)
    if (Hl.ABS in glow) torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, .28f, .62f, Side.FRONT), glowA)
    if (Hl.LATS in glow) torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, .45f, .9f, Side.BACK), glowA)
    if (Hl.LOWBACK in glow) torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, .2f, .45f, Side.BACK), glowA)
    torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, to = .24f), Shorts, s.hip, s.shoulder, -1f)
    if (Hl.GLUTES in glow) torso += Part(contour(s.hip, s.shoulder, TORSO, -1f, build, to = .2f, side = Side.BACK), Glow.copy(alpha = 0.6f))
    group(torso)

    // Hair (back/top of the skull), ear and eye.
    val base = atan2(-face.y, -face.x)
    val hc = c - face * (r * 0.12f) + hu * (r * 0.16f)
    drawPath(path((0..20).map { i -> val a = base - 1.9f + i * 0.19f; P(hc.x + cos(a) * r * 1.02f, hc.y + sin(a) * r * 1.02f) }), Hair)
    drawCircle(Skin.shade(0.82f), w(0.011f), t(c - face * (r * 0.05f) - hu * (r * 0.05f)))
    drawCircle(Color(0xFF1E1919), w(0.0065f), t(c + face * (r * 0.55f) + hu * (r * 0.12f)))

    // Near side on top.
    leg(s.hip, s.kneeN, s.ankleN, s.toeN, far = false)
    arm(s.shoulder, s.elbowN, s.handN, far = false)

    // Props in front of the body.
    scene.props.forEach { prop ->
        when (prop) {
            is Prop.Wheel -> {
                val wc = t(P(s.handN.x + 0.02f, s.handN.y + 0.035f))
                drawCircle(Metal, w(0.045f), wc, style = Stroke(w(0.016f)))
                drawCircle(MetalDark, w(0.012f), wc)
            }
            is Prop.Band -> {
                val end = when (prop.to) {
                    Joint.HAND_N -> s.handN
                    Joint.KNEE_N -> s.kneeN
                }
                drawLine(BandGreen, t(prop.anchor), t(end), strokeWidth = w(0.012f), cap = StrokeCap.Round)
            }
            else -> Unit
        }
    }
}

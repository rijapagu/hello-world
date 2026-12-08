package com.dailystrength.presentation.coach

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Hologram 3D coach: plays a [Coach3dClip] in SceneView/Filament with our own material
 * (`assets/materials/holo.filamat`, source in tools/coach3d/materials/holo.mat): blue fresnel rim,
 * glowing muscle-definition lines, the target muscle white-hot in step with the effort curve, bloom
 * and a fading floor reflection. The user can rotate/zoom with touch.
 *
 * We drive the animation clock ourselves (not autoAnimate) so the glow is exactly in phase and it
 * can pause with [playing]. Never a hard dependency: any failure calls [onFailed] and the caller
 * falls back to the 2D anatomical coach.
 */
@Composable
fun Coach3dView(
    clip: Coach3dClip,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    onFailed: () -> Unit = {},
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val view = rememberView(engine)
    val childNodes = rememberNodes()
    val cameraNode = rememberCameraNode(engine) {
        focalLength = FOCAL_LENGTH_MM
        position = Position(0f, TARGET_Y + 0.05f, CAMERA_DISTANCE)
        lookAt(Position(0f, TARGET_Y, 0f))
    }
    val cameraManipulator = rememberCameraManipulator(
        orbitHomePosition = cameraNode.worldPosition,
        targetPosition = Position(0f, TARGET_Y, 0f),
    )

    var hologram by remember { mutableStateOf<Hologram?>(null) }
    var loading by remember { mutableStateOf(true) }
    val isPlaying by rememberUpdatedState(playing)
    val failed by rememberUpdatedState(onFailed)
    // Frame clock lives outside snapshot state: updating it must not recompose 60×/s.
    val clock = remember { LongArray(1) }
    val time = remember { FloatArray(1) }

    LaunchedEffect(view) {
        view.bloomOptions = view.bloomOptions.apply {
            enabled = true
            strength = BLOOM_STRENGTH
            resolution = 384
            levels = 6
            threshold = false
        }
    }

    LaunchedEffect(clip.asset) {
        loading = true
        val result = runCatching {
            val material = checkNotNull(materialLoader.loadMaterial(HOLO_MATERIAL)) { "holo material" }
            val main = checkNotNull(modelLoader.loadModelInstance(clip.asset)) { clip.asset }
            val mirror = checkNotNull(modelLoader.loadModelInstance(clip.asset)) { clip.asset }
            Hologram.build(engine, material, main, mirror, clip.yawDeg) { materialLoader.createInstance(it) }
        }
        result.onSuccess {
            childNodes.clear()
            childNodes.addAll(it.nodes)
            hologram = it
        }
        loading = false
        if (result.isFailure) failed()
    }

    Box(modifier) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            cameraNode = cameraNode,
            cameraManipulator = cameraManipulator,
            childNodes = childNodes,
            onFrame = { now ->
                val holo = hologram ?: return@Scene
                val last = clock[0]
                if (last != 0L && isPlaying) {
                    time[0] = (time[0] + (now - last) / 1_000_000_000f) % clip.durationSec
                }
                clock[0] = now
                runCatching { holo.update(time[0], clip.effortAt(time[0])) }
            },
        )
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = "3D · desliza para girar",
            color = Color(0x99A9C8FF),
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
    }
}

/** The athlete plus its mirrored floor reflection, both wearing the hologram material. */
private class Hologram(
    val nodes: List<ModelNode>,
    private val bodyMaterials: List<MaterialInstance>,
) {
    fun update(timeSec: Float, effort: Float) {
        nodes.forEach {
            it.animator.applyAnimation(0, timeSec)
            it.animator.updateBoneMatrices()
        }
        bodyMaterials.forEach { it.setParameter("effort", effort) }
    }

    companion object {
        fun build(
            engine: Engine,
            material: Material,
            main: FilamentInstance,
            mirror: FilamentInstance,
            yawDeg: Float,
            newInstance: (Material) -> MaterialInstance,
        ): Hologram {
            // Same framing for both: unit-sized, centred, rotated by yaw. The reflection is the model
            // mirrored about a floor just under the hanging feet (model y = FLOOR_Y).
            val box = main.asset.boundingBox
            val c = box.center
            val ext = 2f * max(box.halfExtent[0], max(box.halfExtent[1], box.halfExtent[2]))
            val s = 1f / ext
            val floorWorldY = (FLOOR_Y - c[1]) * s
            val bodies = mutableListOf<MaterialInstance>()
            val nodes = listOf(main to false, mirror to true).map { (instance, mirrored) ->
                val ty = if (mirrored) (2f * FLOOR_Y - c[1]) * s else -c[1] * s
                val node = ModelNode(modelInstance = instance, autoAnimate = false)
                val yaw = Math.toRadians(yawDeg.toDouble())
                val x = -c[0] * s
                val z = -c[2] * s
                node.rotation = Rotation(y = yawDeg)
                node.scale = Scale(s, if (mirrored) -s else s, s)
                node.position = Position(
                    (cos(yaw) * x + sin(yaw) * z).toFloat(),
                    ty,
                    (-sin(yaw) * x + cos(yaw) * z).toFloat(),
                )
                applyMaterial(engine, instance, material, newInstance, mirrored, floorWorldY, bodies)
                node
            }
            return Hologram(nodes, bodies)
        }

        private fun applyMaterial(
            engine: Engine,
            instance: FilamentInstance,
            material: Material,
            newInstance: (Material) -> MaterialInstance,
            mirrored: Boolean,
            floorWorldY: Float,
            bodies: MutableList<MaterialInstance>,
        ) {
            val rm = engine.renderableManager
            for (entity in instance.entities) {
                if (!rm.hasComponent(entity)) continue
                val ri = rm.getInstance(entity)
                val name = instance.asset.getName(entity).orEmpty()
                val isBody = PROPS.none { name.startsWith(it) }
                val mi = newInstance(material).apply {
                    setParameter("rimColor", 0.03f, 0.25f, 1.0f)
                    setParameter("hotColor", 0.9f, 0.96f, 1.0f)
                    setParameter("useColor", if (isBody) 1f else 0f)
                    setParameter("intensity", if (isBody) 0.8f else 0.6f)
                    setParameter("effort", 0.5f)
                    setParameter("floorY", floorWorldY)
                    setParameter("reflection", if (mirrored) REFLECTION else 0f)
                }
                if (isBody) bodies += mi
                repeat(rm.getPrimitiveCount(ri)) { p -> rm.setMaterialInstanceAt(ri, p, mi) }
            }
        }
    }
}

private const val HOLO_MATERIAL = "materials/holo.filamat"
private val PROPS = listOf("Bar", "Band", "Cylinder")
private const val FLOOR_Y = 0.15f
private const val REFLECTION = 0.35f
private const val BLOOM_STRENGTH = 0.35f
private const val CAMERA_DISTANCE = 2.55f
private const val TARGET_Y = -0.12f
private const val FOCAL_LENGTH_MM = 37.0

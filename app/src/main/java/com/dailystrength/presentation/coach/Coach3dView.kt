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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

/**
 * Realistic 3D coach: plays a [Coach3dClip] in SceneView/Filament. The user can rotate/zoom with
 * touch. We drive the animation clock ourselves (instead of autoAnimate) so the target muscle's glow
 * is exactly in phase with the movement and so it can pause with [playing].
 *
 * Never a hard dependency: if the model can't load, [onFailed] lets the caller fall back to the 2D
 * anatomical coach.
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
    val childNodes = rememberNodes()
    val cameraNode = rememberCameraNode(engine) { position = Position(0f, 0f, CAMERA_DISTANCE) }
    val cameraManipulator = rememberCameraManipulator(
        orbitHomePosition = cameraNode.worldPosition,
        targetPosition = Position(0f, 0f, 0f),
    )

    var model by remember { mutableStateOf<ModelNode?>(null) }
    var loading by remember { mutableStateOf(true) }
    val isPlaying by rememberUpdatedState(playing)
    val failed by rememberUpdatedState(onFailed)
    // Frame clock lives outside snapshot state: updating it must not recompose 60×/s.
    val clock = remember { LongArray(1) }
    val time = remember { FloatArray(1) }

    LaunchedEffect(clip.asset) {
        loading = true
        val instance = runCatching { modelLoader.loadModelInstance(clip.asset) }.getOrNull()
        if (instance == null) {
            loading = false
            failed()
            return@LaunchedEffect
        }
        val node = ModelNode(
            modelInstance = instance,
            autoAnimate = false,
            scaleToUnits = 1f,
            centerOrigin = Position(0f, 0f, 0f),
        ).apply { rotation = Rotation(y = clip.yawDeg) }
        childNodes.clear()
        childNodes.add(node)
        model = node
        loading = false
    }

    Box(modifier) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            cameraManipulator = cameraManipulator,
            childNodes = childNodes,
            onFrame = { now ->
                val node = model ?: return@Scene
                val last = clock[0]
                if (last != 0L && isPlaying) {
                    time[0] = (time[0] + (now - last) / 1_000_000_000f) % clip.durationSec
                }
                clock[0] = now
                runCatching {
                    node.animator.applyAnimation(0, time[0])
                    node.animator.updateBoneMatrices()
                    val glow = GLOW_MIN + (1f - GLOW_MIN) * clip.effortAt(time[0])
                    node.modelInstance.materialInstances
                        .filter { it.name == BODY_MATERIAL }
                        .forEach { it.setParameter("emissiveFactor", glow, glow, glow) }
                }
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
    }
}

private const val CAMERA_DISTANCE = 1.45f
private const val GLOW_MIN = 0.15f
private const val BODY_MATERIAL = "Body"

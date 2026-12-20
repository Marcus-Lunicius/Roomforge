package com.example.roomforge.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.roomforge.RoomForge
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import java.io.File

@Composable
actual fun RoomViewport3D(
    config: RoomConfig,
    modifier: Modifier
) {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()

    val cameraNode = rememberCameraNode(engine) {
        position = Position(x = 0f, y = 4.5f, z = 6.5f)
        lookAt(Position(0f, 1.0f, 0f))
    }

    // Regenerate and reload the .glb whenever the user moves a slider
    LaunchedEffect(config) {
        val previewFile = File(context.cacheDir, "live_preview.glb")
        RoomForge()
            .buildRoom(
                width = config.width,
                depth = config.depth,
                height = config.height,
                bevelRadius = if (config.smoothShading) config.bevelRadius else 0.001f
            )
            .exportToGlb(previewFile)

        val instance = modelLoader.createModelInstance(file = previewFile)
        childNodes.clear()
        childNodes.add(ModelNode(modelInstance = instance, scaleToUnits = null))
    }

    Scene(
        modifier = modifier,
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = cameraNode.position,
            targetPosition = Position(0f, 1.0f, 0f)
        ),
        childNodes = childNodes
    )
}

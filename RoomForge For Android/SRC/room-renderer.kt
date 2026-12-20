package com.models.roomforge3d

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
fun RoomForgeViewerScreen() {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()

    val cameraNode = rememberCameraNode(engine) {
        position = Position(x = 0f, y = 4.5f, z = 6.0f)
        lookAt(Position(0f, 1.0f, 0f))
    }

    LaunchedEffect(Unit) {
        // 1. Build the room with smooth beveled edges and export to .glb
        val glbFile = File(context.cacheDir, "generated_room.glb")
        RoomForge()
            .buildRoom(width = 4.5f, depth = 3.8f, height = 2.6f, bevelRadius = 0.04f)
            .exportToGlb(glbFile)

        // 2. Load the exported .glb directly into SceneView
        val modelInstance = modelLoader.createModelInstance(file = glbFile)
        val roomNode = ModelNode(
            modelInstance = modelInstance,
            scaleToUnits = null // Keep true metric dimensions (meters)
        )
        childNodes.add(roomNode)
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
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

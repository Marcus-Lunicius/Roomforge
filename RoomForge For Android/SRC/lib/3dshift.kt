package com.roomforge.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roomforge.engine.MeshPyBridge
import com.roomforge.engine.RoomMeshData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class RoomForgeController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val bridge = MeshPyBridge(context)

    var currentMesh by mutableStateOf<RoomMeshData?>(null)
        private set

    var statusMessage by mutableStateOf("Ready")
        private set

    fun rebuildRoom(width: Float, depth: Float, height: Float, bevel: Float) {
        scope.launch {
            statusMessage = "Running 3dmesh.py..."
            currentMesh = bridge.buildRoomMesh(width, depth, height, bevel)
            statusMessage = "Rendered ${currentMesh?.triangleCount ?: 0} triangles"
        }
    }

    fun exportDat(name: String, width: Float, depth: Float, height: Float, bevel: Float) {
        scope.launch {
            val savedFile = bridge.saveRoomAsDat(name, width, depth, height, bevel)
            statusMessage = "Saved to ${savedFile.name}"
        }
    }
}

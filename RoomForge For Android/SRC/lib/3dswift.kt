package com.roomforge.engine

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class RoomMeshData(
    val vertices: FloatArray,
    val indices: IntArray,
    val vertexCount: Int,
    val triangleCount: Int
)

class MeshPyBridge(private val context: Context) {

    private val meshModule: PyObject by lazy {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context.applicationContext))
        }
        Python.getInstance().getModule("3dmesh")
    }

    suspend fun buildRoomMesh(
        width: Float,
        depth: Float,
        height: Float,
        bevel: Float = 0.05f
    ): RoomMeshData = withContext(Dispatchers.Default) {
        val resultMap = meshModule.callAttr(
            "generate_room_mesh",
            width,
            depth,
            height,
            bevel
        ).asMap()

        val pyVerts = resultMap[PyObject.fromJava("vertices")]?.asList()
            ?: error("3dmesh.py missing 'vertices'")
        val pyIndices = resultMap[PyObject.fromJava("indices")]?.asList()
            ?: error("3dmesh.py missing 'indices'")

        val vertices = FloatArray(pyVerts.size) { i -> pyVerts[i].toFloat() }
        val indices = IntArray(pyIndices.size) { i -> pyIndices[i].toInt() }

        RoomMeshData(
            vertices = vertices,
            indices = indices,
            vertexCount = resultMap[PyObject.fromJava("vertex_count")]?.toInt() ?: (vertices.size / 3),
            triangleCount = resultMap[PyObject.fromJava("triangle_count")]?.toInt() ?: (indices.size / 3)
        )
    }

    suspend fun saveRoomAsDat(
        fileName: String,
        width: Float,
        depth: Float,
        height: Float,
        bevel: Float = 0.05f
    ): File = withContext(Dispatchers.IO) {
        val outFile = File(context.filesDir, "$fileName.dat")
        meshModule.callAttr(
            "export_room_dat",
            outFile.absolutePath,
            width,
            depth,
            height,
            bevel
        )
        outFile
    }
}

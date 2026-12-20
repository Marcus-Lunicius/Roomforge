package com.models.roomforge3d

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun normalize(): Vec3 {
        val len = sqrt(x * x + y * y + z * z)
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
}

class RoomForge {
    private val positions = mutableListOf<Float>()
    private val normals = mutableListOf<Float>()
    private val indices = mutableListOf<Int>()

    /**
     * Generates a 4-walled room with a floor and beveled (smooth) edges.
     */
    fun buildRoom(
        width: Float = 4.0f,
        depth: Float = 4.0f,
        height: Float = 2.6f,
        wallThickness: Float = 0.15f,
        bevelRadius: Float = 0.03f
    ): RoomForge {
        positions.clear()
        normals.clear()
        indices.clear()

        val hw = width / 2f
        val hd = depth / 2f

        // Floor slab
        addBeveledBox(0f, -0.05f, 0f, width + wallThickness * 2, 0.1f, depth + wallThickness * 2, bevelRadius)

        // North & South Walls
        addBeveledBox(0f, height / 2f, -hd - wallThickness / 2f, width + wallThickness * 2, height, wallThickness, bevelRadius)
        addBeveledBox(0f, height / 2f, hd + wallThickness / 2f, width + wallThickness * 2, height, wallThickness, bevelRadius)

        // East & West Walls
        addBeveledBox(-hw - wallThickness / 2f, height / 2f, 0f, wallThickness, height, depth, bevelRadius)
        addBeveledBox(hw + wallThickness / 2f, height / 2f, 0f, wallThickness, height, depth, bevelRadius)

        return this
    }

    /**
     * Creates a box with chamfered edges and smooth interpolated vertex normals.
     */
    private fun addBeveledBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, b: Float) {
        val hx = (sx / 2f) - b
        val hy = (sy / 2f) - b
        val hz = (sz / 2f) - b
        val baseIndex = positions.size / 3

        // 24 chamfered vertices (3 per corner of a standard 8-corner box)
        val corners = listOf(
            Vec3(-1f, -1f, -1f), Vec3(1f, -1f, -1f), Vec3(1f, 1f, -1f), Vec3(-1f, 1f, -1f),
            Vec3(-1f, -1f, 1f), Vec3(1f, -1f, 1f), Vec3(1f, 1f, 1f), Vec3(-1f, 1f, 1f)
        )

        val localVerts = mutableListOf<Vec3>()
        for (c in corners) {
            val core = Vec3(cx + c.x * hx, cy + c.y * hy, cz + c.z * hz)
            localVerts.add(core + Vec3(c.x * b, 0f, 0f)) // X-offset bevel
            localVerts.add(core + Vec3(0f, c.y * b, 0f)) // Y-offset bevel
            localVerts.add(core + Vec3(0f, 0f, c.z * b)) // Z-offset bevel
        }

        // Triangle indices connecting main faces, edge bevels, and corner triangles
        val tris = intArrayOf(
            // Main Faces (6 faces * 2 tris)
            2, 5, 8, 2, 8, 11,       // Back (-Z)
            14, 23, 20, 14, 20, 17,  // Front (+Z)
            0, 12, 15, 0, 15, 3,     // Left (-X)
            6, 9, 21, 6, 21, 18,     // Right (+X)
            1, 4, 16, 1, 16, 13,     // Bottom (-Y)
            10, 22, 19, 10, 19, 7,   // Top (+Y)
            // Corner Bevel Triangles (8 corners)
            0, 2, 1, 3, 4, 5, 6, 8, 7, 9, 10, 11,
            12, 13, 14, 15, 17, 16, 18, 19, 20, 21, 22, 23,
            // Edge Chamfer Quads (12 edges * 2 tris)
            0, 3, 5, 0, 5, 2,        // Back-Left
            8, 11, 9, 8, 9, 6,       // Back-Right
            12, 14, 17, 12, 17, 15,  // Front-Left
            18, 21, 23, 18, 23, 20,  // Front-Right
            1, 2, 5, 1, 5, 4,        // Bottom-Back
            13, 16, 17, 13, 17, 14,  // Bottom-Front
            7, 8, 11, 7, 11, 10,     // Top-Back
            19, 20, 23, 19, 23, 22,  // Top-Front
            0, 1, 13, 0, 13, 12,     // Bottom-Left
            4, 6, 18, 4, 18, 16,     // Bottom-Right
            3, 15, 22, 3, 22, 10,    // Top-Left
            9, 7, 19, 9, 19, 21      // Top-Right
        )

        // Accumulate smooth vertex normals by averaging adjacent face normals
        val accumNormals = Array(localVerts.size) { Vec3(0f, 0f, 0f) }
        for (i in tris.indices step 3) {
            val i0 = tris[i]
            val i1 = tris[i + 1]
            val i2 = tris[i + 2]
            val e1 = localVerts[i1] - localVerts[i0]
            val e2 = localVerts[i2] - localVerts[i0]
            val faceNormal = e1.cross(e2).normalize()

            accumNormals[i0] += faceNormal
            accumNormals[i1] += faceNormal
            accumNormals[i2] += faceNormal
        }

        for (i in localVerts.indices) {
            val v = localVerts[i]
            val n = accumNormals[i].normalize()
            positions.add(v.x); positions.add(v.y); positions.add(v.z)
            normals.add(n.x); normals.add(n.y); normals.add(n.z)
        }

        for (idx in tris) {
            indices.add(baseIndex + idx)
        }
    }

    /**
     * Exports the smooth-shaded room mesh to a binary .glb file.
     */
    fun exportToGlb(outputFile: File): File {
        val vertexCount = positions.size / 3
        val indexCount = indices.size

        // Compute bounding box for glTF accessor requirements
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in positions.indices step 3) {
            minX = minOf(minX, positions[i]); maxX = maxOf(maxX, positions[i])
            minY = minOf(minY, positions[i + 1]); maxY = maxOf(maxY, positions[i + 1])
            minZ = minOf(minZ, positions[i + 2]); maxZ = maxOf(maxZ, positions[i + 2])
        }

        val posBytes = vertexCount * 12
        val normBytes = vertexCount * 12
        val idxBytes = indexCount * 4
        val rawBinSize = posBytes + normBytes + idxBytes
        val paddedBinSize = (rawBinSize + 3) and 3.inv()

        val binBuffer = ByteBuffer.allocate(paddedBinSize).order(ByteOrder.LITTLE_ENDIAN)
        positions.forEach { binBuffer.putFloat(it) }
        normals.forEach { binBuffer.putFloat(it) }
        indices.forEach { binBuffer.putInt(it) }

        val jsonString = """
        {
          "asset": { "version": "2.0", "generator": "RoomForge Kotlin" },
          "scene": 0,
          "scenes": [{ "nodes": [0] }],
          "nodes": [{ "mesh": 0, "name": "SmoothRoom" }],
          "meshes": [{
            "primitives": [{
              "attributes": { "POSITION": 0, "NORMAL": 1 },
              "indices": 2,
              "material": 0
            }]
          }],
          "materials": [{
            "pbrMetallicRoughness": {
              "baseColorFactor": [0.92, 0.90, 0.86, 1.0],
              "metallicFactor": 0.0,
              "roughnessFactor": 0.75
            }
          }],
          "buffers": [{ "byteLength": $paddedBinSize }],
          "bufferViews": [
            { "buffer": 0, "byteOffset": 0, "byteLength": $posBytes, "target": 34962 },
            { "buffer": 0, "byteOffset": $posBytes, "byteLength": $normBytes, "target": 34962 },
            { "buffer": 0, "byteOffset": ${posBytes + normBytes}, "byteLength": $idxBytes, "target": 34963 }
          ],
          "accessors": [
            { "bufferView": 0, "componentType": 5126, "count": $vertexCount, "type": "VEC3", "min": [$minX, $minY, $minZ], "max": [$maxX, $maxY, $maxZ] },
            { "bufferView": 1, "componentType": 5126, "count": $vertexCount, "type": "VEC3" },
            { "bufferView": 2, "componentType": 5125, "count": $indexCount, "type": "SCALAR" }
          ]
        }
        """.trimIndent()

        val jsonBytes = jsonString.toByteArray(Charsets.UTF_8)
        val paddedJsonSize = (jsonBytes.size + 3) and 3.inv()
        val totalGlbSize = 12 + 8 + paddedJsonSize + 8 + paddedBinSize

        val glb = ByteBuffer.allocate(totalGlbSize).order(ByteOrder.LITTLE_ENDIAN)
        // 12-byte GLB Header
        glb.putInt(0x46546C67) // Magic: "glTF"
        glb.putInt(2)          // Version: 2
        glb.putInt(totalGlbSize)

        // Chunk 0: JSON
        glb.putInt(paddedJsonSize)
        glb.putInt(0x4E4F534A) // Type: "JSON"
        glb.put(jsonBytes)
        repeat(paddedJsonSize - jsonBytes.size) { glb.put(0x20.toByte()) } // Pad with spaces

        // Chunk 1: BIN
        glb.putInt(paddedBinSize)
        glb.putInt(0x004E4942) // Type: "BIN"
        glb.put(binBuffer.array())

        FileOutputStream(outputFile).use { it.write(glb.array()) }
        return outputFile
    }
}

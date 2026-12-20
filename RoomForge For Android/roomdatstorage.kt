package com.roomforge.storage

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

object RoomDatStorage {
    private const val MAGIC_HEADER = 0x52464744 // "RFGD" in hex
    private const val FORMAT_VERSION = 1

    /**
     * Saves RoomProjectData to a binary .dat file.
     */
    fun saveToDat(file: File, data: RoomProjectData): Result<File> = runCatching {
        file.parentFile?.mkdirs()

        DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { out ->
            // 1. Write File Signature & Version
            out.writeInt(MAGIC_HEADER)
            out.writeInt(FORMAT_VERSION)

            // 2. Write Room Metadata & Procedural Settings
            out.writeUTF(data.roomName)
            out.writeFloat(data.width)
            out.writeFloat(data.height)
            out.writeFloat(data.depth)
            out.writeFloat(data.bevelRadius)

            // 3. Write Scanned Structural Elements
            out.writeInt(data.elements.size)
            for (element in data.elements) {
                out.writeInt(element.type.id)
                out.writeFloat(element.x)
                out.writeFloat(element.y)
                out.writeFloat(element.z)
                out.writeFloat(element.width)
                out.writeFloat(element.height)
                out.writeFloat(element.depth)
            }

            out.flush()
        }
        file
    }

    /**
     * Loads RoomProjectData from a binary .dat file.
     */
    fun loadFromDat(file: File): Result<RoomProjectData> = runCatching {
        if (!file.exists()) throw IOException("File not found: ${file.absolutePath}")

        DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
            // 1. Verify File Signature & Version
            val header = input.readInt()
            if (header != MAGIC_HEADER) {
                throw IOException("Invalid RoomForge .dat file format.")
            }
            val version = input.readInt()
            if (version != FORMAT_VERSION) {
                throw IOException("Unsupported .dat format version: $version")
            }

            // 2. Read Room Metadata & Procedural Settings
            val roomName = input.readUTF()
            val width = input.readFloat()
            val height = input.readFloat()
            val depth = input.readFloat()
            val bevelRadius = input.readFloat()

            // 3. Read Scanned Structural Elements
            val elementCount = input.readInt()
            val elements = ArrayList<ScannedElement>(elementCount)
            repeat(elementCount) {
                val type = ElementType.fromId(input.readInt())
                val x = input.readFloat()
                val y = input.readFloat()
                val z = input.readFloat()
                val elWidth = input.readFloat()
                val elHeight = input.readFloat()
                val elDepth = input.readFloat()

                elements.add(
                    ScannedElement(type, x, y, z, elWidth, elHeight, elDepth)
                )
            }

            RoomProjectData(
                roomName = roomName,
                width = width,
                height = height,
                depth = depth,
                bevelRadius = bevelRadius,
                elements = elements
            )
        }
    }
}
// Usage Example 
package com.roomforge3d.ui

import android.content.Context
import com.roomforge.storage.ElementType
import com.roomforge.storage.RoomDatStorage
import com.roomforge.storage.RoomProjectData
import com.roomforge.storage.ScannedElement
import java.io.File

fun saveCurrentRoom(context: Context) {
    val currentRoom = RoomProjectData(
        roomName = "LivingRoom_Scan01",
        width = 5.2f,
        height = 2.8f,
        depth = 4.5f,
        bevelRadius = 0.08f,
        elements = listOf(
            ScannedElement(ElementType.FLOOR, 0f, 0f, 0f, 5.2f, 0.1f, 4.5f),
            ScannedElement(ElementType.DOOR, 1.2f, 0f, 2.25f, 0.9f, 2.1f, 0.15f)
        )
    )

    val saveFile = File(context.filesDir, "saves/${currentRoom.roomName}.dat")

    RoomDatStorage.saveToDat(saveFile, currentRoom)
        .onSuccess { file ->
            println("Saved RoomForge data to: ${file.absolutePath}")
        }
        .onFailure { error ->
            println("Failed to save .dat file: ${error.message}")
        }
}

package com.roomforge.nativebridge

data class DetectedItemDto(
    val classId: Int,
    val label: String,
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val rotX: Float,
    val rotY: Float,
    val rotZ: Float,
    val extentX: Float,
    val extentY: Float,
    val extentZ: Float,
    val confidence: Float
)

object RoomForgeBridge {
    init {
        System.loadLibrary("roomforge_core")
    }

    external fun nativeGenerateRoomGlb(
        width: Float,
        height: Float,
        depth: Float,
        bevelRadius: Float,
        bevelSegments: Int,
        outGlbPath: String
    ): Int

    external fun nativeDetectUnityItems(
        xyzPoints: FloatArray,
        roomWidth: Float,
        roomHeight: Float,
        roomDepth: Float,
        maxItems: Int
    ): Array<DetectedItemDto>

    external fun nativeGetCoreVersion(): String
}

package com.roomforge.storage

enum class ElementType(val id: Int) {
    FLOOR(1),
    WALL(2),
    DOOR(3),
    STAIR(4);

    companion object {
        fun fromId(id: Int): ElementType = entries.firstOrNull { it.id == id } ?: WALL
    }
}

data class ScannedElement(
    val type: ElementType,
    val x: Float,
    val y: Float,
    val z: Float,
    val width: Float,
    val height: Float,
    val depth: Float
)

data class RoomProjectData(
    val roomName: String,
    val width: Float,
    val height: Float,
    val depth: Float,
    val bevelRadius: Float,
    val elements: List<ScannedElement> = emptyList()
)

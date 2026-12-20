package com.roomforge.scanner
import kotlin.math.abs
import kotlin.math.sqrt
data class Point2D(val x: Double, val y: Double)
data class RoomMeasurement(
    val roomId: String,
    val name: String,
    val points: List<Point2D>,
)
data class RoomScan(
    val roomId: String,
    val name: String,
    val areaSquareMeters: Double,
    val perimeterMeters: Double,
    val confidence: Double,
)

enum class ScanStatus {
    READY,
    SCANNING,
    COMPLETE,
    FAILED,
}
sealed interface ScanEvent {
    data class Progress(val percent: Int) : ScanEvent
    data class Result(val scan: RoomScan) : ScanEvent
    data class Error(val message: String) : ScanEvent
}
interface RoomScanner {
    fun start(roomId: String, name: String)
    fun addPoint(point: Point2D)
    fun finish(): RoomScan
    fun reset()
}
class PolygonRoomScanner : RoomScanner {
    private var roomId = ""
    private var name = ""
    private var status = ScanStatus.READY
    private val points = mutableListOf<Point2D>()

    override fun start(roomId: String, name: String) {
        require(roomId.isNotBlank()) { "roomId must not be blank" }
        require(name.isNotBlank()) { "room name must not be blank" }
        reset()
        this.roomId = roomId
        this.name = name
        status = ScanStatus.SCANNING
    }

    override fun addPoint(point: Point2D) {
        check(status == ScanStatus.SCANNING) { "scanner is not active" }
        require(point.x.isFinite() && point.y.isFinite()) { "coordinates must be finite" }
        if (points.isEmpty() || points.last() != point) points.add(point)
    }

    override fun finish(): RoomScan {
        check(status == ScanStatus.SCANNING) { "scanner is not active" }
        require(points.size >= 3) { "at least three points are required" }
        val area = abs(signedDoubleArea(points)) / 2.0
        val perimeter = perimeter(points)
        require(area > 0.0) { "room points must form a polygon" }
        require(perimeter > 0.0) { "room perimeter must be positive" }
        status = ScanStatus.COMPLETE
        return RoomScan(
            roomId = roomId,
            name = name,
            areaSquareMeters = area,
            perimeterMeters = perimeter,
            confidence = confidence(points, area),
        )
    }

    override fun reset() {
        roomId = ""
        name = ""
        status = ScanStatus.READY
        points.clear()
    }

    companion object {
        private fun signedDoubleArea(vertices: List<Point2D>): Double {
            var sum = 0.0
            for (index in vertices.indices) {
                val next = (index + 1) % vertices.size
                sum += vertices[index].x * vertices[next].y
                sum -= vertices[next].x * vertices[index].y
            }
            return sum
        }

        private fun perimeter(vertices: List<Point2D>): Double {
            var sum = 0.0
            for (index in vertices.indices) {
                val next = (index + 1) % vertices.size
                sum += distance(vertices[index], vertices[next])
            }
            return sum
        }

        private fun distance(a: Point2D, b: Point2D): Double =
            sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))

        private fun confidence(vertices: List<Point2D>, area: Double): Double =
            (0.55 + minOf(0.40, area / (perimeter(vertices) + 1.0) * 0.30)).coerceIn(0.0, 0.95)
    }
}

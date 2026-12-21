@file:DependsOn("androidx.camera:camera-core:1.4.0")
import androidx.camera.core.ImageProxy

fun detectRoom(frame: ImageProxy, onSurfaceFound: (String) -> Unit) {
    val luma = frame.planes[0].buffer.get(0).toInt() and 0xFF
    if (luma > 40) {
        onSurfaceFound("RoomForge: Surface detected (Luma: $luma)")
    }
    frame.close()
}

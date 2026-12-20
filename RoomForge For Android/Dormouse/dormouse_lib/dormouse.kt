package com.roomforge.hardware

import dormouse.Dormouse
import dormouse.DormouseController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class DormouseState(
    val isAwake: Boolean = false,
    val compressionRatio: Float = 1.0f,
    val verticesEmitted: Int = 0,
    val statusLabel: String = "Dormouse Chip: Hibernating"
)

class DormouseChipManager {
    private val controller: DormouseController = Dormouse.newDormouseController()
    private val _state = MutableStateFlow(DormouseState())
    val state: StateFlow<DormouseState> = _state.asStateFlow()

    private var secretTapCount = 0

    // Call this from the RoomForge dotted-cube button or debug gesture
    fun registerSecretTap(): Boolean {
        secretTapCount++
        if (secretTapCount >= 7 && !_state.value.isAwake) {
            return wakeDormouseChip(0xD023005EL)
        }
        return _state.value.isAwake
    }

    fun wakeDormouseChip(magicKey: Long): Boolean {
        val unlocked = controller.unlockHiddenChip(magicKey)
        _state.value = if (unlocked) {
            _state.value.copy(
                isAwake = true,
                statusLabel = "Dormouse 3D Chip: AWAKE (Turbo SDF Mode)"
            )
        } else {
            _state.value.copy(
                isAwake = false,
                statusLabel = "Dormouse Chip: Key Rejected"
            )
        }
        return unlocked
    }

    suspend fun accelerateRoomMesh(
        rawDepthPoints: FloatArray,
        bevelRadius: Float = 0.08f,
        lodLevel: Int = 2
    ) = withContext(Dispatchers.Default) {
        if (!_state.value.isAwake) return@withContext

        try {
            // Convert FloatArray to Go-compatible byte/buffer or slice wrapper
            val telemetry = controller.processScanBuffer(
                rawDepthPoints.toGoFloatSlice(),
                bevelRadius,
                lodLevel
            )
            _state.value = _state.value.copy(
                compressionRatio = telemetry.compressionRatio,
                verticesEmitted = telemetry.verticesEmitted.toInt(),
                statusLabel = "Dormouse Active • ${String.format("%.1f", telemetry.compressionRatio)}x Mesh Compression"
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                statusLabel = "Dormouse Fault: ${e.message}"
            )
        }
    }

    // Helper stub for passing float buffers across your gomobile AAR bridge
    private fun FloatArray.toGoFloatSlice(): dormouse.FloatSlice {
        return dormouse.Dormouse.packFloatArray(this)
    }
}

package com.models.roomforge3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

data class RoomConfig(
    val width: Float = 4.5f,
    val depth: Float = 3.8f,
    val height: Float = 2.6f,
    val bevelRadius: Float = 0.04f,
    val smoothShading: Boolean = true
)

/**
 * Platform-specific 3D viewport bridge.
 * Renders the live .glb model using SceneView (Android), SceneKit/Metal (iOS), or LWJGL/WebGL (Desktop/Web).
 */
@Composable
expect fun RoomViewport3D(
    config: RoomConfig,
    modifier: Modifier = Modifier
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomForgeApp(
    onExportGlb: (RoomConfig) -> String // Returns saved file path or status message
) {
    var config by remember { mutableStateOf(RoomConfig()) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF8AB4F8),
            surface = Color(0xFF16181D),
            background = Color(0xFF0E1014)
        )
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("RoomForge", fontWeight = FontWeight.Bold)
                            Text(
                                "Procedural .GLB Studio",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        Button(
                            onClick = { exportStatus = onExportGlb(config) },
                            modifier = Modifier.padding(end = 12.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Export .GLB")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF16181D).copy(alpha = 0.92f)
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // 1. Full-screen 3D Viewport
                RoomViewport3D(
                    config = config,
                    modifier = Modifier.fillMaxSize()
                )

                // 2. Live Metric Badge (Top-Left)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF16181D).copy(alpha = 0.85f)
                ) {
                    Text(
                        text = "${config.width.format1()}m × ${config.depth.format1()}m × ${config.height.format1()}m",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }

                // 3. Export Confirmation Banner
                exportStatus?.let { status ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1E3A2F)
                    ) {
                        Text(
                            text = status,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA8DAB5)
                        )
                    }
                }

                // 4. Bottom Floating Control Panel
                RoomControlPanel(
                    config = config,
                    onConfigChange = {
                        config = it
                        exportStatus = null
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun RoomControlPanel(
    config: RoomConfig,
    onConfigChange: (RoomConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF16181D).copy(alpha = 0.94f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Room Dimensions & Bevel",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Smooth Edges",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.LightGray
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = config.smoothShading,
                        onCheckedChange = { onConfigChange(config.copy(smoothShading = it)) }
                    )
                }
            }

            DimensionSlider(
                label = "Width",
                value = config.width,
                range = 2.0f..10.0f,
                unit = "m",
                onValueChange = { onConfigChange(config.copy(width = it)) }
            )

            DimensionSlider(
                label = "Depth",
                value = config.depth,
                range = 2.0f..10.0f,
                unit = "m",
                onValueChange = { onConfigChange(config.copy(depth = it)) }
            )

            DimensionSlider(
                label = "Ceiling Height",
                value = config.height,
                range = 2.2f..4.5f,
                unit = "m",
                onValueChange = { onConfigChange(config.copy(height = it)) }
            )

            DimensionSlider(
                label = "Edge Smoothness (Bevel)",
                value = config.bevelRadius * 100f, // Display in cm
                range = 0.5f..12.0f,
                unit = "cm",
                onValueChange = { onConfigChange(config.copy(bevelRadius = it / 100f)) }
            )
        }
    }
}

@Composable
private fun DimensionSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
            Text(
                "${value.format1()} $unit",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.height(28.dp)
        )
    }
}

private fun Float.format1(): String = ((this * 10f).roundToInt() / 10f).toString()

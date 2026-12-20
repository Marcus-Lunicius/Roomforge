package com.example.roomforge.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import platform.SceneKit.SCNView
import platform.UIKit.UIColor

@Composable
actual fun RoomViewport3D(
    config: RoomConfig,
    modifier: Modifier
) {
    UIKitView(
        factory = {
            SCNView().apply {
                allowsCameraControl = true
                autoenablesDefaultLighting = true
                backgroundColor = UIColor.clearColor
            }
        },
        update = { scnView ->
            // Load the generated .glb bytes via SceneKit / GLTFKit2 using `config`
        },
        modifier = modifier
    )
}

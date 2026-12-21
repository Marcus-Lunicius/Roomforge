-- RoomForge: Dotted Cube Button Scan & 3D Render Controller
local RoomForgeScanner = {
    state = "IDLE", -- IDLE | SCANNING | BUILDING | RENDERED
    elapsedTime = 0.0,
    scanDuration = 30.0,
    capturedFrames = 0,
    cubeSvgPath = nil
}

-- Locate the dotted-cube SVG next to this script (or relative to the current
-- working directory) and expose its path to the Android UI bridge.
function RoomForgeScanner:detectCubeSvg()
    local candidates = {}
    local source = nil

    if debug and debug.getinfo then
        local info = debug.getinfo(1, "S")
        if info and info.source then
            source = info.source
        end
    end

    if source and source:sub(1, 1) == "@" then
        source = source:sub(2)
        local slash = math.max(
            (source:match("^.*[/]") and #source:match("^.*[/]")) or 0,
            (source:match("^.*\\") and #source:match("^.*\\")) or 0
        )
        if slash > 0 then
            table.insert(candidates, source:sub(1, slash) .. "cube.svg")
        end
    end

    table.insert(candidates, "./cube.svg")
    table.insert(candidates, "cube.svg")

    local checked = {}
    for _, path in ipairs(candidates) do
        if not checked[path] then
            checked[path] = true
            local file = io.open(path, "rb")
            if file then
                file:close()
                self.cubeSvgPath = path
                return path
            end
        end
    end

    self.cubeSvgPath = nil
    return nil
end

RoomForgeScanner:detectCubeSvg()

-- 1. Triggered when the user taps the dotted cube button
function RoomForgeScanner:onDottedCubePressed()
    if self.state ~= "IDLE" and self.state ~= "RENDERED" then
        return -- Ignore taps while a scan is already running
    end

    -- Check Android camera permission via native bridge
    if not NativeBridge.hasCameraPermission() then
        NativeBridge.requestCameraPermission()
        UI.showToast("Camera permission required to scan room.")
        return
    end

    -- Reset state and start the 30-second capture session
    self.state = "SCANNING"
    self.elapsedTime = 0.0
    self.capturedFrames = 0

    NativeBridge.startDepthCapture()
    UI.setDottedCubeActive(true)
    UI.showScanOverlay("Scanning room... Move device slowly (30s)")
end

-- 2. Called every frame by the engine loop (dt = delta time in seconds)
function RoomForgeScanner:update(dt)
    if self.state ~= "SCANNING" then
        return
    end

    self.elapsedTime = self.elapsedTime + dt

    -- Process incoming depth frames to detect walls, floors, doors, and stairs
    if NativeBridge.hasNewDepthFrame() then
        local frameData = NativeBridge.getLatestDepthFrame()
        NativeBridge.processRoomGeometry(frameData)
        self.capturedFrames = self.capturedFrames + 1
    end

    -- Update UI countdown and progress ring (0.0 to 1.0)
    local progress = math.min(self.elapsedTime / self.scanDuration, 1.0)
    local remaining = math.max(0, math.ceil(self.scanDuration - self.elapsedTime))
    UI.updateScanProgress(progress, remaining .. "s remaining")

    -- Complete scan once 30 seconds have elapsed
    if self.elapsedTime >= self.scanDuration then
        self:finishScanAndRender()
    end
end

-- 3. Finalizes geometry, builds beveled mesh, and renders the 3D scene
function RoomForgeScanner:finishScanAndRender()
    self.state = "BUILDING"
    NativeBridge.stopDepthCapture()
    UI.updateScanProgress(1.0, "Generating 3D room mesh...")

    -- Generate smooth-beveled 3D room model and export/load as .glb
    local roomConfig = {
        bevelRadius = 0.05,
        smoothNormals = true,
        exportFormat = "glb"
    }

    local glbAssetPath = NativeBridge.buildAndExportRoomMesh(roomConfig)

    if glbAssetPath then
        Scene3D.clearViewport()
        Scene3D.loadGLBModel(glbAssetPath)
        Scene3D.enableOrbitControls(true)

        self.state = "RENDERED"
        UI.setDottedCubeActive(false)
        UI.hideScanOverlay()
        UI.showToast("3D room rendered (" .. self.capturedFrames .. " frames processed)")
    else
        self.state = "IDLE"
        UI.setDottedCubeActive(false)
        UI.hideScanOverlay()
        UI.showToast("Scan failed: insufficient room data.")
    end
end

return RoomForgeScanner

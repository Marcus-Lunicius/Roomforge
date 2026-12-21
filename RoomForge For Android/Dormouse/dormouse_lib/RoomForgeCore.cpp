#include "RoomForgeCore.hpp"
#include <algorithm>
#include <cmath>
#include <mutex>
#include <sstream>

namespace roomforge {

namespace {
std::mutex g_registryMutex;
UnityItemRegistry g_itemRegistry;
BlenderRoomBuilder g_roomBuilder;
MeshData g_currentRoomMesh;
} // namespace

Vec3 BlenderRoomBuilder::computeNormal(const Vec3& a, const Vec3& b, const Vec3& c) const {
    Vec3 u{b.x - a.x, b.y - a.y, b.z - a.z};
    Vec3 v{c.x - a.x, c.y - a.y, c.z - a.z};
    Vec3 n{
        u.y * v.z - u.z * v.y,
        u.z * v.x - u.x * v.z,
        u.x * v.y - u.y * v.x
    };
    float len = std::sqrt(n.x * n.x + n.y * n.y + n.z * n.z);
    if (len > 1e-6f) {
        n.x /= len;
        n.y /= len;
        n.z /= len;
    }
    return n;
}

void BlenderRoomBuilder::extrudeLoop(MeshData& mesh,
                                     const std::vector<Vec3>& baseLoop,
                                     float height,
                                     float inset) {
    const size_t n = baseLoop.size();
    if (n < 3) return;

    // Compute centroid for simple inward inset (bevel/wall thickness)
    Vec3 centroid{0.0f, 0.0f, 0.0f};
    for (const auto& p : baseLoop) {
        centroid.x += p.x;
        centroid.z += p.z;
    }
    centroid.x /= static_cast<float>(n);
    centroid.z /= static_cast<float>(n);

    uint32_t baseStart = static_cast<uint32_t>(mesh.vertices.size());
    for (const auto& p : baseLoop) {
        mesh.vertices.push_back(p);
        mesh.normals.push_back({0.0f, 1.0f, 0.0f});
    }

    uint32_t topStart = static_cast<uint32_t>(mesh.vertices.size());
    for (const auto& p : baseLoop) {
        float dx = centroid.x - p.x;
        float dz = centroid.z - p.z;
        float dist = std::sqrt(dx * dx + dz * dz);
        float scale = (dist > 1e-5f) ? (inset / dist) : 0.0f;

        Vec3 extruded{
            p.x + dx * scale,
            p.y + height,
            p.z + dz * scale
        };
        mesh.vertices.push_back(extruded);
        mesh.normals.push_back({0.0f, 1.0f, 0.0f});
    }

    // Bridge edge loops with quads (mirrors Blender's bridge_edge_loops operator)
    for (size_t i = 0; i < n; ++i) {
        uint32_t next = static_cast<uint32_t>((i + 1) % n);
        Face wallQuad{
            {
                baseStart + static_cast<uint32_t>(i),
                baseStart + next,
                topStart + next,
                topStart + static_cast<uint32_t>(i)
            },
            1 // Wall material slot
        };
        mesh.quads.push_back(wallQuad);
    }
}

MeshData BlenderRoomBuilder::buildRoomFromFootprint(const std::vector<Vec3>& floorLoop,
                                                    float wallHeight,
                                                    float wallThickness,
                                                    float bevelWidth) {
    MeshData mesh;
    if (floorLoop.size() < 3) return mesh;

    // 1. Extrude main inner wall height
    extrudeLoop(mesh, floorLoop, wallHeight - bevelWidth, 0.0f);

    // 2. Gather top ring vertices for a Blender-style top bevel pass
    std::vector<Vec3> upperRing(
        mesh.vertices.end() - static_cast<std::ptrdiff_t>(floorLoop.size()),
        mesh.vertices.end()
    );

    // 3. Extrude bevel crown inward by wallThickness
    extrudeLoop(mesh, upperRing, bevelWidth, std::max(wallThickness, bevelWidth));

    return mesh;
}

std::string BlenderRoomBuilder::serializeToObj(const MeshData& mesh) const {
    std::ostringstream out;
    out << "# RoomForge Blender-Topology Mesh\n";
    for (const auto& v : mesh.vertices) {
        out << "v " << v.x << " " << v.y << " " << v.z << "\n";
    }
    for (const auto& q : mesh.quads) {
        // OBJ uses 1-based vertex indexing
        out << "f "
            << (q.indices[0] + 1) << " "
            << (q.indices[1] + 1) << " "
            << (q.indices[2] + 1) << " "
            << (q.indices[3] + 1) << "\n";
    }
    return out.str();
}

void UnityItemRegistry::upsertItem(const DetectedItem& item) {
    auto it = std::find_if(items_.begin(), items_.end(), [&](const DetectedItem& existing) {
        return existing.id == item.id;
    });
    if (it != items_.end()) {
        *it = item;
    } else {
        items_.push_back(item);
    }
}

void UnityItemRegistry::clear() {
    items_.clear();
}

std::vector<DetectedItem> UnityItemRegistry::getItems() const {
    return items_;
}

} // namespace roomforge

// ============================================================================
// UNITY NATIVE PLUGIN C-ABI EXPORTS (Called by Unity C# Item Detection Scripts)
// ============================================================================
extern "C" {

void RF_Unity_OnItemDetected(int32_t id,
                             const char* label,
                             float cx, float cy, float cz,
                             float ex, float ey, float ez,
                             float confidence) {
    std::lock_guard<std::mutex> lock(roomforge::g_registryMutex);
    roomforge::DetectedItem item{
        id,
        label ? std::string(label) : "unknown",
        {cx, cy, cz},
        {ex, ey, ez},
        confidence
    };
    roomforge::g_itemRegistry.upsertItem(item);
}

void RF_Unity_ClearItems() {
    std::lock_guard<std::mutex> lock(roomforge::g_registryMutex);
    roomforge::g_itemRegistry.clear();
}

int32_t RF_Unity_GetDetectedItemCount() {
    std::lock_guard<std::mutex> lock(roomforge::g_registryMutex);
    return static_cast<int32_t>(roomforge::g_itemRegistry.getItems().size());
}

void RF_BuildDefaultRoom(float width, float depth, float height, float bevel) {
    std::lock_guard<std::mutex> lock(roomforge::g_registryMutex);
    float hw = width * 0.5f;
    float hd = depth * 0.5f;
    std::vector<roomforge::Vec3> footprint = {
        {-hw, 0.0f, -hd},
        { hw, 0.0f, -hd},
        { hw, 0.0f,  hd},
        {-hw, 0.0f,  hd}
    };
    roomforge::g_currentRoomMesh =
        roomforge::g_roomBuilder.buildRoomFromFootprint(footprint, height, 0.15f, bevel);
}

int32_t RF_GetRoomVertexCount() {
    std::lock_guard<std::mutex> lock(roomforge::g_registryMutex);
    return static_cast<int32_t>(roomforge::g_currentRoomMesh.vertices.size());
}

} // extern "C"

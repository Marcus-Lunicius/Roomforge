#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace roomforge {

struct Vec3 {
    float x{0.0f};
    float y{0.0f};
    float z{0.0f};
};

struct Face {
    uint32_t indices[4]; // Quad topology (Blender BMesh style)
    uint32_t materialId{0};
};

struct MeshData {
    std::vector<Vec3> vertices;
    std::vector<Vec3> normals;
    std::vector<Face> quads;
};

struct DetectedItem {
    int32_t id;
    std::string label;
    Vec3 center;
    Vec3 extents;
    float confidence;
};

class BlenderRoomBuilder {
public:
    // Generates a room shell using Blender-inspired face extrusion & beveling
    MeshData buildRoomFromFootprint(const std::vector<Vec3>& floorLoop,
                                    float wallHeight,
                                    float wallThickness,
                                    float bevelWidth);

    // Exports the generated quad mesh into Wavefront OBJ text
    std::string serializeToObj(const MeshData& mesh) const;

private:
    void extrudeLoop(MeshData& mesh,
                     const std::vector<Vec3>& baseLoop,
                     float height,
                     float inset);
    Vec3 computeNormal(const Vec3& a, const Vec3& b, const Vec3& c) const;
};

class UnityItemRegistry {
public:
    void upsertItem(const DetectedItem& item);
    void clear();
    std::vector<DetectedItem> getItems() const;

private:
    std::vector<DetectedItem> items_;
};

} // namespace roomforge

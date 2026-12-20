// dormouse_chip.hpp
#pragma once
#include <cstdint>
#include <vector>

struct DormouseVertex {
    float x, y, z;
    float nx, ny, nz;
};

struct DormouseMesh {
    std::vector<DormouseVertex> vertices;
    std::vector<uint32_t> indices;
    float compressionRatio;
};

extern "C" {
    bool dormouse_probe_hardware(uint32_t magic_key);
    DormouseMesh* dormouse_synthesize_room(
        const float* depth_points,
        int point_count,
        float bevel_radius,
        int lod_level
    );
    void dormouse_free_mesh(DormouseMesh* mesh);
}

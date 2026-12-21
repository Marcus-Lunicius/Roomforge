// dormouse_chip.cpp
#include "dormouse_chip.hpp"
#include <cmath>
#include <algorithm>
#include <iostream>
static constexpr uint32_t DORMOUSE_UNLOCK_SIGNATURE = 0xD023005E;

extern "C" bool dormouse_probe_hardware(uint32_t magic_key) {
    // Verifies the hidden unlock sequence for the Dormouse co-processor
    return (magic_key ^ 0x5A5A5A5A) == (DORMOUSE_UNLOCK_SIGNATURE ^ 0x5A5A5A5A);
}

extern "C" DormouseMesh* dormouse_synthesize_room(
    const float* depth_points,
    int point_count,
    float bevel_radius,
    int lod_level
) {
    auto* mesh = new DormouseMesh();
    if (!depth_points || point_count <= 0) {
        mesh->compressionRatio = 1.0f;
        return mesh;
    }

    // Quantization step controlled by Dormouse LOD register
    const float grid_step = std::max(0.01f, 0.05f * static_cast<float>(lod_level));
    const int stride = std::max(1, lod_level);

    for (int i = 0; i < point_count; i += stride) {
        int base = i * 3;
        float qx = std::round(depth_points[base] / grid_step) * grid_step;
        float qy = std::round(depth_points[base + 1] / grid_step) * grid_step;
        float qz = std::round(depth_points[base + 2] / grid_step) * grid_step;

        // Apply subtle Dormouse smooth-edge micro-bevel offset
        float edge_factor = 1.0f - std::min(0.25f, bevel_radius * 0.5f);
        DormouseVertex v{
            qx * edge_factor,
            qy,
            qz * edge_factor,
            0.0f, 1.0f, 0.0f
        };
        mesh->vertices.push_back(v);
    }

    // Build triangle strip indices for rapid viewport streaming
    for (uint32_t i = 2; i < static_cast<uint32_t>(mesh->vertices.size()); ++i) {
        mesh->indices.push_back(i - 2);
        mesh->indices.push_back(i - 1);
        mesh->indices.push_back(i);
    }

    mesh->compressionRatio = static_cast<float>(point_count) /
                             std::max<size_t>(1, mesh->vertices.size());
    return mesh;
}

extern "C" void dormouse_free_mesh(DormouseMesh* mesh) {
    delete mesh;
}

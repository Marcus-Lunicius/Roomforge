#pragma once

#include <vector>
#include <array>
#include <cstdint>
#include <string>

namespace roomforge {

struct Vec3 {
    float x = 0.0f, y = 0.0f, z = 0.0f;
    Vec3 operator+(const Vec3& o) const { return {x + o.x, y + o.y, z + o.z}; }
    Vec3 operator-(const Vec3& o) const { return {x - o.x, y - o.y, z - o.z}; }
    Vec3 operator*(float s) const { return {x * s, y * s, z * s}; }
};

enum class StructureType {
    Unknown,
    Floor,
    Ceiling,
    Wall,
    StairTread,
    DoorOpening
};

struct DetectedElement {
    StructureType type;
    Vec3 center;
    Vec3 dimensions; // width, height, depth (meters)
    Vec3 normal;
    float confidence;
};

// Feed this struct every camera frame from ARCore / ARKit
struct DepthFrame {
    int width;
    int height;
    const uint16_t* depthMillimeters; // Raw depth buffer
    float fx, fy, cx, cy;             // Camera intrinsics
    std::array<float, 16> cameraToWorld; // 4x4 column-major pose matrix
};

class RoomScanner {
public:
    explicit RoomScanner(float voxelSizeMeters = 0.05f);

    // 1. Ingest a new camera depth frame and project points into 3D world space
    void processDepthFrame(const DepthFrame& frame, int stride = 4);

    // 2. Analyze accumulated 3D points to classify walls, floors, stairs, and doors
    std::vector<DetectedElement> analyzeRoom();

    // Clear current scan data
    void reset();

    size_t getPointCount() const { return worldPoints_.size(); }

private:
    struct OrientedPoint {
        Vec3 position;
        Vec3 normal;
    };

    float voxelSize_;
    std::vector<OrientedPoint> worldPoints_;

    Vec3 transformPoint(const Vec3& local, const std::array<float, 16>& m) const;
    Vec3 computeLocalNormal(const DepthFrame& frame, int u, int v) const;
    void detectFloorsAndStairs(std::vector<DetectedElement>& outElements) const;
    void detectWallsAndDoors(std::vector<DetectedElement>& outElements) const;
};

} // namespace roomforge

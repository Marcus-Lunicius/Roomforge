#include "RoomScanner.hpp"
#include <cmath>
#include <algorithm>
#include <map>

namespace roomforge {

RoomScanner::RoomScanner(float voxelSizeMeters)
    : voxelSize_(voxelSizeMeters) {}

void RoomScanner::reset() {
    worldPoints_.clear();
}

Vec3 RoomScanner::transformPoint(const Vec3& p, const std::array<float, 16>& m) const {
    return {
        m[0] * p.x + m[4] * p.y + m[8]  * p.z + m[12],
        m[1] * p.x + m[5] * p.y + m[9]  * p.z + m[13],
        m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]
    };
}

Vec3 RoomScanner::computeLocalNormal(const DepthFrame& frame, int u, int v) const {
    auto unproject = [&](int px, int py) -> Vec3 {
        float d = frame.depthMillimeters[py * frame.width + px] * 0.001f;
        return {
            (px - frame.cx) * d / frame.fx,
            -(py - frame.cy) * d / frame.fy,
            -d
        };
    };

    Vec3 c = unproject(u, v);
    Vec3 r = unproject(std::min(u + 1, frame.width - 1), v);
    Vec3 d = unproject(u, std::min(v + 1, frame.height - 1));

    Vec3 dx = r - c;
    Vec3 dy = d - c;

    // Cross product
    Vec3 n = {
        dx.y * dy.z - dx.z * dy.y,
        dx.z * dy.x - dx.x * dy.z,
        dx.x * dy.y - dx.y * dy.x
    };

    float len = std::sqrt(n.x * n.x + n.y * n.y + n.z * n.z);
    if (len > 1e-6f) {
        n = n * (1.0f / len);
    }
    return n;
}

void RoomScanner::processDepthFrame(const DepthFrame& frame, int stride) {
    if (!frame.depthMillimeters) return;

    for (int v = 1; v < frame.height - 1; v += stride) {
        for (int u = 1; u < frame.width - 1; u += stride) {
            uint16_t rawDepth = frame.depthMillimeters[v * frame.width + u];
            // Filter out invalid or too-far readings (> 5 meters)
            if (rawDepth == 0 || rawDepth > 5000) continue;

            float zMeters = rawDepth * 0.001f;
            Vec3 localPos = {
                (u - frame.cx) * zMeters / frame.fx,
                -(v - frame.cy) * zMeters / frame.fy,
                -zMeters
            };

            Vec3 localNorm = computeLocalNormal(frame, u, v);
            Vec3 worldPos = transformPoint(localPos, frame.cameraToWorld);

            // Rotate normal (zero translation)
            std::array<float, 16> rotOnly = frame.cameraToWorld;
            rotOnly[12] = rotOnly[13] = rotOnly[14] = 0.0f;
            Vec3 worldNorm = transformPoint(localNorm, rotOnly);

            worldPoints_.push_back({worldPos, worldNorm});
        }
    }
}

std::vector<DetectedElement> RoomScanner::analyzeRoom() {
    std::vector<DetectedElement> results;
    if (worldPoints_.empty()) return results;

    detectFloorsAndStairs(results);
    detectWallsAndDoors(results);
    return results;
}

void RoomScanner::detectFloorsAndStairs(std::vector<DetectedElement>& outElements) const {
    // Group upward-facing points (normal.y > 0.85) into 5cm elevation slices
    std::map<int, std::vector<Vec3>> elevationSlices;

    for (const auto& pt : worldPoints_) {
        if (pt.normal.y > 0.85f) {
            int sliceIndex = static_cast<int>(std::round(pt.position.y / 0.05f));
            elevationSlices[sliceIndex].push_back(pt.position);
        }
    }

    if (elevationSlices.empty()) return;

    // Find slice with the most points -> Primary Floor
    int floorSlice = elevationSlices.begin()->first;
    size_t maxPoints = 0;
    for (const auto& [slice, pts] : elevationSlices) {
        if (pts.size() > maxPoints) {
            maxPoints = pts.size();
            floorSlice = slice;
        }
    }

    for (const auto& [slice, pts] : elevationSlices) {
        if (pts.size() < 25) continue; // Ignore noise

        float minX = 1e9f, maxX = -1e9f, minZ = 1e9f, maxZ = -1e9f, sumY = 0.0f;
        for (const auto& p : pts) {
            minX = std::min(minX, p.x); maxX = std::max(maxX, p.x);
            minZ = std::min(minZ, p.z); maxZ = std::max(maxZ, p.z);
            sumY += p.y;
        }

        float avgY = sumY / pts.size();
        float heightAboveFloor = avgY - (floorSlice * 0.05f);

        DetectedElement elem;
        elem.center = {(minX + maxX) * 0.5f, avgY, (minZ + maxZ) * 0.5f};
        elem.dimensions = {maxX - minX, 0.02f, maxZ - minZ};
        elem.normal = {0.0f, 1.0f, 0.0f};
        elem.confidence = std::min(1.0f, static_cast<float>(pts.size()) / 200.0f);

        if (slice == floorSlice) {
            elem.type = StructureType::Floor;
            outElements.push_back(elem);
        } else if (heightAboveFloor >= 0.14f && heightAboveFloor <= 0.22f * 15) {
            // Standard stair riser height is ~15cm - 20cm (3 to 4 slices above previous)
            // Check if another horizontal plane exists ~15-20cm below it
            if (elevationSlices.count(slice - 3) || elevationSlices.count(slice - 4)) {
                elem.type = StructureType::StairTread;
                outElements.push_back(elem);
            }
        }
    }
}

void RoomScanner::detectWallsAndDoors(std::vector<DetectedElement>& outElements) const {
    // Cluster vertical surfaces (|normal.y| < 0.25) by quantized wall plane distance
    std::map<int, std::vector<OrientedPoint>> wallClusters;

    for (const auto& pt : worldPoints_) {
        if (std::abs(pt.normal.y) < 0.25f) {
            // Project position onto its normal to get signed distance from origin
            float planeDist = pt.position.x * pt.normal.x + pt.position.z * pt.normal.z;
            int bucket = static_cast<int>(std::round(planeDist / 0.15f));
            wallClusters[bucket].push_back(pt);
        }
    }

    for (const auto& [bucket, pts] : wallClusters) {
        if (pts.size() < 60) continue;

        float minX = 1e9f, maxX = -1e9f;
        float minY = 1e9f, maxY = -1e9f;
        float minZ = 1e9f, maxZ = -1e9f;
        Vec3 avgNorm{0, 0, 0};

        for (const auto& p : pts) {
            minX = std::min(minX, p.position.x); maxX = std::max(maxX, p.position.x);
            minY = std::min(minY, p.position.y); maxY = std::max(maxY, p.position.y);
            minZ = std::min(minZ, p.position.z); maxZ = std::max(maxZ, p.position.z);
            avgNorm = avgNorm + p.normal;
        }

        float wallHeight = maxY - minY;
        if (wallHeight < 1.2f) continue; // Filter out low furniture

        float nLen = std::sqrt(avgNorm.x * avgNorm.x + avgNorm.z * avgNorm.z);
        if (nLen > 1e-5f) avgNorm = avgNorm * (1.0f / nLen);

        DetectedElement wall;
        wall.type = StructureType::Wall;
        wall.center = {(minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f};
        wall.dimensions = {std::max(0.1f, maxX - minX), wallHeight, std::max(0.1f, maxZ - minZ)};
        wall.normal = avgNorm;
        wall.confidence = std::min(1.0f, static_cast<float>(pts.size()) / 300.0f);
        outElements.push_back(wall);

        // Door Detection Heuristic:
        // Look for an ~0.8m - 1.0m wide vertical void reaching the floor inside the wall span
        float span = std::hypot(maxX - minX, maxZ - minZ);
        if (span > 1.8f) {
            // Bin points along the wall's horizontal axis into 10cm columns
            int numBins = static_cast<int>(span / 0.10f);
            std::vector<int> columnCounts(numBins, 0);

            for (const auto& p : pts) {
                if (p.position.y < minY + 2.0f) { // Below standard 2.0m door lintel
                    float distAlong = std::hypot(p.position.x - minX, p.position.z - minZ);
                    int bin = std::min(numBins - 1, static_cast<int>(distAlong / 0.10f));
                    columnCounts[bin]++;
                }
            }

            // Find consecutive empty bins (7 to 11 bins = 0.7m to 1.1m wide opening)
            int emptyStreak = 0;
            for (int i = 0; i < numBins; ++i) {
                if (columnCounts[i] == 0) {
                    emptyStreak++;
                } else {
                    if (emptyStreak >= 7 && emptyStreak <= 11) {
                        float doorCenterRatio = (i - emptyStreak * 0.5f) / numBins;
                        DetectedElement door;
                        door.type = StructureType::DoorOpening;
                        door.center = {
                            minX + (maxX - minX) * doorCenterRatio,
                            minY + 1.05f, // Standard ~2.1m door height center
                            minZ + (maxZ - minZ) * doorCenterRatio
                        };
                        door.dimensions = {emptyStreak * 0.10f, 2.1f, 0.15f};
                        door.normal = avgNorm;
                        door.confidence = 0.75f;
                        outElements.push_back(door);
                    }
                    emptyStreak = 0;
                }
            }
        }
    }
}

} // namespace roomforge

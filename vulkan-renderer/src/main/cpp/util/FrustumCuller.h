#pragma once

#include <glm/glm.hpp>
#include <vector>
#include <array>
#include <memory>
#include <cstdint>

namespace qyik {

/// Axis-aligned bounding box.
struct AABB {
    glm::vec3 min{0.0f};
    glm::vec3 max{0.0f};

    [[nodiscard]] glm::vec3 center() const { return (min + max) * 0.5f; }
    [[nodiscard]] glm::vec3 extent() const { return (max - min) * 0.5f; }
};

/// A frustum defined by 6 planes (normals point inward).
struct Frustum {
    enum Plane { LEFT = 0, RIGHT, BOTTOM, TOP, NEAR, FAR, COUNT };
    std::array<glm::vec4, COUNT> planes; // (nx, ny, nz, d)

    /// Extract frustum planes from a view-projection matrix.
    void extractFromMatrix(const glm::mat4& viewProj);
};

/// Octree node for spatial acceleration of chunk visibility tests.
struct OctreeNode {
    AABB bounds;
    std::array<std::unique_ptr<OctreeNode>, 8> children;
    std::vector<int32_t> chunkIndices; // indices into an external chunk list
    bool isLeaf = true;
    uint8_t depth = 0;

    static constexpr uint8_t MAX_DEPTH = 6;
    static constexpr size_t  MAX_ITEMS_PER_LEAF = 8;
};

class FrustumCuller {
public:
    FrustumCuller() = default;
    ~FrustumCuller() = default;

    /// Initialise the octree covering the given world bounds.
    void init(const AABB& worldBounds);

    /// Insert a chunk AABB into the octree.
    void insertChunk(int32_t chunkIndex, const AABB& box);

    /// Remove a chunk from the octree.
    void removeChunk(int32_t chunkIndex);

    /// Clear the entire octree.
    void clear();

    /// Test a single AABB against the frustum.
    /// Returns true if the box is at least partially inside.
    [[nodiscard]] static bool testAABB(const Frustum& frustum, const AABB& box);

    /// Gather all chunk indices that intersect the given frustum.
    /// Uses the octree for acceleration.
    void queryVisible(const Frustum& frustum, std::vector<int32_t>& outVisible) const;

    /// Simple brute-force test (no octree) for a list of AABBs.
    static void cullBruteForce(const Frustum& frustum,
                               const std::vector<AABB>& boxes,
                               std::vector<int32_t>& outVisible);

private:
    void insertIntoNode(OctreeNode* node, int32_t chunkIndex, const AABB& box);
    void subdivide(OctreeNode* node);
    void queryNode(const OctreeNode* node, const Frustum& frustum,
                   std::vector<int32_t>& outVisible) const;

    /// Classify an AABB child octant.
    static int octantForPoint(const glm::vec3& center, const glm::vec3& point);

    std::unique_ptr<OctreeNode> root_;
};

} // namespace qyik

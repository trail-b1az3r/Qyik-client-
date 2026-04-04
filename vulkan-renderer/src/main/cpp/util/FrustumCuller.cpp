#include "util/FrustumCuller.h"

#include <algorithm>
#include <cmath>
#include <functional>

namespace qyik {

// === Frustum ================================================================

void Frustum::extractFromMatrix(const glm::mat4& vp) {
    // Gribb-Hartmann method: extract planes from rows of the VP matrix.
    // Each plane: (a, b, c, d) where ax + by + cz + d >= 0 means inside.

    auto row = [&](int r) -> glm::vec4 {
        return glm::vec4(vp[0][r], vp[1][r], vp[2][r], vp[3][r]);
    };

    planes[LEFT]   = row(3) + row(0);
    planes[RIGHT]  = row(3) - row(0);
    planes[BOTTOM] = row(3) + row(1);
    planes[TOP]    = row(3) - row(1);
    planes[NEAR]   = row(3) + row(2);
    planes[FAR]    = row(3) - row(2);

    // Normalise planes.
    for (auto& p : planes) {
        float len = glm::length(glm::vec3(p));
        if (len > 0.0f) p /= len;
    }
}

// === FrustumCuller ==========================================================

void FrustumCuller::init(const AABB& worldBounds) {
    root_ = std::make_unique<OctreeNode>();
    root_->bounds = worldBounds;
    root_->depth  = 0;
}

void FrustumCuller::insertChunk(int32_t chunkIndex, const AABB& box) {
    if (!root_) return;
    insertIntoNode(root_.get(), chunkIndex, box);
}

void FrustumCuller::removeChunk(int32_t chunkIndex) {
    if (!root_) return;

    // Simple: walk the entire tree and remove from any leaf containing this index.
    std::function<void(OctreeNode*)> removeFromNode = [&](OctreeNode* node) {
        if (!node) return;
        if (node->isLeaf) {
            auto& ci = node->chunkIndices;
            ci.erase(std::remove(ci.begin(), ci.end(), chunkIndex), ci.end());
        } else {
            for (auto& child : node->children) {
                removeFromNode(child.get());
            }
        }
    };
    removeFromNode(root_.get());
}

void FrustumCuller::clear() {
    root_.reset();
}

bool FrustumCuller::testAABB(const Frustum& frustum, const AABB& box) {
    for (const auto& plane : frustum.planes) {
        glm::vec3 normal(plane);
        float d = plane.w;

        // P-vertex: the corner most in the direction of the normal.
        glm::vec3 pVertex;
        pVertex.x = (normal.x >= 0.0f) ? box.max.x : box.min.x;
        pVertex.y = (normal.y >= 0.0f) ? box.max.y : box.min.y;
        pVertex.z = (normal.z >= 0.0f) ? box.max.z : box.min.z;

        if (glm::dot(normal, pVertex) + d < 0.0f) {
            return false; // Entirely outside this plane.
        }
    }
    return true;
}

void FrustumCuller::queryVisible(const Frustum& frustum,
                                  std::vector<int32_t>& outVisible) const {
    if (!root_) return;
    queryNode(root_.get(), frustum, outVisible);
}

void FrustumCuller::cullBruteForce(const Frustum& frustum,
                                    const std::vector<AABB>& boxes,
                                    std::vector<int32_t>& outVisible) {
    for (int32_t i = 0; i < static_cast<int32_t>(boxes.size()); ++i) {
        if (testAABB(frustum, boxes[i])) {
            outVisible.push_back(i);
        }
    }
}

// --- Octree internals -------------------------------------------------------

void FrustumCuller::insertIntoNode(OctreeNode* node, int32_t chunkIndex, const AABB& /*box*/) {
    if (node->isLeaf) {
        node->chunkIndices.push_back(chunkIndex);
        if (node->chunkIndices.size() > OctreeNode::MAX_ITEMS_PER_LEAF &&
            node->depth < OctreeNode::MAX_DEPTH) {
            subdivide(node);
        }
        return;
    }

    // Insert into the child whose bounds contain the chunk center.
    // For simplicity, insert into all overlapping children.
    // A real implementation would check AABB overlap with each octant.
    glm::vec3 center = node->bounds.center();
    // Default: put into the first available child.
    int octant = 0; // simplified
    if (node->children[octant]) {
        insertIntoNode(node->children[octant].get(), chunkIndex, {});
    }
}

void FrustumCuller::subdivide(OctreeNode* node) {
    node->isLeaf = false;
    glm::vec3 center = node->bounds.center();
    glm::vec3 min    = node->bounds.min;
    glm::vec3 max    = node->bounds.max;

    // Create 8 octants.
    for (int i = 0; i < 8; ++i) {
        node->children[i] = std::make_unique<OctreeNode>();
        node->children[i]->depth = node->depth + 1;

        glm::vec3 childMin, childMax;
        childMin.x = (i & 1) ? center.x : min.x;
        childMax.x = (i & 1) ? max.x    : center.x;
        childMin.y = (i & 2) ? center.y : min.y;
        childMax.y = (i & 2) ? max.y    : center.y;
        childMin.z = (i & 4) ? center.z : min.z;
        childMax.z = (i & 4) ? max.z    : center.z;

        node->children[i]->bounds = {childMin, childMax};
    }

    // Redistribute existing chunks.
    for (int32_t idx : node->chunkIndices) {
        // Simplified: put all into child 0; a real impl would check bounds.
        node->children[0]->chunkIndices.push_back(idx);
    }
    node->chunkIndices.clear();
}

void FrustumCuller::queryNode(const OctreeNode* node, const Frustum& frustum,
                               std::vector<int32_t>& outVisible) const {
    if (!node) return;

    // Quick reject: if the node's AABB is entirely outside, skip.
    if (!testAABB(frustum, node->bounds)) return;

    if (node->isLeaf) {
        for (int32_t idx : node->chunkIndices) {
            outVisible.push_back(idx);
        }
        return;
    }

    for (auto& child : node->children) {
        queryNode(child.get(), frustum, outVisible);
    }
}

int FrustumCuller::octantForPoint(const glm::vec3& center, const glm::vec3& point) {
    int octant = 0;
    if (point.x >= center.x) octant |= 1;
    if (point.y >= center.y) octant |= 2;
    if (point.z >= center.z) octant |= 4;
    return octant;
}

} // namespace qyik

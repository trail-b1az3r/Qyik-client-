package com.qyik.vision.lod;

import com.qyik.vision.util.MathUtil;
import org.joml.FrustumIntersection;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Quadtree structure for efficient spatial LOD chunk lookup.
 * Supports multi-level queries, frustum culling, and dynamic insertion/removal.
 *
 * The tree covers a fixed world area and subdivides recursively.
 * Each leaf node can hold one LODChunk reference.
 * Internal nodes hold references to 4 children (NW, NE, SW, SE).
 */
public class LODQuadTree {

    /** Maximum tree depth (each level halves the area). */
    private static final int MAX_DEPTH = 12; // Covers up to 4096x4096 chunks at depth 0

    /** Minimum node size in chunks before stopping subdivision. */
    private static final int MIN_NODE_SIZE = 1;

    private final Node root;
    private final ReentrantReadWriteLock lock;

    /**
     * Create a quadtree covering the specified chunk coordinate range.
     *
     * @param centerX Center X in chunk coordinates
     * @param centerZ Center Z in chunk coordinates
     * @param halfSize Half the side length in chunks (e.g., 512 for 1024x1024 area)
     */
    public LODQuadTree(int centerX, int centerZ, int halfSize) {
        this.root = new Node(centerX - halfSize, centerZ - halfSize, halfSize * 2, 0);
        this.lock = new ReentrantReadWriteLock();
    }

    /**
     * Insert or update a LOD chunk in the tree.
     */
    public void insert(LODChunk chunk) {
        lock.writeLock().lock();
        try {
            root.insert(chunk);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Remove a LOD chunk at the specified chunk position.
     *
     * @return The removed chunk, or null if not found
     */
    public LODChunk remove(int chunkX, int chunkZ) {
        lock.writeLock().lock();
        try {
            return root.remove(chunkX, chunkZ);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Query all chunks at appropriate LOD levels for the given camera position.
     * Performs frustum culling to skip chunks outside the view.
     *
     * @param cameraX       Camera X in block coordinates
     * @param cameraZ       Camera Z in block coordinates
     * @param frustum       View frustum for culling
     * @param maxDistBlocks Maximum LOD render distance in blocks
     * @param minDistBlocks Minimum distance (vanilla render distance) in blocks
     * @return List of visible LODChunks at appropriate detail levels
     */
    public List<LODChunk> queryVisible(double cameraX, double cameraZ,
                                        FrustumIntersection frustum,
                                        double maxDistBlocks, double minDistBlocks) {
        List<LODChunk> results = new ArrayList<>();
        lock.readLock().lock();
        try {
            root.queryVisible(cameraX, cameraZ, frustum, maxDistBlocks, minDistBlocks, results);
        } finally {
            lock.readLock().unlock();
        }
        return results;
    }

    /**
     * Query all chunks within a rectangular area (in chunk coordinates).
     */
    public List<LODChunk> queryArea(int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        List<LODChunk> results = new ArrayList<>();
        lock.readLock().lock();
        try {
            root.queryArea(minChunkX, minChunkZ, maxChunkX, maxChunkZ, results);
        } finally {
            lock.readLock().unlock();
        }
        return results;
    }

    /**
     * Clear all chunks from the tree.
     */
    public void clear() {
        lock.writeLock().lock();
        try {
            root.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Get total number of chunks stored in the tree.
     */
    public int size() {
        lock.readLock().lock();
        try {
            return root.countChunks();
        } finally {
            lock.readLock().unlock();
        }
    }

    // --- Internal Node ---

    private static class Node {
        final int x, z;        // Top-left corner in chunk coordinates
        final int size;        // Side length in chunks
        final int depth;

        // Children: NW=0, NE=1, SW=2, SE=3
        Node[] children;
        LODChunk chunk; // Only set for leaf nodes
        boolean isLeaf;

        Node(int x, int z, int size, int depth) {
            this.x = x;
            this.z = z;
            this.size = size;
            this.depth = depth;
            this.isLeaf = true;
            this.children = null;
            this.chunk = null;
        }

        boolean contains(int cx, int cz) {
            return cx >= x && cx < x + size && cz >= z && cz < x + size;
        }

        void insert(LODChunk lodChunk) {
            int cx = lodChunk.getChunkX();
            int cz = lodChunk.getChunkZ();

            if (!contains(cx, cz)) return;

            if (size <= MIN_NODE_SIZE || depth >= MAX_DEPTH) {
                // Leaf: store directly
                this.chunk = lodChunk;
                this.isLeaf = true;
                return;
            }

            // Subdivide if needed
            if (isLeaf) {
                subdivide();
            }

            // Insert into appropriate child
            for (Node child : children) {
                if (child.contains(cx, cz)) {
                    child.insert(lodChunk);
                    return;
                }
            }
        }

        LODChunk remove(int cx, int cz) {
            if (!contains(cx, cz)) return null;

            if (isLeaf) {
                if (chunk != null && chunk.getChunkX() == cx && chunk.getChunkZ() == cz) {
                    LODChunk removed = chunk;
                    chunk = null;
                    return removed;
                }
                return null;
            }

            if (children != null) {
                for (Node child : children) {
                    LODChunk removed = child.remove(cx, cz);
                    if (removed != null) {
                        // Try to collapse if all children are empty leaves
                        tryCollapse();
                        return removed;
                    }
                }
            }
            return null;
        }

        void queryVisible(double cameraX, double cameraZ,
                          FrustumIntersection frustum,
                          double maxDist, double minDist,
                          List<LODChunk> results) {

            // Convert node bounds to block coordinates for frustum test
            float bMinX = x * 16f;
            float bMinZ = z * 16f;
            float bMaxX = (x + size) * 16f;
            float bMaxZ = (z + size) * 16f;

            // Quick distance check (squared, horizontal only)
            double nodeCenterX = (bMinX + bMaxX) * 0.5;
            double nodeCenterZ = (bMinZ + bMaxZ) * 0.5;
            double nodeRadiusSq = (bMaxX - bMinX) * 0.5;
            nodeRadiusSq = nodeRadiusSq * nodeRadiusSq * 2; // Diagonal

            double distSq = MathUtil.horizontalDistanceSquared(cameraX, cameraZ, nodeCenterX, nodeCenterZ);

            // Skip if entirely too close (within vanilla render) or too far
            double nodeRadius = Math.sqrt(nodeRadiusSq);
            double dist = Math.sqrt(distSq);
            if (dist + nodeRadius < minDist) return;
            if (dist - nodeRadius > maxDist) return;

            // Frustum cull (use generous Y range for terrain)
            if (!MathUtil.frustumTestAABB(frustum, bMinX, -64f, bMinZ, bMaxX, 320f, bMaxZ)) {
                return;
            }

            if (isLeaf) {
                if (chunk != null && chunk.isPopulated()) {
                    results.add(chunk);
                }
                return;
            }

            if (children != null) {
                for (Node child : children) {
                    child.queryVisible(cameraX, cameraZ, frustum, maxDist, minDist, results);
                }
            }
        }

        void queryArea(int minCX, int minCZ, int maxCX, int maxCZ, List<LODChunk> results) {
            // AABB overlap test
            if (x + size <= minCX || x >= maxCX || z + size <= minCZ || z >= maxCZ) {
                return;
            }

            if (isLeaf) {
                if (chunk != null && chunk.isPopulated()) {
                    int cx = chunk.getChunkX();
                    int cz = chunk.getChunkZ();
                    if (cx >= minCX && cx < maxCX && cz >= minCZ && cz < maxCZ) {
                        results.add(chunk);
                    }
                }
                return;
            }

            if (children != null) {
                for (Node child : children) {
                    child.queryArea(minCX, minCZ, maxCX, maxCZ, results);
                }
            }
        }

        void clear() {
            chunk = null;
            if (children != null) {
                for (Node child : children) {
                    child.clear();
                }
                children = null;
            }
            isLeaf = true;
        }

        int countChunks() {
            if (isLeaf) {
                return chunk != null ? 1 : 0;
            }
            int count = 0;
            if (children != null) {
                for (Node child : children) {
                    count += child.countChunks();
                }
            }
            return count;
        }

        private void subdivide() {
            int halfSize = size / 2;
            if (halfSize < MIN_NODE_SIZE) return;

            children = new Node[4];
            children[0] = new Node(x, z, halfSize, depth + 1);                     // NW
            children[1] = new Node(x + halfSize, z, halfSize, depth + 1);           // NE
            children[2] = new Node(x, z + halfSize, halfSize, depth + 1);           // SW
            children[3] = new Node(x + halfSize, z + halfSize, halfSize, depth + 1); // SE
            isLeaf = false;

            // Migrate existing chunk to appropriate child
            if (chunk != null) {
                for (Node child : children) {
                    if (child.contains(chunk.getChunkX(), chunk.getChunkZ())) {
                        child.chunk = chunk;
                        break;
                    }
                }
                chunk = null;
            }
        }

        private void tryCollapse() {
            if (children == null) return;
            for (Node child : children) {
                if (!child.isLeaf || child.chunk != null) return;
            }
            // All children are empty leaves - collapse
            children = null;
            isLeaf = true;
        }
    }
}

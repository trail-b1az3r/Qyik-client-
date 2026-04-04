package com.qyik.water.physics;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.util.*;

/**
 * Detects connected water bodies in loaded chunks using BFS flood fill.
 * Identifies oceans, rivers, lakes, and pools, tracking surface Y levels.
 * Updates incrementally as chunks load/unload.
 */
public class WaterBodyDetector {

    /**
     * Represents a detected water body with its bounding region and surface level.
     */
    public static class WaterBody {
        public final long id;
        public final int minX, minZ, maxX, maxZ;
        public final int surfaceY;
        public final int blockCount;
        public final WaterBodyType type;

        public WaterBody(long id, int minX, int minZ, int maxX, int maxZ, int surfaceY, int blockCount) {
            this.id = id;
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
            this.surfaceY = surfaceY;
            this.blockCount = blockCount;
            this.type = classifyType(maxX - minX, maxZ - minZ, blockCount);
        }

        private static WaterBodyType classifyType(int extentX, int extentZ, int count) {
            int maxExtent = Math.max(extentX, extentZ);
            if (count > 4096) return WaterBodyType.OCEAN;
            if (maxExtent > 64 && count > 256) return WaterBodyType.RIVER;
            if (count > 64) return WaterBodyType.LAKE;
            return WaterBodyType.POOL;
        }

        public int getWidth() { return maxX - minX + 1; }
        public int getDepth() { return maxZ - minZ + 1; }
    }

    public enum WaterBodyType {
        OCEAN, RIVER, LAKE, POOL
    }

    private final Map<Long, WaterBody> waterBodies = new HashMap<>();
    private final Set<ChunkPos> scannedChunks = new HashSet<>();
    private long nextBodyId = 1;

    // Tracks which grid cells have been visited during flood fill
    private final Set<Long> visitedBlocks = new HashSet<>();

    /**
     * Updates water body detection around the player position.
     * Scans newly loaded chunks and removes bodies from unloaded chunks.
     *
     * @param world             the client world
     * @param playerPos         player block position
     * @param maxDistanceChunks maximum simulation distance in chunks
     */
    public void update(World world, BlockPos playerPos, int maxDistanceChunks) {
        ChunkPos playerChunk = new ChunkPos(playerPos);

        // Determine which chunks should be scanned
        Set<ChunkPos> desiredChunks = new HashSet<>();
        for (int dx = -maxDistanceChunks; dx <= maxDistanceChunks; dx++) {
            for (int dz = -maxDistanceChunks; dz <= maxDistanceChunks; dz++) {
                ChunkPos cp = new ChunkPos(playerChunk.x + dx, playerChunk.z + dz);
                if (world.isChunkLoaded(cp.x, cp.z)) {
                    desiredChunks.add(cp);
                }
            }
        }

        // Remove scanned chunks that are now out of range
        Set<ChunkPos> toRemove = new HashSet<>();
        for (ChunkPos cp : scannedChunks) {
            if (!desiredChunks.contains(cp)) {
                toRemove.add(cp);
            }
        }
        for (ChunkPos cp : toRemove) {
            scannedChunks.remove(cp);
        }

        // Scan new chunks that haven't been processed yet
        Set<ChunkPos> toScan = new HashSet<>();
        for (ChunkPos cp : desiredChunks) {
            if (!scannedChunks.contains(cp)) {
                toScan.add(cp);
            }
        }

        if (!toScan.isEmpty()) {
            // Rebuild water bodies including new chunks
            rebuildWaterBodies(world, desiredChunks, playerPos);
            scannedChunks.addAll(toScan);
        }
    }

    /**
     * Rebuilds all water bodies from scratch across the given chunk set.
     * Uses BFS flood fill to find connected water surfaces.
     */
    private void rebuildWaterBodies(World world, Set<ChunkPos> chunks, BlockPos playerPos) {
        waterBodies.clear();
        visitedBlocks.clear();

        for (ChunkPos cp : chunks) {
            int startX = cp.getStartX();
            int startZ = cp.getStartZ();

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = startX + x;
                    int worldZ = startZ + z;

                    // Search for water surface: scan Y levels near sea level and player Y
                    for (int y = Math.max(world.getBottomY(), playerPos.getY() - 32);
                         y < Math.min(world.getTopYInclusive(), playerPos.getY() + 32); y++) {

                        BlockPos pos = new BlockPos(worldX, y, worldZ);
                        long key = pos.asLong();
                        if (visitedBlocks.contains(key)) continue;

                        if (isWaterSurface(world, pos)) {
                            WaterBody body = floodFillWaterBody(world, pos, chunks);
                            if (body != null && body.blockCount >= 4) {
                                waterBodies.put(body.id, body);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * BFS flood fill to find all connected water surface blocks.
     */
    private WaterBody floodFillWaterBody(World world, BlockPos start, Set<ChunkPos> validChunks) {
        Queue<BlockPos> queue = new LinkedList<>();
        List<BlockPos> members = new ArrayList<>();

        queue.add(start);
        visitedBlocks.add(start.asLong());

        int minX = start.getX(), maxX = start.getX();
        int minZ = start.getZ(), maxZ = start.getZ();
        int surfaceY = start.getY();
        int maxFloodSize = 256 * 256; // cap to prevent infinite fills for oceans

        while (!queue.isEmpty() && members.size() < maxFloodSize) {
            BlockPos current = queue.poll();
            members.add(current);

            minX = Math.min(minX, current.getX());
            maxX = Math.max(maxX, current.getX());
            minZ = Math.min(minZ, current.getZ());
            maxZ = Math.max(maxZ, current.getZ());

            // Check 4 horizontal neighbors (water surface is 2D)
            for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                BlockPos neighbor = new BlockPos(current.getX() + dir[0], surfaceY, current.getZ() + dir[1]);
                long key = neighbor.asLong();

                if (visitedBlocks.contains(key)) continue;

                ChunkPos ncp = new ChunkPos(neighbor);
                if (!validChunks.contains(ncp)) continue;

                if (isWaterSurface(world, neighbor)) {
                    visitedBlocks.add(key);
                    queue.add(neighbor);
                }
            }
        }

        if (members.isEmpty()) return null;

        long id = nextBodyId++;
        return new WaterBody(id, minX, minZ, maxX, maxZ, surfaceY, members.size());
    }

    /**
     * Checks if a position is a water surface block (water with air or non-water above).
     */
    private boolean isWaterSurface(World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.getFluidState().isOf(Fluids.WATER) && !state.getFluidState().isOf(Fluids.FLOWING_WATER)) {
            return false;
        }
        // Check if this is the surface (block above is not water)
        BlockState above = world.getBlockState(pos.up());
        return !above.getFluidState().isOf(Fluids.WATER) && !above.getFluidState().isOf(Fluids.FLOWING_WATER);
    }

    /**
     * Gets the water body containing the given world position, if any.
     */
    public WaterBody getWaterBodyAt(double worldX, double worldZ) {
        int x = (int) Math.floor(worldX);
        int z = (int) Math.floor(worldZ);
        for (WaterBody body : waterBodies.values()) {
            if (x >= body.minX && x <= body.maxX && z >= body.minZ && z <= body.maxZ) {
                return body;
            }
        }
        return null;
    }

    /**
     * Gets all detected water bodies.
     */
    public Collection<WaterBody> getWaterBodies() {
        return waterBodies.values();
    }

    /**
     * Forces a rescan of water bodies (e.g., after block change near water).
     */
    public void invalidate() {
        scannedChunks.clear();
    }
}

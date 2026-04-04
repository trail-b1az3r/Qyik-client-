package com.qyik.vision.chunk;

import com.qyik.vision.QyikVision;
import com.qyik.vision.lod.LODWorld;
import com.qyik.vision.util.ColorUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.MapColor;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Extracts LOD-relevant data from loaded Minecraft chunks.
 * Samples the top block type, height, biome, light level, and water presence
 * for each column in a chunk, then feeds the data into the LODWorld system.
 */
public class ChunkDataExtractor {

    private final LODWorld lodWorld;

    public ChunkDataExtractor(LODWorld lodWorld) {
        this.lodWorld = lodWorld;
    }

    /**
     * Extract LOD data from a loaded chunk and submit it to the LOD world.
     * Called on chunk load events from the mixin.
     *
     * @param world The client world
     * @param chunk The loaded chunk
     */
    public void extractChunkData(World world, WorldChunk chunk) {
        if (world == null || chunk == null) return;

        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;

        try {
            short[] heightmap = new short[256];
            int[] colormap = new int[256];
            int[] biomeData = new int[256];
            byte[] lightmap = new byte[256];
            short[] waterLevel = new short[256];

            Heightmap worldSurface = chunk.getHeightmap(Heightmap.Type.WORLD_SURFACE);
            Heightmap motionBlocking = chunk.getHeightmap(Heightmap.Type.MOTION_BLOCKING);

            BlockPos.Mutable mutablePos = new BlockPos.Mutable();

            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    int idx = lz * 16 + lx;
                    int blockX = chunkX * 16 + lx;
                    int blockZ = chunkZ * 16 + lz;

                    // Get surface height
                    int surfaceY = worldSurface.get(lx, lz);
                    int motionBlockY = motionBlocking.get(lx, lz);
                    heightmap[idx] = (short) surfaceY;

                    // Get top block and its color
                    mutablePos.set(blockX, surfaceY - 1, blockZ);
                    BlockState topBlock = chunk.getBlockState(mutablePos);
                    colormap[idx] = getBlockColor(topBlock, world, mutablePos);

                    // Biome data
                    // Biome is sampled at quarter-resolution in MC, but we approximate per column
                    RegistryEntry<Biome> biomeEntry = world.getBiome(mutablePos);
                    biomeData[idx] = getBiomeIndex(biomeEntry);

                    // Apply biome tinting to grass/foliage blocks
                    if (isGrassBlock(topBlock)) {
                        int biomeGrassColor = biomeEntry.value().getGrassColorAt(blockX, blockZ);
                        colormap[idx] = biomeGrassColor | 0xFF000000;
                    } else if (isFoliageBlock(topBlock)) {
                        int biomeFoliageColor = biomeEntry.value().getFoliageColor();
                        colormap[idx] = biomeFoliageColor | 0xFF000000;
                    }

                    // Light level (combined sky + block light)
                    lightmap[idx] = (byte) Math.max(
                        world.getLightLevel(net.minecraft.world.LightType.SKY, mutablePos.up()),
                        world.getLightLevel(net.minecraft.world.LightType.BLOCK, mutablePos.up())
                    );

                    // Water detection
                    if (motionBlockY > surfaceY) {
                        // Motion-blocking height > world surface suggests water
                        mutablePos.set(blockX, motionBlockY - 1, blockZ);
                        BlockState blockAtMotion = chunk.getBlockState(mutablePos);
                        if (isWaterBlock(blockAtMotion)) {
                            waterLevel[idx] = (short) motionBlockY;
                            // Set water color from biome
                            int biomeWaterColor = biomeEntry.value().getWaterColor();
                            colormap[idx] = ColorUtil.blend(colormap[idx],
                                biomeWaterColor | 0xFF000000, 0.6f);
                        }
                    } else {
                        // Check for water at surface level too
                        mutablePos.set(blockX, surfaceY, blockZ);
                        BlockState surfBlock = chunk.getBlockState(mutablePos);
                        if (isWaterBlock(surfBlock)) {
                            waterLevel[idx] = (short) surfaceY;
                        }
                    }
                }
            }

            // Submit to LOD world for background processing
            lodWorld.submitChunkData(chunkX, chunkZ, heightmap, colormap,
                                     biomeData, lightmap, waterLevel);

        } catch (Exception e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to extract chunk data at ({}, {})",
                chunkX, chunkZ, e);
        }
    }

    /**
     * Called when a chunk is unloaded. We keep the LOD data but mark it as from-cache.
     */
    public void onChunkUnload(int chunkX, int chunkZ) {
        // LOD data is retained - it's the whole point of the mod.
        // The LODWorld handles cache eviction based on distance.
    }

    /**
     * Get an approximate ARGB color for a block state.
     * Uses the MapColor system as a fast approximation.
     */
    private int getBlockColor(BlockState state, World world, BlockPos pos) {
        if (state.isAir()) {
            return ColorUtil.packRGB(135, 206, 235); // Sky blue for air
        }

        MapColor mapColor = state.getMapColor(world, pos);
        if (mapColor == MapColor.CLEAR) {
            return ColorUtil.packRGB(128, 128, 128); // Gray fallback
        }

        // MapColor.color is the RGB int
        int rgb = mapColor.color;
        return rgb | 0xFF000000; // Add full alpha
    }

    /**
     * Check if a block is a grass-type block that needs biome tinting.
     */
    private boolean isGrassBlock(BlockState state) {
        return state.isOf(Blocks.GRASS_BLOCK) ||
               state.isOf(Blocks.SHORT_GRASS) ||
               state.isOf(Blocks.TALL_GRASS) ||
               state.isOf(Blocks.FERN) ||
               state.isOf(Blocks.LARGE_FERN);
    }

    /**
     * Check if a block is a foliage-type block that needs biome tinting.
     */
    private boolean isFoliageBlock(BlockState state) {
        return state.isOf(Blocks.OAK_LEAVES) ||
               state.isOf(Blocks.BIRCH_LEAVES) ||
               state.isOf(Blocks.SPRUCE_LEAVES) ||
               state.isOf(Blocks.JUNGLE_LEAVES) ||
               state.isOf(Blocks.ACACIA_LEAVES) ||
               state.isOf(Blocks.DARK_OAK_LEAVES) ||
               state.isOf(Blocks.MANGROVE_LEAVES) ||
               state.isOf(Blocks.CHERRY_LEAVES) ||
               state.isOf(Blocks.VINE);
    }

    /**
     * Check if a block is water.
     */
    private boolean isWaterBlock(BlockState state) {
        return state.isOf(Blocks.WATER);
    }

    /**
     * Get a numeric biome index from a registry entry.
     * This is a simplified approach - we hash the biome name.
     */
    private int getBiomeIndex(RegistryEntry<Biome> biomeEntry) {
        return biomeEntry.getKey()
            .map(key -> key.getValue().toString().hashCode() & 0xFF)
            .orElse(0);
    }
}

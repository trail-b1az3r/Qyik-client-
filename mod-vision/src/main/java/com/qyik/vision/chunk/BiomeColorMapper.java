package com.qyik.vision.chunk;

import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;

import java.util.HashMap;
import java.util.Map;

/**
 * Maps Minecraft biome identifiers to average grass, foliage, and water colors.
 * Uses hardcoded color tables for all vanilla biomes plus temperature/humidity
 * based color gradients for unknown biomes.
 */
public class BiomeColorMapper {

    /** Grass colors per biome name. */
    private static final Map<String, Integer> GRASS_COLORS = new HashMap<>();

    /** Foliage colors per biome name. */
    private static final Map<String, Integer> FOLIAGE_COLORS = new HashMap<>();

    /** Water colors per biome name. */
    private static final Map<String, Integer> WATER_COLORS = new HashMap<>();

    /** Default colors for unknown biomes. */
    private static final int DEFAULT_GRASS = ColorUtil.packRGB(124, 189, 107);
    private static final int DEFAULT_FOLIAGE = ColorUtil.packRGB(98, 168, 82);
    private static final int DEFAULT_WATER = ColorUtil.packRGB(63, 118, 228);

    static {
        // --- Plains / Generic ---
        putBiome("minecraft:plains",
            ColorUtil.packRGB(145, 189, 89),
            ColorUtil.packRGB(119, 171, 65),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:sunflower_plains",
            ColorUtil.packRGB(145, 189, 89),
            ColorUtil.packRGB(119, 171, 65),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:meadow",
            ColorUtil.packRGB(131, 197, 75),
            ColorUtil.packRGB(99, 173, 55),
            ColorUtil.packRGB(56, 118, 224));

        // --- Forest ---
        putBiome("minecraft:forest",
            ColorUtil.packRGB(121, 192, 90),
            ColorUtil.packRGB(89, 166, 60),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:flower_forest",
            ColorUtil.packRGB(121, 192, 90),
            ColorUtil.packRGB(89, 166, 60),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:birch_forest",
            ColorUtil.packRGB(136, 194, 105),
            ColorUtil.packRGB(108, 176, 77),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:old_growth_birch_forest",
            ColorUtil.packRGB(136, 194, 105),
            ColorUtil.packRGB(108, 176, 77),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:dark_forest",
            ColorUtil.packRGB(80, 124, 48),
            ColorUtil.packRGB(56, 104, 30),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:cherry_grove",
            ColorUtil.packRGB(182, 219, 136),
            ColorUtil.packRGB(182, 141, 164),
            ColorUtil.packRGB(88, 138, 232));

        // --- Taiga ---
        putBiome("minecraft:taiga",
            ColorUtil.packRGB(134, 183, 101),
            ColorUtil.packRGB(104, 160, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:old_growth_pine_taiga",
            ColorUtil.packRGB(134, 183, 101),
            ColorUtil.packRGB(104, 160, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:old_growth_spruce_taiga",
            ColorUtil.packRGB(134, 183, 101),
            ColorUtil.packRGB(104, 160, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:snowy_taiga",
            ColorUtil.packRGB(128, 180, 151),
            ColorUtil.packRGB(96, 161, 123),
            ColorUtil.packRGB(63, 118, 228));

        // --- Jungle ---
        putBiome("minecraft:jungle",
            ColorUtil.packRGB(89, 201, 60),
            ColorUtil.packRGB(48, 183, 23),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:sparse_jungle",
            ColorUtil.packRGB(100, 196, 72),
            ColorUtil.packRGB(63, 179, 40),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:bamboo_jungle",
            ColorUtil.packRGB(89, 201, 60),
            ColorUtil.packRGB(48, 183, 23),
            ColorUtil.packRGB(63, 118, 228));

        // --- Desert ---
        putBiome("minecraft:desert",
            ColorUtil.packRGB(210, 195, 140),
            ColorUtil.packRGB(174, 164, 115),
            ColorUtil.packRGB(63, 118, 228));

        // --- Savanna ---
        putBiome("minecraft:savanna",
            ColorUtil.packRGB(191, 183, 85),
            ColorUtil.packRGB(174, 164, 42),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:savanna_plateau",
            ColorUtil.packRGB(191, 183, 85),
            ColorUtil.packRGB(174, 164, 42),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:windswept_savanna",
            ColorUtil.packRGB(191, 183, 85),
            ColorUtil.packRGB(174, 164, 42),
            ColorUtil.packRGB(63, 118, 228));

        // --- Badlands ---
        putBiome("minecraft:badlands",
            ColorUtil.packRGB(164, 100, 34),
            ColorUtil.packRGB(158, 129, 77),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:eroded_badlands",
            ColorUtil.packRGB(164, 100, 34),
            ColorUtil.packRGB(158, 129, 77),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:wooded_badlands",
            ColorUtil.packRGB(164, 100, 34),
            ColorUtil.packRGB(158, 129, 77),
            ColorUtil.packRGB(63, 118, 228));

        // --- Snowy ---
        putBiome("minecraft:snowy_plains",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:snowy_slopes",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:snowy_beach",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(170, 190, 228));
        putBiome("minecraft:ice_spikes",
            ColorUtil.packRGB(200, 230, 230),
            ColorUtil.packRGB(160, 210, 210),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:frozen_river",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(147, 178, 234));
        putBiome("minecraft:frozen_ocean",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(57, 56, 201));
        putBiome("minecraft:deep_frozen_ocean",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(57, 56, 201));

        // --- Mountains / Windswept ---
        putBiome("minecraft:windswept_hills",
            ColorUtil.packRGB(130, 180, 100),
            ColorUtil.packRGB(100, 158, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:windswept_gravelly_hills",
            ColorUtil.packRGB(130, 180, 100),
            ColorUtil.packRGB(100, 158, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:windswept_forest",
            ColorUtil.packRGB(130, 180, 100),
            ColorUtil.packRGB(100, 158, 72),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:stony_peaks",
            ColorUtil.packRGB(150, 170, 130),
            ColorUtil.packRGB(120, 148, 100),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:jagged_peaks",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:frozen_peaks",
            ColorUtil.packRGB(200, 220, 210),
            ColorUtil.packRGB(160, 200, 180),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:grove",
            ColorUtil.packRGB(150, 200, 160),
            ColorUtil.packRGB(120, 178, 130),
            ColorUtil.packRGB(63, 118, 228));

        // --- Ocean ---
        putBiome("minecraft:ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:deep_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(48, 96, 216));
        putBiome("minecraft:warm_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(67, 213, 238));
        putBiome("minecraft:lukewarm_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(69, 173, 242));
        putBiome("minecraft:deep_lukewarm_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(69, 173, 242));
        putBiome("minecraft:cold_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(61, 87, 214));
        putBiome("minecraft:deep_cold_ocean",
            ColorUtil.packRGB(100, 150, 100),
            ColorUtil.packRGB(70, 130, 70),
            ColorUtil.packRGB(61, 87, 214));

        // --- Beach / River ---
        putBiome("minecraft:beach",
            ColorUtil.packRGB(172, 189, 120),
            ColorUtil.packRGB(140, 168, 92),
            ColorUtil.packRGB(97, 148, 232));
        putBiome("minecraft:stony_shore",
            ColorUtil.packRGB(150, 170, 130),
            ColorUtil.packRGB(120, 148, 100),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:river",
            ColorUtil.packRGB(140, 185, 105),
            ColorUtil.packRGB(110, 165, 78),
            ColorUtil.packRGB(63, 118, 228));

        // --- Swamp ---
        putBiome("minecraft:swamp",
            ColorUtil.packRGB(106, 112, 57),
            ColorUtil.packRGB(73, 94, 36),
            ColorUtil.packRGB(97, 123, 100));
        putBiome("minecraft:mangrove_swamp",
            ColorUtil.packRGB(106, 112, 57),
            ColorUtil.packRGB(73, 94, 36),
            ColorUtil.packRGB(58, 122, 106));

        // --- Mushroom ---
        putBiome("minecraft:mushroom_fields",
            ColorUtil.packRGB(141, 189, 90),
            ColorUtil.packRGB(110, 168, 62),
            ColorUtil.packRGB(63, 118, 228));

        // --- Nether ---
        putBiome("minecraft:nether_wastes",
            ColorUtil.packRGB(130, 48, 40),
            ColorUtil.packRGB(110, 38, 30),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:soul_sand_valley",
            ColorUtil.packRGB(75, 60, 50),
            ColorUtil.packRGB(55, 44, 36),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:crimson_forest",
            ColorUtil.packRGB(170, 48, 50),
            ColorUtil.packRGB(148, 38, 40),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:warped_forest",
            ColorUtil.packRGB(22, 126, 134),
            ColorUtil.packRGB(18, 108, 116),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:basalt_deltas",
            ColorUtil.packRGB(80, 80, 80),
            ColorUtil.packRGB(60, 60, 60),
            ColorUtil.packRGB(63, 118, 228));

        // --- End ---
        putBiome("minecraft:the_end",
            ColorUtil.packRGB(130, 130, 90),
            ColorUtil.packRGB(100, 100, 70),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:end_highlands",
            ColorUtil.packRGB(130, 130, 90),
            ColorUtil.packRGB(100, 100, 70),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:end_midlands",
            ColorUtil.packRGB(130, 130, 90),
            ColorUtil.packRGB(100, 100, 70),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:end_barrens",
            ColorUtil.packRGB(130, 130, 90),
            ColorUtil.packRGB(100, 100, 70),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:small_end_islands",
            ColorUtil.packRGB(130, 130, 90),
            ColorUtil.packRGB(100, 100, 70),
            ColorUtil.packRGB(63, 118, 228));

        // --- Deep Dark / Caves ---
        putBiome("minecraft:deep_dark",
            ColorUtil.packRGB(60, 80, 70),
            ColorUtil.packRGB(40, 60, 50),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:lush_caves",
            ColorUtil.packRGB(100, 200, 80),
            ColorUtil.packRGB(75, 180, 55),
            ColorUtil.packRGB(63, 118, 228));
        putBiome("minecraft:dripstone_caves",
            ColorUtil.packRGB(150, 140, 110),
            ColorUtil.packRGB(120, 112, 85),
            ColorUtil.packRGB(63, 118, 228));
    }

    private static void putBiome(String name, int grass, int foliage, int water) {
        GRASS_COLORS.put(name, grass);
        FOLIAGE_COLORS.put(name, foliage);
        WATER_COLORS.put(name, water);
    }

    /**
     * Get the grass color for a biome.
     */
    public static int getGrassColor(String biomeName) {
        return GRASS_COLORS.getOrDefault(biomeName, DEFAULT_GRASS);
    }

    /**
     * Get the foliage color for a biome.
     */
    public static int getFoliageColor(String biomeName) {
        return FOLIAGE_COLORS.getOrDefault(biomeName, DEFAULT_FOLIAGE);
    }

    /**
     * Get the water color for a biome.
     */
    public static int getWaterColor(String biomeName) {
        return WATER_COLORS.getOrDefault(biomeName, DEFAULT_WATER);
    }

    /**
     * Get a blended grass color from multiple neighboring biomes.
     * Used for biome boundary blending.
     *
     * @param biomeNames Array of neighboring biome names
     * @return Blended grass color
     */
    public static int getBlendedGrassColor(String... biomeNames) {
        if (biomeNames == null || biomeNames.length == 0) return DEFAULT_GRASS;
        if (biomeNames.length == 1) return getGrassColor(biomeNames[0]);

        int[] colors = new int[biomeNames.length];
        for (int i = 0; i < biomeNames.length; i++) {
            colors[i] = getGrassColor(biomeNames[i]);
        }
        return ColorUtil.average(colors);
    }

    /**
     * Get a blended water color from multiple neighboring biomes.
     */
    public static int getBlendedWaterColor(String... biomeNames) {
        if (biomeNames == null || biomeNames.length == 0) return DEFAULT_WATER;
        if (biomeNames.length == 1) return getWaterColor(biomeNames[0]);

        int[] colors = new int[biomeNames.length];
        for (int i = 0; i < biomeNames.length; i++) {
            colors[i] = getWaterColor(biomeNames[i]);
        }
        return ColorUtil.average(colors);
    }

    /**
     * Get grass color from temperature and humidity values.
     * Fallback for biomes not in the hardcoded table.
     *
     * @param temperature Biome temperature (0.0 = cold, 2.0 = hot)
     * @param downfall    Biome downfall/humidity (0.0 = dry, 1.0 = wet)
     * @return Grass color ARGB
     */
    public static int getGrassColorFromClimate(float temperature, float downfall) {
        // Clamp to valid range matching Minecraft's grass color map
        temperature = MathUtil.clamp(temperature, 0.0f, 1.0f);
        downfall = MathUtil.clamp(downfall, 0.0f, 1.0f);
        downfall *= temperature; // Minecraft's triangular constraint

        return ColorUtil.getGrassColorFromClimate(temperature, downfall);
    }

    /**
     * Check if a biome is known (has a color mapping).
     */
    public static boolean isKnownBiome(String biomeName) {
        return GRASS_COLORS.containsKey(biomeName);
    }
}

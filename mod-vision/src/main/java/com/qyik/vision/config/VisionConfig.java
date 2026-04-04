package com.qyik.vision.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.qyik.vision.QyikVision;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuration for Qyik 20:20 Vision LOD rendering.
 * Persisted as JSON in the Fabric config directory.
 */
public class VisionConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE = "qyik-vision.json";

    // LOD render distances (in chunks)
    private int lodRenderDistance = 256;
    private int maxLodRenderDistance = 512;

    // Quality preset: "performance", "balanced", "quality", "ultra"
    private String lodQualityPreset = "balanced";

    // Rendering features
    private boolean atmosphericScattering = true;
    private boolean seamStitching = true;
    private boolean cloudShadows = false;
    private boolean transitionSmoothing = true;
    private boolean verticalDetail = true;
    private boolean waterRendering = true;
    private boolean biomeBlending = true;

    // Fog
    private float fogDensity = 1.0f;

    // Performance
    private int diskCacheSizeMB = 2048;
    private int generationThreads = 2;

    // --- Getters ---

    public int getLodRenderDistance() {
        return lodRenderDistance;
    }

    public int getMaxLodRenderDistance() {
        return maxLodRenderDistance;
    }

    public String getLodQualityPreset() {
        return lodQualityPreset;
    }

    public boolean isAtmosphericScattering() {
        return atmosphericScattering;
    }

    public boolean isSeamStitching() {
        return seamStitching;
    }

    public boolean isCloudShadows() {
        return cloudShadows;
    }

    public boolean isTransitionSmoothing() {
        return transitionSmoothing;
    }

    public boolean isVerticalDetail() {
        return verticalDetail;
    }

    public boolean isWaterRendering() {
        return waterRendering;
    }

    public boolean isBiomeBlending() {
        return biomeBlending;
    }

    public float getFogDensity() {
        return fogDensity;
    }

    public int getDiskCacheSizeMB() {
        return diskCacheSizeMB;
    }

    public int getGenerationThreads() {
        return generationThreads;
    }

    /**
     * Get LOD render distance in blocks.
     */
    public int getLodRenderDistanceBlocks() {
        return lodRenderDistance * 16;
    }

    /**
     * Get maximum LOD render distance in blocks.
     */
    public int getMaxLodRenderDistanceBlocks() {
        return maxLodRenderDistance * 16;
    }

    // --- Setters ---

    public void setLodRenderDistance(int lodRenderDistance) {
        this.lodRenderDistance = Math.max(16, Math.min(maxLodRenderDistance, lodRenderDistance));
    }

    public void setMaxLodRenderDistance(int maxLodRenderDistance) {
        this.maxLodRenderDistance = Math.max(32, Math.min(512, maxLodRenderDistance));
    }

    public void setLodQualityPreset(String preset) {
        this.lodQualityPreset = preset;
        applyPreset(preset);
    }

    public void setAtmosphericScattering(boolean atmosphericScattering) {
        this.atmosphericScattering = atmosphericScattering;
    }

    public void setSeamStitching(boolean seamStitching) {
        this.seamStitching = seamStitching;
    }

    public void setCloudShadows(boolean cloudShadows) {
        this.cloudShadows = cloudShadows;
    }

    public void setTransitionSmoothing(boolean transitionSmoothing) {
        this.transitionSmoothing = transitionSmoothing;
    }

    public void setVerticalDetail(boolean verticalDetail) {
        this.verticalDetail = verticalDetail;
    }

    public void setWaterRendering(boolean waterRendering) {
        this.waterRendering = waterRendering;
    }

    public void setBiomeBlending(boolean biomeBlending) {
        this.biomeBlending = biomeBlending;
    }

    public void setFogDensity(float fogDensity) {
        this.fogDensity = Math.max(0.1f, Math.min(5.0f, fogDensity));
    }

    public void setDiskCacheSizeMB(int diskCacheSizeMB) {
        this.diskCacheSizeMB = Math.max(128, Math.min(8192, diskCacheSizeMB));
    }

    public void setGenerationThreads(int generationThreads) {
        this.generationThreads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors(), generationThreads));
    }

    // --- Preset Application ---

    private void applyPreset(String preset) {
        switch (preset.toLowerCase()) {
            case "performance":
                lodRenderDistance = 128;
                atmosphericScattering = false;
                seamStitching = false;
                cloudShadows = false;
                transitionSmoothing = false;
                verticalDetail = false;
                biomeBlending = false;
                generationThreads = 1;
                break;
            case "balanced":
                lodRenderDistance = 256;
                atmosphericScattering = true;
                seamStitching = true;
                cloudShadows = false;
                transitionSmoothing = true;
                verticalDetail = true;
                biomeBlending = true;
                generationThreads = 2;
                break;
            case "quality":
                lodRenderDistance = 384;
                atmosphericScattering = true;
                seamStitching = true;
                cloudShadows = true;
                transitionSmoothing = true;
                verticalDetail = true;
                biomeBlending = true;
                generationThreads = 3;
                break;
            case "ultra":
                lodRenderDistance = 512;
                atmosphericScattering = true;
                seamStitching = true;
                cloudShadows = true;
                transitionSmoothing = true;
                verticalDetail = true;
                biomeBlending = true;
                generationThreads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
                break;
            default:
                QyikVision.LOGGER.warn("[QyikVision] Unknown preset '{}', using balanced", preset);
                applyPreset("balanced");
                break;
        }
    }

    // --- Persistence ---

    /**
     * Load configuration from disk, or return defaults if not found.
     */
    public static VisionConfig load() {
        Path configPath = getConfigPath();
        if (Files.exists(configPath)) {
            try (Reader reader = Files.newBufferedReader(configPath)) {
                VisionConfig config = GSON.fromJson(reader, VisionConfig.class);
                if (config != null) {
                    QyikVision.LOGGER.info("[QyikVision] Config loaded from {}", configPath);
                    return config;
                }
            } catch (IOException | com.google.gson.JsonSyntaxException e) {
                QyikVision.LOGGER.error("[QyikVision] Failed to load config, using defaults", e);
            }
        }

        VisionConfig config = new VisionConfig();
        config.save();
        return config;
    }

    /**
     * Save current configuration to disk.
     */
    public void save() {
        Path configPath = getConfigPath();
        try {
            Files.createDirectories(configPath.getParent());
            try (Writer writer = Files.newBufferedWriter(configPath)) {
                GSON.toJson(this, writer);
            }
            QyikVision.LOGGER.info("[QyikVision] Config saved to {}", configPath);
        } catch (IOException e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to save config", e);
        }
    }

    private static Path getConfigPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE);
    }
}

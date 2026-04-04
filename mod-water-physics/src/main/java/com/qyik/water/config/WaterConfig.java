package com.qyik.water.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.qyik.water.QyikWaterPhysics;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuration for Qyik Water Physics.
 * Supports quality presets and per-setting overrides.
 * Persisted as JSON in the config directory.
 */
public class WaterConfig {

    // --- Physics ---
    private double waveSpeed = 1.2;
    private double dampingFactor = 0.995;
    private int simulationRate = 20; // ticks per second (can go up to 60)
    private double maxWaveAmplitude = 0.5;

    // --- Rendering ---
    private int meshSubdivision = 4; // 1-8, vertices per water block edge
    private ReflectionMode reflectionMode = ReflectionMode.SSR;
    private ReflectionResolution reflectionResolution = ReflectionResolution.HALF;
    private boolean foamEnabled = true;
    private boolean causticsEnabled = true;
    private boolean refractionEnabled = true;
    private float foamIntensity = 1.0f;
    private float causticIntensity = 0.8f;

    // --- Simulation Scope ---
    private int maxSimulationDistance = 8; // in chunks from player

    // --- Feature Toggles ---
    private boolean rainRipples = true;
    private boolean entityWakes = true;
    private boolean playerSplashes = true;

    // --- Preset ---
    private String qualityPreset = "balanced";

    // Transient: not serialized
    private transient boolean dirty = false;

    public enum ReflectionMode {
        OFF, SSR, PLANAR
    }

    public enum ReflectionResolution {
        QUARTER, HALF, FULL
    }

    // --- Quality Presets ---

    /**
     * Applies a named quality preset, overriding individual settings.
     */
    public void applyPreset(String preset) {
        this.qualityPreset = preset;
        switch (preset.toLowerCase()) {
            case "minimal" -> {
                waveSpeed = 1.0;
                dampingFactor = 0.99;
                simulationRate = 20;
                maxWaveAmplitude = 0.3;
                meshSubdivision = 1;
                reflectionMode = ReflectionMode.OFF;
                reflectionResolution = ReflectionResolution.QUARTER;
                foamEnabled = false;
                causticsEnabled = false;
                refractionEnabled = false;
                foamIntensity = 0.0f;
                causticIntensity = 0.0f;
                maxSimulationDistance = 4;
                rainRipples = false;
                entityWakes = true;
                playerSplashes = true;
            }
            case "balanced" -> {
                waveSpeed = 1.2;
                dampingFactor = 0.995;
                simulationRate = 20;
                maxWaveAmplitude = 0.5;
                meshSubdivision = 4;
                reflectionMode = ReflectionMode.SSR;
                reflectionResolution = ReflectionResolution.HALF;
                foamEnabled = true;
                causticsEnabled = true;
                refractionEnabled = true;
                foamIntensity = 1.0f;
                causticIntensity = 0.8f;
                maxSimulationDistance = 8;
                rainRipples = true;
                entityWakes = true;
                playerSplashes = true;
            }
            case "high" -> {
                waveSpeed = 1.5;
                dampingFactor = 0.997;
                simulationRate = 40;
                maxWaveAmplitude = 0.6;
                meshSubdivision = 6;
                reflectionMode = ReflectionMode.PLANAR;
                reflectionResolution = ReflectionResolution.HALF;
                foamEnabled = true;
                causticsEnabled = true;
                refractionEnabled = true;
                foamIntensity = 1.2f;
                causticIntensity = 1.0f;
                maxSimulationDistance = 12;
                rainRipples = true;
                entityWakes = true;
                playerSplashes = true;
            }
            case "ultra" -> {
                waveSpeed = 1.8;
                dampingFactor = 0.998;
                simulationRate = 60;
                maxWaveAmplitude = 0.8;
                meshSubdivision = 8;
                reflectionMode = ReflectionMode.PLANAR;
                reflectionResolution = ReflectionResolution.FULL;
                foamEnabled = true;
                causticsEnabled = true;
                refractionEnabled = true;
                foamIntensity = 1.5f;
                causticIntensity = 1.2f;
                maxSimulationDistance = 16;
                rainRipples = true;
                entityWakes = true;
                playerSplashes = true;
            }
            default -> {
                QyikWaterPhysics.LOGGER.warn("Unknown quality preset '{}', using balanced", preset);
                applyPreset("balanced");
            }
        }
    }

    // --- Persistence ---

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * Loads config from disk, or creates default if not found.
     */
    public static WaterConfig load() {
        Path configPath = getConfigPath();
        if (Files.exists(configPath)) {
            try {
                String json = Files.readString(configPath);
                WaterConfig config = GSON.fromJson(json, WaterConfig.class);
                if (config != null) {
                    QyikWaterPhysics.LOGGER.info("Loaded water physics config from {}", configPath);
                    return config;
                }
            } catch (Exception e) {
                QyikWaterPhysics.LOGGER.error("Failed to load config, using defaults", e);
            }
        }

        WaterConfig config = new WaterConfig();
        config.applyPreset("balanced");
        config.save();
        return config;
    }

    /**
     * Saves config to disk as JSON.
     */
    public void save() {
        Path configPath = getConfigPath();
        try {
            Files.createDirectories(configPath.getParent());
            Files.writeString(configPath, GSON.toJson(this));
            dirty = false;
        } catch (IOException e) {
            QyikWaterPhysics.LOGGER.error("Failed to save config", e);
        }
    }

    private static Path getConfigPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("qyik-water.json");
    }

    // --- Getters ---

    public double getWaveSpeed() { return waveSpeed; }
    public double getDampingFactor() { return dampingFactor; }
    public int getSimulationRate() { return simulationRate; }
    public double getMaxWaveAmplitude() { return maxWaveAmplitude; }
    public int getMeshSubdivision() { return meshSubdivision; }
    public ReflectionMode getReflectionMode() { return reflectionMode; }
    public ReflectionResolution getReflectionResolution() { return reflectionResolution; }
    public boolean isFoamEnabled() { return foamEnabled; }
    public boolean isCausticsEnabled() { return causticsEnabled; }
    public boolean isRefractionEnabled() { return refractionEnabled; }
    public float getFoamIntensity() { return foamIntensity; }
    public float getCausticIntensity() { return causticIntensity; }
    public int getMaxSimulationDistance() { return maxSimulationDistance; }
    public boolean isRainRipples() { return rainRipples; }
    public boolean isEntityWakes() { return entityWakes; }
    public boolean isPlayerSplashes() { return playerSplashes; }
    public String getQualityPreset() { return qualityPreset; }

    // --- Setters ---

    public void setWaveSpeed(double waveSpeed) { this.waveSpeed = waveSpeed; dirty = true; }
    public void setDampingFactor(double dampingFactor) { this.dampingFactor = dampingFactor; dirty = true; }
    public void setSimulationRate(int simulationRate) { this.simulationRate = Math.max(1, Math.min(60, simulationRate)); dirty = true; }
    public void setMaxWaveAmplitude(double maxWaveAmplitude) { this.maxWaveAmplitude = maxWaveAmplitude; dirty = true; }
    public void setMeshSubdivision(int meshSubdivision) { this.meshSubdivision = Math.max(1, Math.min(8, meshSubdivision)); dirty = true; }
    public void setReflectionMode(ReflectionMode reflectionMode) { this.reflectionMode = reflectionMode; dirty = true; }
    public void setReflectionResolution(ReflectionResolution reflectionResolution) { this.reflectionResolution = reflectionResolution; dirty = true; }
    public void setFoamEnabled(boolean foamEnabled) { this.foamEnabled = foamEnabled; dirty = true; }
    public void setCausticsEnabled(boolean causticsEnabled) { this.causticsEnabled = causticsEnabled; dirty = true; }
    public void setRefractionEnabled(boolean refractionEnabled) { this.refractionEnabled = refractionEnabled; dirty = true; }
    public void setFoamIntensity(float foamIntensity) { this.foamIntensity = foamIntensity; dirty = true; }
    public void setCausticIntensity(float causticIntensity) { this.causticIntensity = causticIntensity; dirty = true; }
    public void setMaxSimulationDistance(int maxSimulationDistance) { this.maxSimulationDistance = Math.max(1, Math.min(32, maxSimulationDistance)); dirty = true; }
    public void setRainRipples(boolean rainRipples) { this.rainRipples = rainRipples; dirty = true; }
    public void setEntityWakes(boolean entityWakes) { this.entityWakes = entityWakes; dirty = true; }
    public void setPlayerSplashes(boolean playerSplashes) { this.playerSplashes = playerSplashes; dirty = true; }

    public boolean isDirty() { return dirty; }
}

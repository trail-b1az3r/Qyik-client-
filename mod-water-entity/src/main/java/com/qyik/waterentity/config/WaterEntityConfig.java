package com.qyik.waterentity.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.qyik.waterentity.QyikWaterEntity;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuration for Qyik Water Entity Physics.
 *
 * Loaded from config/qyik-water-entity.json. If the file does not exist,
 * defaults are loaded from the embedded default-config.json resource and
 * the file is created.
 *
 * All physics parameters can be tuned here. The globalForceMultiplier
 * scales all water forces uniformly (0 = disabled, 1 = realistic, >1 = exaggerated).
 */
public class WaterEntityConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE = "qyik-water-entity.json";

    // --- Global ---
    private int configVersion = 1;
    private double globalForceMultiplier = 1.0;

    // --- Boat Physics ---
    private boolean boatPhysicsEnabled = true;
    private double boatPitchIntensity = 1.0;
    private double boatRollIntensity = 1.0;
    private boolean boatWakeEnabled = true;
    private double boatWakeIntensity = 1.0;
    private boolean boatCapsizingEnabled = false;
    private double boatCapsizeAngleThreshold = 45.0;
    private boolean boatPaddleSplashEnabled = true;
    private int boatHullSamplePoints = 5;

    // --- Item Physics ---
    private boolean itemPhysicsEnabled = true;
    private int itemFloatDurationTicks = -1; // -1 = never sink
    private double itemDriftSpeed = 0.8;
    private boolean itemWindDriftEnabled = false;
    private double itemWindDriftMultiplier = 0.3;
    private boolean itemClusteringEnabled = true;
    private double itemClusteringRange = 1.5;
    private int itemWaterloggingTimeTicks = 6000; // 5 minutes
    private double itemSinkSpeed = 0.02;

    // --- Mob Physics ---
    private boolean mobPhysicsEnabled = true;
    private double mobForceMultiplier = 1.0;
    private boolean mobAquaticNatural = true;
    private double mobHostileResistance = 0.6;
    private double mobPassivePushMultiplier = 1.2;
    private boolean mobSizeScalingEnabled = true;

    // --- Splash ---
    private double splashIntensity = 1.0;
    private int splashParticleCount = 16;
    private boolean splashWaveDisturbanceEnabled = true;
    private boolean splashContinuousSwimDisturbance = true;

    // --- Performance ---
    private int maxAffectedEntities = 64;
    private int simulationDistance = 4;
    private int tickRate = 1;
    private boolean skipInvisibleEntities = true;

    /**
     * Load configuration from disk, or create defaults if absent.
     *
     * @return loaded configuration
     */
    public static WaterEntityConfig load() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        Path configPath = configDir.resolve(CONFIG_FILE);

        if (Files.exists(configPath)) {
            try {
                String json = Files.readString(configPath, StandardCharsets.UTF_8);
                WaterEntityConfig config = GSON.fromJson(json, WaterEntityConfig.class);
                if (config != null) {
                    config.clampValues();
                    QyikWaterEntity.LOGGER.info("Loaded config from {}", configPath);
                    return config;
                }
            } catch (Exception e) {
                QyikWaterEntity.LOGGER.error("Failed to load config, using defaults: {}", e.getMessage());
            }
        }

        // Load defaults and write to disk
        WaterEntityConfig config = new WaterEntityConfig();
        config.save();
        return config;
    }

    /**
     * Save the current configuration to disk.
     */
    public void save() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        Path configPath = configDir.resolve(CONFIG_FILE);

        try {
            Files.createDirectories(configDir);
            String json = GSON.toJson(this);
            Files.writeString(configPath, json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            QyikWaterEntity.LOGGER.error("Failed to save config: {}", e.getMessage());
        }
    }

    /**
     * Clamp all values to valid ranges to prevent misconfiguration.
     */
    private void clampValues() {
        globalForceMultiplier = clamp(globalForceMultiplier, 0.0, 5.0);
        boatPitchIntensity = clamp(boatPitchIntensity, 0.0, 5.0);
        boatRollIntensity = clamp(boatRollIntensity, 0.0, 5.0);
        boatWakeIntensity = clamp(boatWakeIntensity, 0.0, 5.0);
        boatCapsizeAngleThreshold = clamp(boatCapsizeAngleThreshold, 10.0, 90.0);
        boatHullSamplePoints = (int) clamp(boatHullSamplePoints, 3, 9);
        itemDriftSpeed = clamp(itemDriftSpeed, 0.0, 5.0);
        itemWindDriftMultiplier = clamp(itemWindDriftMultiplier, 0.0, 3.0);
        itemClusteringRange = clamp(itemClusteringRange, 0.0, 5.0);
        itemSinkSpeed = clamp(itemSinkSpeed, 0.0, 0.2);
        mobForceMultiplier = clamp(mobForceMultiplier, 0.0, 5.0);
        mobHostileResistance = clamp(mobHostileResistance, 0.0, 1.0);
        mobPassivePushMultiplier = clamp(mobPassivePushMultiplier, 0.0, 5.0);
        splashIntensity = clamp(splashIntensity, 0.0, 3.0);
        splashParticleCount = (int) clamp(splashParticleCount, 0, 128);
        maxAffectedEntities = (int) clamp(maxAffectedEntities, 1, 512);
        simulationDistance = (int) clamp(simulationDistance, 1, 16);
        tickRate = (int) clamp(tickRate, 1, 10);
    }

    private static double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    // --- Getters ---

    public double getGlobalForceMultiplier() { return globalForceMultiplier; }

    public boolean isBoatPhysicsEnabled() { return boatPhysicsEnabled; }
    public double getBoatPitchIntensity() { return boatPitchIntensity; }
    public double getBoatRollIntensity() { return boatRollIntensity; }
    public boolean isBoatWakeEnabled() { return boatWakeEnabled; }
    public double getBoatWakeIntensity() { return boatWakeIntensity; }
    public boolean isBoatCapsizingEnabled() { return boatCapsizingEnabled; }
    public double getBoatCapsizeAngleThreshold() { return boatCapsizeAngleThreshold; }
    public boolean isBoatPaddleSplashEnabled() { return boatPaddleSplashEnabled; }
    public int getBoatHullSamplePoints() { return boatHullSamplePoints; }

    public boolean isItemPhysicsEnabled() { return itemPhysicsEnabled; }
    public int getItemFloatDurationTicks() { return itemFloatDurationTicks; }
    public double getItemDriftSpeed() { return itemDriftSpeed; }
    public boolean isItemWindDriftEnabled() { return itemWindDriftEnabled; }
    public double getItemWindDriftMultiplier() { return itemWindDriftMultiplier; }
    public boolean isItemClusteringEnabled() { return itemClusteringEnabled; }
    public double getItemClusteringRange() { return itemClusteringRange; }
    public int getItemWaterloggingTimeTicks() { return itemWaterloggingTimeTicks; }
    public double getItemSinkSpeed() { return itemSinkSpeed; }

    public boolean isMobPhysicsEnabled() { return mobPhysicsEnabled; }
    public double getMobForceMultiplier() { return mobForceMultiplier; }
    public boolean isMobAquaticNatural() { return mobAquaticNatural; }
    public double getMobHostileResistance() { return mobHostileResistance; }
    public double getMobPassivePushMultiplier() { return mobPassivePushMultiplier; }
    public boolean isMobSizeScalingEnabled() { return mobSizeScalingEnabled; }

    public double getSplashIntensity() { return splashIntensity; }
    public int getSplashParticleCount() { return splashParticleCount; }
    public boolean isSplashWaveDisturbanceEnabled() { return splashWaveDisturbanceEnabled; }
    public boolean isSplashContinuousSwimDisturbance() { return splashContinuousSwimDisturbance; }

    public int getMaxAffectedEntities() { return maxAffectedEntities; }
    public int getSimulationDistance() { return simulationDistance; }
    public int getTickRate() { return tickRate; }
    public boolean isSkipInvisibleEntities() { return skipInvisibleEntities; }
}

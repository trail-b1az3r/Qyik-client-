package com.qyik.launcher.config;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.qyik.launcher.version.GameVersion;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Singleton configuration manager for the Qyik Launcher.
 * Persists all settings to a JSON file in the user's home directory.
 */
public final class LauncherConfig {

    private static final LauncherConfig INSTANCE = new LauncherConfig();
    private static final Path CONFIG_DIR = Path.of(System.getProperty("user.home"), ".qyik");
    private static final Path CONFIG_FILE = CONFIG_DIR.resolve("launcher-config.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // Game settings
    private volatile GameVersion selectedVersion = GameVersion.latest();
    private volatile int memoryAllocation = 4096;
    private volatile String javaPath = "java";
    private volatile boolean vulkanEnabled = false;
    private volatile String jvmArgs = "-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200";
    private volatile String performancePreset = "Medium";
    private volatile int renderDistance = 12;
    private volatile int chunkLoadSpeed = 5;
    private volatile boolean vsyncEnabled = true;
    private volatile int fpsLimit = 120;

    // Hacks
    private volatile boolean hacksAccepted = false;
    private final Map<String, Map<String, Object>> hackConfigs = new ConcurrentHashMap<>();

    // Installed mods: gameVersion -> list of mod names
    private final Map<String, List<String>> installedMods = new ConcurrentHashMap<>();

    private LauncherConfig() {
    }

    public static LauncherConfig getInstance() {
        return INSTANCE;
    }

    // --- Getters ---

    public GameVersion getSelectedVersion() {
        return selectedVersion;
    }

    public int getMemoryAllocation() {
        return memoryAllocation;
    }

    public String getJavaPath() {
        return javaPath;
    }

    public boolean isVulkanEnabled() {
        return vulkanEnabled;
    }

    public String getJvmArgs() {
        return jvmArgs;
    }

    public String getPerformancePreset() {
        return performancePreset;
    }

    public int getRenderDistance() {
        return renderDistance;
    }

    public int getChunkLoadSpeed() {
        return chunkLoadSpeed;
    }

    public boolean isVsyncEnabled() {
        return vsyncEnabled;
    }

    public int getFpsLimit() {
        return fpsLimit;
    }

    public boolean isHacksAccepted() {
        return hacksAccepted;
    }

    public Map<String, Map<String, Object>> getHackConfigs() {
        return Collections.unmodifiableMap(hackConfigs);
    }

    public Map<String, List<String>> getInstalledMods() {
        return Collections.unmodifiableMap(installedMods);
    }

    /**
     * Gets the mods directory path for a specific game version.
     */
    public Path getModsDirectory(String gameVersion) {
        return CONFIG_DIR.resolve("versions").resolve(gameVersion).resolve("mods");
    }

    // --- Setters ---

    public void setSelectedVersion(GameVersion version) {
        this.selectedVersion = version;
    }

    public void setMemoryAllocation(int mb) {
        this.memoryAllocation = Math.max(2048, Math.min(16384, mb));
    }

    public void setJavaPath(String path) {
        this.javaPath = path != null ? path : "java";
    }

    public void setVulkanEnabled(boolean enabled) {
        this.vulkanEnabled = enabled;
    }

    public void setJvmArgs(String args) {
        this.jvmArgs = args != null ? args : "";
    }

    public void setPerformancePreset(String preset) {
        this.performancePreset = preset;
    }

    public void setRenderDistance(int distance) {
        this.renderDistance = Math.max(2, Math.min(32, distance));
    }

    public void setChunkLoadSpeed(int speed) {
        this.chunkLoadSpeed = Math.max(1, Math.min(10, speed));
    }

    public void setVsyncEnabled(boolean enabled) {
        this.vsyncEnabled = enabled;
    }

    public void setFpsLimit(int limit) {
        this.fpsLimit = Math.max(30, Math.min(360, limit));
    }

    public void setHacksAccepted(boolean accepted) {
        this.hacksAccepted = accepted;
    }

    public void setHackConfig(String hackName, Map<String, Object> config) {
        hackConfigs.put(hackName, new HashMap<>(config));
    }

    public void addInstalledMod(String gameVersion, String modName) {
        installedMods.computeIfAbsent(gameVersion, k -> new ArrayList<>());
        List<String> mods = installedMods.get(gameVersion);
        if (!mods.contains(modName)) {
            mods.add(modName);
        }
    }

    public void removeInstalledMod(String gameVersion, String modName) {
        List<String> mods = installedMods.get(gameVersion);
        if (mods != null) {
            mods.remove(modName);
        }
    }

    // --- Persistence ---

    /**
     * Loads configuration from disk. Falls back to defaults if the file does not exist.
     */
    public void load() {
        if (!Files.exists(CONFIG_FILE)) {
            return;
        }
        try {
            String json = Files.readString(CONFIG_FILE);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            if (root.has("selectedVersion")) {
                selectedVersion = GameVersion.fromString(root.get("selectedVersion").getAsString());
            }
            if (root.has("memoryAllocation")) {
                memoryAllocation = root.get("memoryAllocation").getAsInt();
            }
            if (root.has("javaPath")) {
                javaPath = root.get("javaPath").getAsString();
            }
            if (root.has("vulkanEnabled")) {
                vulkanEnabled = root.get("vulkanEnabled").getAsBoolean();
            }
            if (root.has("jvmArgs")) {
                jvmArgs = root.get("jvmArgs").getAsString();
            }
            if (root.has("performancePreset")) {
                performancePreset = root.get("performancePreset").getAsString();
            }
            if (root.has("renderDistance")) {
                renderDistance = root.get("renderDistance").getAsInt();
            }
            if (root.has("chunkLoadSpeed")) {
                chunkLoadSpeed = root.get("chunkLoadSpeed").getAsInt();
            }
            if (root.has("vsyncEnabled")) {
                vsyncEnabled = root.get("vsyncEnabled").getAsBoolean();
            }
            if (root.has("fpsLimit")) {
                fpsLimit = root.get("fpsLimit").getAsInt();
            }
            if (root.has("hacksAccepted")) {
                hacksAccepted = root.get("hacksAccepted").getAsBoolean();
            }

            if (root.has("hackConfigs")) {
                Type type = new TypeToken<Map<String, Map<String, Object>>>() {}.getType();
                Map<String, Map<String, Object>> loaded = GSON.fromJson(root.get("hackConfigs"), type);
                if (loaded != null) {
                    hackConfigs.clear();
                    hackConfigs.putAll(loaded);
                }
            }

            if (root.has("installedMods")) {
                Type type = new TypeToken<Map<String, List<String>>>() {}.getType();
                Map<String, List<String>> loaded = GSON.fromJson(root.get("installedMods"), type);
                if (loaded != null) {
                    installedMods.clear();
                    installedMods.putAll(loaded);
                }
            }

        } catch (IOException | JsonParseException e) {
            System.err.println("Failed to load config: " + e.getMessage());
        }
    }

    /**
     * Saves the current configuration to disk as JSON.
     */
    public void save() {
        try {
            Files.createDirectories(CONFIG_DIR);

            JsonObject root = new JsonObject();
            root.addProperty("selectedVersion", selectedVersion.getVersionString());
            root.addProperty("memoryAllocation", memoryAllocation);
            root.addProperty("javaPath", javaPath);
            root.addProperty("vulkanEnabled", vulkanEnabled);
            root.addProperty("jvmArgs", jvmArgs);
            root.addProperty("performancePreset", performancePreset);
            root.addProperty("renderDistance", renderDistance);
            root.addProperty("chunkLoadSpeed", chunkLoadSpeed);
            root.addProperty("vsyncEnabled", vsyncEnabled);
            root.addProperty("fpsLimit", fpsLimit);
            root.addProperty("hacksAccepted", hacksAccepted);
            root.add("hackConfigs", GSON.toJsonTree(hackConfigs));
            root.add("installedMods", GSON.toJsonTree(installedMods));

            Files.writeString(CONFIG_FILE, GSON.toJson(root),
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        } catch (IOException e) {
            System.err.println("Failed to save config: " + e.getMessage());
        }
    }
}

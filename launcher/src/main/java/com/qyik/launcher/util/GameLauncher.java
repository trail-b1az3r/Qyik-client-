package com.qyik.launcher.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qyik.launcher.config.LauncherConfig;
import com.qyik.launcher.version.GameVersion;
import com.qyik.launcher.version.VersionManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Handles launching Minecraft with the correct classpath, JVM arguments,
 * and Qyik mod injection.
 */
public class GameLauncher {

    private final VersionManager versionManager;
    private Process gameProcess;

    public GameLauncher() {
        this.versionManager = new VersionManager();
    }

    /**
     * Launches the game asynchronously.
     *
     * @param version   the game version to launch
     * @param onStarted callback when the process starts
     * @param onError   callback with error message if launch fails
     */
    public void launchAsync(GameVersion version, Runnable onStarted, Consumer<String> onError) {
        Thread launchThread = new Thread(() -> {
            try {
                launch(version);
                if (onStarted != null) {
                    onStarted.run();
                }
            } catch (Exception e) {
                if (onError != null) {
                    onError.accept(e.getMessage());
                }
            }
        }, "GameLauncher-Thread");
        launchThread.setDaemon(true);
        launchThread.start();
    }

    /**
     * Launches Minecraft with proper classpath and JVM arguments.
     */
    public void launch(GameVersion version) throws IOException {
        LauncherConfig config = LauncherConfig.getInstance();

        if (!versionManager.isInstalled(version)) {
            throw new IOException("Version " + version.getVersionString() + " is not installed. "
                    + "Please install it from the Versions tab.");
        }

        Path clientJar = versionManager.getClientJarPath(version);
        Path versionDir = clientJar.getParent();
        Path modsDir = versionManager.getModsDirectory(version);
        Path gameDir = Path.of(System.getProperty("user.home"), ".qyik", "game");
        Files.createDirectories(gameDir);

        // Build classpath
        List<String> classpathEntries = new ArrayList<>();
        classpathEntries.add(clientJar.toAbsolutePath().toString());

        // Add Fabric loader if present
        Path fabricProfile = versionDir.resolve("fabric-loader.json");
        if (Files.exists(fabricProfile)) {
            addFabricLibraries(fabricProfile, classpathEntries);
        }

        // Add installed mods
        if (Files.exists(modsDir)) {
            try (Stream<Path> mods = Files.list(modsDir)) {
                mods.filter(p -> p.toString().endsWith(".jar"))
                        .forEach(p -> classpathEntries.add(p.toAbsolutePath().toString()));
            }
        }

        // Add Qyik client modules (from the launcher's own modules directory)
        Path qyikModules = Path.of(System.getProperty("user.home"), ".qyik", "modules");
        if (Files.exists(qyikModules)) {
            try (Stream<Path> modules = Files.list(qyikModules)) {
                modules.filter(p -> p.toString().endsWith(".jar"))
                        .forEach(p -> classpathEntries.add(p.toAbsolutePath().toString()));
            }
        }

        String classpath = String.join(System.getProperty("path.separator"), classpathEntries);

        // Build JVM arguments
        List<String> command = new ArrayList<>();
        command.add(config.getJavaPath());

        // Memory settings
        command.add("-Xms" + (config.getMemoryAllocation() / 2) + "M");
        command.add("-Xmx" + config.getMemoryAllocation() + "M");

        // Performance JVM args
        command.addAll(buildPerformanceArgs(config));

        // Custom JVM args from settings
        String customArgs = config.getJvmArgs();
        if (customArgs != null && !customArgs.isBlank()) {
            command.addAll(Arrays.asList(customArgs.trim().split("\\s+")));
        }

        // Vulkan renderer flag
        if (config.isVulkanEnabled()) {
            command.add("-Dqyik.renderer=vulkan");
            command.add("-Dqyik.vulkan.enabled=true");
        }

        // Qyik system properties
        command.add("-Dqyik.version=" + version.getVersionString());
        command.add("-Dqyik.renderDistance=" + config.getRenderDistance());
        command.add("-Dqyik.chunkLoadSpeed=" + config.getChunkLoadSpeed());
        command.add("-Dqyik.vsync=" + config.isVsyncEnabled());
        command.add("-Dqyik.fpsLimit=" + config.getFpsLimit());

        // Hack modules configuration
        if (config.isHacksAccepted()) {
            command.add("-Dqyik.hacks.enabled=true");
            StringBuilder enabledHacks = new StringBuilder();
            for (var entry : config.getHackConfigs().entrySet()) {
                @SuppressWarnings("unchecked")
                Map<String, Object> hackConfig = entry.getValue();
                Object enabled = hackConfig.get("enabled");
                if (enabled instanceof Boolean b && b) {
                    if (!enabledHacks.isEmpty()) {
                        enabledHacks.append(",");
                    }
                    enabledHacks.append(entry.getKey());
                }
            }
            if (!enabledHacks.isEmpty()) {
                command.add("-Dqyik.hacks.modules=" + enabledHacks);
            }
        }

        // Classpath and main class
        command.add("-cp");
        command.add(classpath);

        // Determine main class
        String mainClass = getMainClass(versionDir, version);
        command.add(mainClass);

        // Game arguments
        command.add("--gameDir");
        command.add(gameDir.toAbsolutePath().toString());
        command.add("--version");
        command.add(version.getVersionString());
        command.add("--assetsDir");
        command.add(Path.of(System.getProperty("user.home"), ".qyik", "assets")
                .toAbsolutePath().toString());

        // Launch process
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(gameDir.toFile());
        pb.redirectErrorStream(true);

        System.out.println("[GameLauncher] Launching with command:");
        System.out.println("[GameLauncher] " + String.join(" ", command));

        gameProcess = pb.start();

        // Log output in background
        Thread outputThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(gameProcess.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[Minecraft] " + line);
                }
            } catch (IOException e) {
                System.err.println("[GameLauncher] Output reading error: " + e.getMessage());
            }
        }, "GameOutput-Thread");
        outputThread.setDaemon(true);
        outputThread.start();
    }

    /**
     * Checks if the game process is currently running.
     */
    public boolean isRunning() {
        return gameProcess != null && gameProcess.isAlive();
    }

    /**
     * Forcibly terminates the running game process.
     */
    public void kill() {
        if (gameProcess != null && gameProcess.isAlive()) {
            gameProcess.destroyForcibly();
        }
    }

    /**
     * Returns the exit code of the game process, or -1 if still running.
     */
    public int getExitCode() {
        if (gameProcess == null) return -1;
        try {
            return gameProcess.exitValue();
        } catch (IllegalThreadStateException e) {
            return -1;
        }
    }

    private List<String> buildPerformanceArgs(LauncherConfig config) {
        List<String> args = new ArrayList<>();

        // G1GC tuning
        args.add("-XX:+UseG1GC");
        args.add("-XX:+ParallelRefProcEnabled");
        args.add("-XX:MaxGCPauseMillis=200");
        args.add("-XX:+UnlockExperimentalVMOptions");
        args.add("-XX:+DisableExplicitGC");
        args.add("-XX:G1NewSizePercent=30");
        args.add("-XX:G1MaxNewSizePercent=40");
        args.add("-XX:G1HeapRegionSize=8M");
        args.add("-XX:G1ReservePercent=20");
        args.add("-XX:G1HeapWastePercent=5");
        args.add("-XX:G1MixedGCCountTarget=4");
        args.add("-XX:InitiatingHeapOccupancyPercent=15");
        args.add("-XX:G1MixedGCLiveThresholdPercent=90");
        args.add("-XX:G1RSetUpdatingPauseTimePercent=5");
        args.add("-XX:SurvivorRatio=32");
        args.add("-XX:+PerfDisableSharedMem");
        args.add("-XX:MaxTenuringThreshold=1");

        // Preset-specific tuning
        switch (config.getPerformancePreset()) {
            case "Low" -> {
                args.add("-XX:G1HeapRegionSize=4M");
                args.add("-XX:ConcGCThreads=1");
            }
            case "High", "Ultra" -> {
                args.add("-XX:ConcGCThreads=3");
                args.add("-XX:ParallelGCThreads=6");
            }
            case "Maximum FPS" -> {
                args.add("-XX:ConcGCThreads=2");
                args.add("-XX:ParallelGCThreads=4");
                args.add("-XX:MaxGCPauseMillis=50");
            }
            default -> {
                // Medium - defaults are fine
            }
        }

        return args;
    }

    private String getMainClass(Path versionDir, GameVersion version) {
        // Check Fabric profile first
        Path fabricProfile = versionDir.resolve("fabric-loader.json");
        if (Files.exists(fabricProfile)) {
            try {
                String json = Files.readString(fabricProfile);
                JsonObject profile = JsonParser.parseString(json).getAsJsonObject();
                if (profile.has("mainClass")) {
                    return profile.get("mainClass").getAsString();
                }
            } catch (Exception e) {
                System.err.println("[GameLauncher] Failed to read Fabric profile: " + e.getMessage());
            }
        }

        // Check vanilla version JSON
        Path versionMeta = versionDir.resolve(version.getVersionString() + ".json");
        if (Files.exists(versionMeta)) {
            try {
                String json = Files.readString(versionMeta);
                JsonObject meta = JsonParser.parseString(json).getAsJsonObject();
                if (meta.has("mainClass")) {
                    return meta.get("mainClass").getAsString();
                }
            } catch (Exception e) {
                System.err.println("[GameLauncher] Failed to read version meta: " + e.getMessage());
            }
        }

        // Fallback
        return "net.minecraft.client.main.Main";
    }

    private void addFabricLibraries(Path fabricProfile, List<String> classpathEntries) {
        try {
            String json = Files.readString(fabricProfile);
            JsonObject profile = JsonParser.parseString(json).getAsJsonObject();

            if (profile.has("libraries")) {
                JsonArray libraries = profile.getAsJsonArray("libraries");
                Path libDir = Path.of(System.getProperty("user.home"), ".qyik", "libraries");

                for (var libElement : libraries) {
                    JsonObject lib = libElement.getAsJsonObject();
                    if (lib.has("name")) {
                        String name = lib.get("name").getAsString();
                        Path libPath = resolveLibraryPath(libDir, name);
                        if (Files.exists(libPath)) {
                            classpathEntries.add(libPath.toAbsolutePath().toString());
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[GameLauncher] Failed to add Fabric libraries: " + e.getMessage());
        }
    }

    /**
     * Resolves a Maven-style library name (group:artifact:version) to a file path.
     */
    private Path resolveLibraryPath(Path libDir, String mavenName) {
        String[] parts = mavenName.split(":");
        if (parts.length < 3) return libDir.resolve(mavenName);

        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];

        return libDir.resolve(group)
                .resolve(artifact)
                .resolve(version)
                .resolve(artifact + "-" + version + ".jar");
    }
}

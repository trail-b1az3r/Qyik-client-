package com.qyik.launcher.version;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.*;
import java.time.Duration;
import java.util.function.BiConsumer;

/**
 * Manages downloading, installing, and tracking Minecraft versions.
 * Downloads game JARs from Mojang launcher_meta and installs Fabric loader.
 */
public class VersionManager {

    private static final String MOJANG_VERSION_MANIFEST =
            "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String FABRIC_META_URL =
            "https://meta.fabricmc.net/v2/versions/loader";

    private final Path versionsDir;
    private final HttpClient httpClient;

    public VersionManager() {
        this.versionsDir = Path.of(System.getProperty("user.home"), ".qyik", "versions");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Checks if a version is installed locally.
     */
    public boolean isInstalled(GameVersion version) {
        Path versionDir = versionsDir.resolve(version.getVersionString());
        Path clientJar = versionDir.resolve(version.getVersionString() + ".jar");
        return Files.exists(clientJar);
    }

    /**
     * Installs a Minecraft version with Fabric loader.
     *
     * @param version  the version to install
     * @param progress callback receiving (progressFraction, statusMessage)
     */
    public void installVersion(GameVersion version, BiConsumer<Double, String> progress)
            throws IOException, InterruptedException {
        Path versionDir = versionsDir.resolve(version.getVersionString());
        Files.createDirectories(versionDir);

        // Step 1: Fetch version manifest
        progress.accept(0.05, "Fetching version manifest...");
        String manifestJson = httpGet(MOJANG_VERSION_MANIFEST);

        // Step 2: Find version URL in manifest
        progress.accept(0.1, "Locating version " + version.getVersionString() + "...");
        String versionUrl = findVersionUrl(manifestJson, version.getVersionString());
        if (versionUrl == null) {
            throw new IOException("Version " + version.getVersionString()
                    + " not found in Mojang manifest");
        }

        // Step 3: Fetch version metadata
        progress.accept(0.15, "Fetching version metadata...");
        String versionMetaJson = httpGet(versionUrl);
        JsonObject versionMeta = JsonParser.parseString(versionMetaJson).getAsJsonObject();

        // Step 4: Download client JAR
        progress.accept(0.2, "Downloading client JAR...");
        JsonObject downloads = versionMeta.getAsJsonObject("downloads");
        JsonObject clientDownload = downloads.getAsJsonObject("client");
        String clientUrl = clientDownload.get("url").getAsString();
        long expectedSize = clientDownload.get("size").getAsLong();

        Path clientJar = versionDir.resolve(version.getVersionString() + ".jar");
        downloadFile(clientUrl, clientJar);

        // Verify size
        long actualSize = Files.size(clientJar);
        if (actualSize != expectedSize) {
            Files.deleteIfExists(clientJar);
            throw new IOException("Downloaded JAR size mismatch: expected "
                    + expectedSize + ", got " + actualSize);
        }

        // Step 5: Save version JSON
        progress.accept(0.6, "Saving version metadata...");
        Path metaFile = versionDir.resolve(version.getVersionString() + ".json");
        Files.writeString(metaFile, versionMetaJson);

        // Step 6: Download asset index
        progress.accept(0.7, "Downloading asset index...");
        if (versionMeta.has("assetIndex")) {
            JsonObject assetIndex = versionMeta.getAsJsonObject("assetIndex");
            String assetUrl = assetIndex.get("url").getAsString();
            String assetId = assetIndex.get("id").getAsString();
            Path assetsDir = versionsDir.getParent().resolve("assets").resolve("indexes");
            Files.createDirectories(assetsDir);
            downloadFile(assetUrl, assetsDir.resolve(assetId + ".json"));
        }

        // Step 7: Install Fabric loader
        progress.accept(0.8, "Installing Fabric loader...");
        installFabricLoader(version, versionDir);

        // Step 8: Create mods directory
        progress.accept(0.95, "Creating mods directory...");
        Path modsDir = versionDir.resolve("mods");
        Files.createDirectories(modsDir);

        progress.accept(1.0, "Installation complete!");
    }

    /**
     * Uninstalls a version by removing its directory.
     */
    public void uninstallVersion(GameVersion version) {
        Path versionDir = versionsDir.resolve(version.getVersionString());
        if (Files.exists(versionDir)) {
            try {
                deleteRecursive(versionDir);
            } catch (IOException e) {
                System.err.println("Failed to uninstall version " + version.getVersionString()
                        + ": " + e.getMessage());
            }
        }
    }

    /**
     * Gets the path to the client JAR for a given version.
     */
    public Path getClientJarPath(GameVersion version) {
        return versionsDir.resolve(version.getVersionString())
                .resolve(version.getVersionString() + ".jar");
    }

    /**
     * Gets the path to the mods directory for a given version.
     */
    public Path getModsDirectory(GameVersion version) {
        return versionsDir.resolve(version.getVersionString()).resolve("mods");
    }

    /**
     * Gets the version metadata JSON path.
     */
    public Path getVersionMetaPath(GameVersion version) {
        return versionsDir.resolve(version.getVersionString())
                .resolve(version.getVersionString() + ".json");
    }

    private void installFabricLoader(GameVersion version, Path versionDir) throws IOException, InterruptedException {
        // Fetch latest Fabric loader version
        String fabricVersionsJson = httpGet(FABRIC_META_URL);
        com.google.gson.JsonArray loaderVersions = JsonParser.parseString(fabricVersionsJson).getAsJsonArray();

        if (loaderVersions.isEmpty()) {
            throw new IOException("No Fabric loader versions available");
        }

        String latestLoader = loaderVersions.get(0).getAsJsonObject()
                .get("version").getAsString();

        // Download Fabric loader profile JSON
        String profileUrl = String.format(
                "https://meta.fabricmc.net/v2/versions/loader/%s/%s/profile/json",
                version.getVersionString(), latestLoader
        );

        try {
            String profileJson = httpGet(profileUrl);
            Path fabricProfile = versionDir.resolve("fabric-loader.json");
            Files.writeString(fabricProfile, profileJson);
        } catch (IOException e) {
            // Fabric may not support this version yet; write a note
            Path fabricNote = versionDir.resolve("fabric-status.txt");
            Files.writeString(fabricNote,
                    "Fabric loader not available for " + version.getVersionString()
                            + ". Using vanilla client.\nError: " + e.getMessage());
        }
    }

    private String findVersionUrl(String manifestJson, String versionId) {
        JsonObject manifest = JsonParser.parseString(manifestJson).getAsJsonObject();
        var versions = manifest.getAsJsonArray("versions");
        for (var element : versions) {
            JsonObject ver = element.getAsJsonObject();
            if (versionId.equals(ver.get("id").getAsString())) {
                return ver.get("url").getAsString();
            }
        }
        return null;
    }

    private void downloadFile(String url, Path destination) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "QyikClient/1.0.0")
                .timeout(Duration.ofMinutes(5))
                .GET()
                .build();

        HttpResponse<InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());

        if (response.statusCode() != 200) {
            throw new IOException("Download failed with status " + response.statusCode());
        }

        try (InputStream is = response.body()) {
            Files.copy(is, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String httpGet(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "QyikClient/1.0.0")
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IOException("HTTP GET failed: " + response.statusCode() + " " + url);
        }

        return response.body();
    }

    private void deleteRecursive(Path path) throws IOException {
        if (Files.isDirectory(path)) {
            try (var entries = Files.newDirectoryStream(path)) {
                for (Path entry : entries) {
                    deleteRecursive(entry);
                }
            }
        }
        Files.deleteIfExists(path);
    }
}

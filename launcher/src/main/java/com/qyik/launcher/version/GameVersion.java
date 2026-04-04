package com.qyik.launcher.version;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Represents a supported Minecraft game version with metadata.
 */
public final class GameVersion {

    private final String versionString;
    private final String releaseDate;
    private final String stability;
    private final String versionType;

    private static final List<GameVersion> ALL_VERSIONS;

    static {
        List<GameVersion> versions = new ArrayList<>();
        // 1.20.x series
        versions.add(new GameVersion("1.20.1", "2023-06-12", "Stable", "Release"));
        versions.add(new GameVersion("1.20.2", "2023-09-21", "Stable", "Release"));
        versions.add(new GameVersion("1.20.3", "2023-12-05", "Stable", "Release"));
        versions.add(new GameVersion("1.20.4", "2023-12-07", "Stable", "Release"));
        // 1.21.x series
        versions.add(new GameVersion("1.21.1", "2024-08-08", "Stable", "Release"));
        versions.add(new GameVersion("1.21.2", "2024-09-19", "Stable", "Release"));
        versions.add(new GameVersion("1.21.3", "2024-10-17", "Stable", "Release"));
        versions.add(new GameVersion("1.21.4", "2024-12-03", "Stable", "Release"));
        versions.add(new GameVersion("1.21.5", "2025-03-25", "Stable", "Release"));
        versions.add(new GameVersion("1.21.6", "2025-05-01", "Stable", "Release"));
        versions.add(new GameVersion("1.21.7", "2025-06-15", "Recent", "Release"));
        versions.add(new GameVersion("1.21.8", "2025-09-10", "Recent", "Release"));
        versions.add(new GameVersion("1.21.9", "2025-12-01", "Recent", "Release"));
        versions.add(new GameVersion("1.21.10", "2026-03-15", "Latest", "Release"));
        ALL_VERSIONS = Collections.unmodifiableList(versions);
    }

    public GameVersion(String versionString, String releaseDate, String stability, String versionType) {
        this.versionString = versionString;
        this.releaseDate = releaseDate;
        this.stability = stability;
        this.versionType = versionType;
    }

    public String getVersionString() {
        return versionString;
    }

    public String getReleaseDate() {
        return releaseDate;
    }

    public String getStability() {
        return stability;
    }

    public String getVersionType() {
        return versionType;
    }

    /**
     * Returns all supported versions in order.
     */
    public static List<GameVersion> getAllVersions() {
        return ALL_VERSIONS;
    }

    /**
     * Finds a GameVersion by its version string, or returns the latest if not found.
     */
    public static GameVersion fromString(String version) {
        return ALL_VERSIONS.stream()
                .filter(v -> v.versionString.equals(version))
                .findFirst()
                .orElse(ALL_VERSIONS.get(ALL_VERSIONS.size() - 1));
    }

    /**
     * Returns the latest supported version.
     */
    public static GameVersion latest() {
        return ALL_VERSIONS.get(ALL_VERSIONS.size() - 1);
    }

    @Override
    public String toString() {
        return versionString;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        GameVersion that = (GameVersion) o;
        return Objects.equals(versionString, that.versionString);
    }

    @Override
    public int hashCode() {
        return Objects.hash(versionString);
    }
}

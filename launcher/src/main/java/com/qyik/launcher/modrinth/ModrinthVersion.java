package com.qyik.launcher.modrinth;

import java.util.List;

/**
 * Represents a specific version/release of a Modrinth project.
 */
public record ModrinthVersion(
        String id,
        String projectId,
        String name,
        String versionNumber,
        List<String> gameVersions,
        List<String> loaders,
        List<ModrinthFile> files
) {
    /**
     * Creates a ModrinthVersion with minimal required fields.
     */
    public static ModrinthVersion of(String id, String projectId, String versionNumber,
                                      List<String> gameVersions, List<ModrinthFile> files) {
        return new ModrinthVersion(id, projectId, versionNumber, versionNumber,
                gameVersions, List.of("fabric"), files);
    }
}

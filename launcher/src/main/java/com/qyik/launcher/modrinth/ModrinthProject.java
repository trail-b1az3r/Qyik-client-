package com.qyik.launcher.modrinth;

import java.util.List;

/**
 * Represents a project (mod) from the Modrinth API.
 */
public record ModrinthProject(
        String id,
        String slug,
        String title,
        String description,
        String iconUrl,
        long downloads,
        List<String> categories,
        List<String> versions,
        String dateModified
) {
    /**
     * Creates a ModrinthProject with minimal required fields.
     */
    public static ModrinthProject of(String id, String title, String description) {
        return new ModrinthProject(id, id, title, description, null, 0, List.of(), List.of(), "");
    }
}

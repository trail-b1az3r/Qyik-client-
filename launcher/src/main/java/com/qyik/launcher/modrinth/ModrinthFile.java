package com.qyik.launcher.modrinth;

import java.util.Map;

/**
 * Represents a downloadable file from a Modrinth version.
 */
public record ModrinthFile(
        String url,
        String filename,
        long size,
        Map<String, String> hashes
) {
    /**
     * Creates a ModrinthFile with minimal fields.
     */
    public static ModrinthFile of(String url, String filename, long size) {
        return new ModrinthFile(url, filename, size, Map.of());
    }
}

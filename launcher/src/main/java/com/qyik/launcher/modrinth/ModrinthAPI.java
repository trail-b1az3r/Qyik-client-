package com.qyik.launcher.modrinth;

import com.google.gson.*;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

/**
 * Client for the Modrinth API v2 (api.modrinth.com/v2).
 */
public class ModrinthAPI {

    private static final String BASE_URL = "https://api.modrinth.com/v2";
    private static final String USER_AGENT = "QyikClient/1.0.0 (qyik-launcher)";
    private static final Gson GSON = new GsonBuilder().create();

    private final HttpClient httpClient;

    public ModrinthAPI() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Searches for mods on Modrinth.
     *
     * @param query    Search query string
     * @param category Category filter (nullable)
     * @param version  Game version filter (nullable)
     * @param offset   Pagination offset
     * @param limit    Results per page
     * @param sortBy   Sort order: relevance, downloads, follows, newest, updated
     * @return list of matching projects
     */
    public List<ModrinthProject> search(String query, String category, String version,
                                         int offset, int limit, String sortBy) throws IOException, InterruptedException {
        StringBuilder url = new StringBuilder(BASE_URL + "/search?");
        url.append("query=").append(encode(query));
        url.append("&limit=").append(limit);
        url.append("&offset=").append(offset);
        url.append("&index=").append(sortBy != null ? sortBy : "relevance");

        // Build facets
        List<String> facetGroups = new ArrayList<>();
        facetGroups.add("[\"project_type:mod\"]");
        if (category != null && !category.isBlank()) {
            facetGroups.add("[\"categories:" + category + "\"]");
        }
        if (version != null && !version.isBlank()) {
            facetGroups.add("[\"versions:" + version + "\"]");
        }
        url.append("&facets=[").append(String.join(",", facetGroups)).append("]");

        String responseBody = get(url.toString());
        JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
        JsonArray hits = json.getAsJsonArray("hits");

        List<ModrinthProject> results = new ArrayList<>();
        for (JsonElement element : hits) {
            JsonObject hit = element.getAsJsonObject();
            results.add(parseProject(hit));
        }
        return results;
    }

    /**
     * Gets detailed project information by ID or slug.
     */
    public ModrinthProject getProject(String idOrSlug) throws IOException, InterruptedException {
        String responseBody = get(BASE_URL + "/project/" + encode(idOrSlug));
        JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
        return parseProjectFull(json);
    }

    /**
     * Gets available versions of a project, filtered by game version and loader.
     */
    public List<ModrinthVersion> getVersions(String projectId, String gameVersion, String loader)
            throws IOException, InterruptedException {
        StringBuilder url = new StringBuilder(BASE_URL + "/project/" + encode(projectId) + "/version?");
        if (gameVersion != null && !gameVersion.isBlank()) {
            url.append("game_versions=[\"").append(gameVersion).append("\"]&");
        }
        if (loader != null && !loader.isBlank()) {
            url.append("loaders=[\"").append(loader).append("\"]");
        }

        String responseBody = get(url.toString());
        JsonArray array = JsonParser.parseString(responseBody).getAsJsonArray();

        List<ModrinthVersion> versions = new ArrayList<>();
        for (JsonElement element : array) {
            versions.add(parseVersion(element.getAsJsonObject()));
        }
        return versions;
    }

    /**
     * Downloads a mod file to the specified destination path.
     */
    public void downloadMod(String fileUrl, Path destPath) throws IOException, InterruptedException {
        Files.createDirectories(destPath.getParent());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(fileUrl))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();

        HttpResponse<InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());

        if (response.statusCode() != 200) {
            throw new IOException("Download failed with status " + response.statusCode());
        }

        try (InputStream is = response.body()) {
            Files.copy(is, destPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String get(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IOException("API request failed with status " + response.statusCode()
                    + ": " + response.body());
        }

        return response.body();
    }

    private ModrinthProject parseProject(JsonObject hit) {
        return new ModrinthProject(
                getStr(hit, "project_id", getStr(hit, "id", "")),
                getStr(hit, "slug", ""),
                getStr(hit, "title", "Unknown"),
                getStr(hit, "description", ""),
                getStr(hit, "icon_url", null),
                hit.has("downloads") ? hit.get("downloads").getAsLong() : 0,
                jsonArrayToStringList(hit.getAsJsonArray("categories")),
                jsonArrayToStringList(hit.getAsJsonArray("versions")),
                getStr(hit, "date_modified", "")
        );
    }

    private ModrinthProject parseProjectFull(JsonObject json) {
        return new ModrinthProject(
                getStr(json, "id", ""),
                getStr(json, "slug", ""),
                getStr(json, "title", "Unknown"),
                getStr(json, "description", ""),
                getStr(json, "icon_url", null),
                json.has("downloads") ? json.get("downloads").getAsLong() : 0,
                jsonArrayToStringList(json.getAsJsonArray("categories")),
                jsonArrayToStringList(json.getAsJsonArray("versions")),
                getStr(json, "updated", "")
        );
    }

    private ModrinthVersion parseVersion(JsonObject json) {
        List<ModrinthFile> files = new ArrayList<>();
        JsonArray filesArray = json.getAsJsonArray("files");
        if (filesArray != null) {
            for (JsonElement fileEl : filesArray) {
                JsonObject fileObj = fileEl.getAsJsonObject();
                Map<String, String> hashes = Map.of();
                if (fileObj.has("hashes") && fileObj.get("hashes").isJsonObject()) {
                    JsonObject hashObj = fileObj.getAsJsonObject("hashes");
                    hashes = new java.util.HashMap<>();
                    for (var entry : hashObj.entrySet()) {
                        hashes.put(entry.getKey(), entry.getValue().getAsString());
                    }
                }
                files.add(new ModrinthFile(
                        getStr(fileObj, "url", ""),
                        getStr(fileObj, "filename", ""),
                        fileObj.has("size") ? fileObj.get("size").getAsLong() : 0,
                        hashes
                ));
            }
        }

        return new ModrinthVersion(
                getStr(json, "id", ""),
                getStr(json, "project_id", ""),
                getStr(json, "name", ""),
                getStr(json, "version_number", ""),
                jsonArrayToStringList(json.getAsJsonArray("game_versions")),
                jsonArrayToStringList(json.getAsJsonArray("loaders")),
                files
        );
    }

    private String getStr(JsonObject obj, String key, String defaultVal) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString();
        }
        return defaultVal;
    }

    private List<String> jsonArrayToStringList(JsonArray array) {
        if (array == null) return List.of();
        return StreamSupport.stream(array.spliterator(), false)
                .filter(e -> !e.isJsonNull())
                .map(JsonElement::getAsString)
                .toList();
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

package com.qyik.hacks.config;

import com.google.gson.*;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Handles persistence of all hack module states and settings in JSON format.
 * Also stores whether the user has accepted the terms of service.
 */
public class HacksConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger("QyikHacks/Config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static HacksConfig instance;

    private final Path configDir;
    private final Path modulesFile;
    private final Path termsFile;

    private boolean termsAccepted = false;

    public HacksConfig() {
        instance = this;
        configDir = FabricLoader.getInstance().getConfigDir().resolve("qyik-hacks");
        modulesFile = configDir.resolve("modules.json");
        termsFile = configDir.resolve("terms.json");

        try {
            Files.createDirectories(configDir);
        } catch (IOException e) {
            LOGGER.error("Failed to create config directory", e);
        }

        loadTermsAcceptance();
    }

    public static HacksConfig getInstance() {
        return instance;
    }

    // --- Terms acceptance ---

    public boolean isTermsAccepted() {
        return termsAccepted;
    }

    public void setTermsAccepted(boolean accepted) {
        this.termsAccepted = accepted;
        saveTermsAcceptance();
    }

    private void loadTermsAcceptance() {
        if (!Files.exists(termsFile)) {
            termsAccepted = false;
            return;
        }
        try (Reader reader = Files.newBufferedReader(termsFile, StandardCharsets.UTF_8)) {
            JsonObject obj = GSON.fromJson(reader, JsonObject.class);
            if (obj != null && obj.has("accepted")) {
                termsAccepted = obj.get("accepted").getAsBoolean();
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load terms acceptance", e);
            termsAccepted = false;
        }
    }

    private void saveTermsAcceptance() {
        try (Writer writer = Files.newBufferedWriter(termsFile, StandardCharsets.UTF_8)) {
            JsonObject obj = new JsonObject();
            obj.addProperty("accepted", termsAccepted);
            obj.addProperty("acceptedAt", System.currentTimeMillis());
            GSON.toJson(obj, writer);
        } catch (IOException e) {
            LOGGER.error("Failed to save terms acceptance", e);
        }
    }

    // --- Module save / load ---

    /**
     * Save all module enabled states and settings to JSON.
     */
    public void saveModules(List<HackModule> modules) {
        JsonObject root = new JsonObject();

        for (HackModule module : modules) {
            JsonObject moduleObj = new JsonObject();
            moduleObj.addProperty("enabled", module.isEnabled());
            moduleObj.addProperty("keybind", module.getKeybind());

            // Settings
            if (!module.getSettings().isEmpty()) {
                JsonObject settingsObj = new JsonObject();
                for (Setting<?> setting : module.getSettings()) {
                    settingsObj.add(setting.getName(), setting.toJson());
                }
                moduleObj.add("settings", settingsObj);
            }

            root.add(module.getName(), moduleObj);
        }

        try (Writer writer = Files.newBufferedWriter(modulesFile, StandardCharsets.UTF_8)) {
            GSON.toJson(root, writer);
            LOGGER.info("Saved {} module configurations", modules.size());
        } catch (IOException e) {
            LOGGER.error("Failed to save module configurations", e);
        }
    }

    /**
     * Load module enabled states and settings from JSON.
     */
    public void loadModules(List<HackModule> modules) {
        if (!Files.exists(modulesFile)) {
            LOGGER.info("No module config found, using defaults");
            return;
        }

        try (Reader reader = Files.newBufferedReader(modulesFile, StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (root == null) return;

            for (HackModule module : modules) {
                JsonElement elem = root.get(module.getName());
                if (elem == null || !elem.isJsonObject()) continue;

                JsonObject moduleObj = elem.getAsJsonObject();

                // Restore keybind
                if (moduleObj.has("keybind")) {
                    module.setKeybind(moduleObj.get("keybind").getAsInt());
                }

                // Restore settings
                if (moduleObj.has("settings")) {
                    JsonObject settingsObj = moduleObj.getAsJsonObject("settings");
                    for (Setting<?> setting : module.getSettings()) {
                        JsonElement settingElem = settingsObj.get(setting.getName());
                        if (settingElem != null) {
                            setting.fromJson(settingElem);
                        }
                    }
                }

                // Restore enabled state last (after settings are loaded)
                if (moduleObj.has("enabled") && moduleObj.get("enabled").getAsBoolean()) {
                    if (termsAccepted) {
                        module.setEnabled(true);
                    }
                }
            }

            LOGGER.info("Loaded module configurations");
        } catch (Exception e) {
            LOGGER.error("Failed to load module configurations", e);
        }
    }
}

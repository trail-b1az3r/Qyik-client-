package com.qyik.hacks.modules;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.event.events.RenderEvent;
import com.qyik.hacks.event.events.TickEvent;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Abstract base class for all hack modules.
 * Each module has a name, description, category, keybind, and a list of configurable settings.
 */
public abstract class HackModule {

    private static final Logger LOGGER = LoggerFactory.getLogger("QyikHacks/Module");

    protected final MinecraftClient mc = MinecraftClient.getInstance();

    private final String name;
    private final String description;
    private final Category category;
    private boolean enabled;
    private int keybind;
    private final List<Setting<?>> settings = new ArrayList<>();

    public HackModule(String name, String description, Category category, int keybind) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.keybind = keybind;
        this.enabled = false;
    }

    // --- Lifecycle ---

    /**
     * Called when the module is enabled. Override to set up state.
     */
    public void onEnable() {
        QyikHacks.getInstance().getEventBus().register(this);
        LOGGER.info("Enabled module: {}", name);
    }

    /**
     * Called when the module is disabled. Override to clean up.
     */
    public void onDisable() {
        QyikHacks.getInstance().getEventBus().unregister(this);
        LOGGER.info("Disabled module: {}", name);
    }

    /**
     * Called every client tick when the module is enabled.
     * Default implementation does nothing; override as needed.
     */
    public void onTick(TickEvent event) {
    }

    /**
     * Called during world rendering when the module is enabled.
     * Default implementation does nothing; override as needed.
     */
    public void onRender(RenderEvent event) {
    }

    // --- Toggle ---

    public void toggle() {
        setEnabled(!enabled);
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) return;

        // Check terms acceptance before enabling
        if (enabled && !QyikHacks.getInstance().isTermsAccepted()) {
            LOGGER.warn("Cannot enable {} - terms not accepted", name);
            return;
        }

        this.enabled = enabled;
        if (enabled) {
            onEnable();
        } else {
            onDisable();
        }
    }

    // --- Settings helpers ---

    protected <T> Setting<T> addSetting(Setting<T> setting) {
        settings.add(setting);
        return setting;
    }

    protected Setting<Boolean> booleanSetting(String name, String description, boolean defaultValue) {
        return addSetting(new Setting<>(name, description, defaultValue));
    }

    protected Setting<Double> numberSetting(String name, String description, double defaultValue, double min, double max) {
        return addSetting(new Setting<>(name, description, defaultValue, min, max));
    }

    protected Setting<Integer> intSetting(String name, String description, int defaultValue, int min, int max) {
        return addSetting(new Setting<>(name, description, defaultValue, min, max));
    }

    protected <E extends Enum<E>> Setting<E> enumSetting(String name, String description, E defaultValue) {
        return addSetting(new Setting<>(name, description, defaultValue));
    }

    protected Setting<String> stringSetting(String name, String description, String defaultValue) {
        return addSetting(new Setting<>(name, description, defaultValue));
    }

    // --- Getters / Setters ---

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Category getCategory() {
        return category;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getKeybind() {
        return keybind;
    }

    public void setKeybind(int keybind) {
        this.keybind = keybind;
    }

    public List<Setting<?>> getSettings() {
        return settings;
    }

    /**
     * Returns a short info string displayed on the HUD next to the module name.
     * Override to show setting values, e.g., "[5.0]" for fly speed.
     */
    public String getHudInfo() {
        return "";
    }

    // --- Category enum ---

    public enum Category {
        MOVEMENT("Movement"),
        COMBAT("Combat"),
        RENDER("Render"),
        WORLD("World");

        private final String displayName;

        Category(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }
}

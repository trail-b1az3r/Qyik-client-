package com.qyik.hacks.modules;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.config.HacksConfig;
import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.KeyEvent;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.event.events.RenderEvent;
import com.qyik.hacks.modules.combat.*;
import com.qyik.hacks.modules.movement.*;
import com.qyik.hacks.modules.render.*;
import com.qyik.hacks.modules.world.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Manages all hack modules: registration, keybind handling, tick/render dispatch, save/load.
 */
public class ModuleManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("QyikHacks/ModuleManager");

    private final List<HackModule> modules = new CopyOnWriteArrayList<>();
    private final Map<String, HackModule> modulesByName = new LinkedHashMap<>();

    public ModuleManager() {
    }

    /**
     * Register all built-in modules.
     */
    public void init() {
        // Movement
        register(new FlyHack());
        register(new AutoFlyTo());
        register(new SpeedHack());
        register(new NoFallHack());

        // Combat
        register(new ReachHack());
        register(new AutoShield());
        register(new KillAura());
        register(new Criticals());

        // Render
        register(new XRayHack());
        register(new ESPHack());
        register(new Fullbright());
        register(new Tracers());

        // World
        register(new Freecam());
        register(new ChunkLoaderHack());

        LOGGER.info("Registered {} hack modules", modules.size());

        // Register this manager on the event bus to handle keybinds and dispatching
        QyikHacks.getInstance().getEventBus().register(this);
    }

    private void register(HackModule module) {
        modules.add(module);
        modulesByName.put(module.getName().toLowerCase(Locale.ROOT), module);
    }

    // --- Queries ---

    public List<HackModule> getModules() {
        return Collections.unmodifiableList(modules);
    }

    public HackModule getModule(String name) {
        return modulesByName.get(name.toLowerCase(Locale.ROOT));
    }

    @SuppressWarnings("unchecked")
    public <T extends HackModule> T getModule(Class<T> clazz) {
        for (HackModule module : modules) {
            if (clazz.isInstance(module)) {
                return (T) module;
            }
        }
        return null;
    }

    public List<HackModule> getModulesByCategory(HackModule.Category category) {
        return modules.stream()
                .filter(m -> m.getCategory() == category)
                .collect(Collectors.toList());
    }

    public List<HackModule> getEnabledModules() {
        return modules.stream()
                .filter(HackModule::isEnabled)
                .collect(Collectors.toList());
    }

    // --- Event handlers ---

    @EventHandler(priority = EventHandler.HIGHEST)
    public void onKey(KeyEvent event) {
        if (!event.isPress()) return;
        if (!QyikHacks.getInstance().isTermsAccepted()) return;

        // Screen is open - don't process module keybinds
        if (net.minecraft.client.MinecraftClient.getInstance().currentScreen != null) return;

        for (HackModule module : modules) {
            if (module.getKeybind() != -1 && module.getKeybind() == event.getKey()) {
                module.toggle();
            }
        }
    }

    @EventHandler
    public void onTick(TickEvent event) {
        for (HackModule module : modules) {
            if (module.isEnabled()) {
                try {
                    module.onTick(event);
                } catch (Exception e) {
                    LOGGER.error("Error in {}.onTick", module.getName(), e);
                }
            }
        }
    }

    @EventHandler
    public void onRender(RenderEvent event) {
        for (HackModule module : modules) {
            if (module.isEnabled()) {
                try {
                    module.onRender(event);
                } catch (Exception e) {
                    LOGGER.error("Error in {}.onRender", module.getName(), e);
                }
            }
        }
    }

    // --- Save / Load ---

    public void saveAll() {
        HacksConfig.getInstance().saveModules(modules);
    }

    public void loadAll() {
        HacksConfig.getInstance().loadModules(modules);
    }
}

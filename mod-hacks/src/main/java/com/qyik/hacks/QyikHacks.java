package com.qyik.hacks;

import com.qyik.hacks.config.HacksConfig;
import com.qyik.hacks.event.EventBus;
import com.qyik.hacks.event.events.KeyEvent;
import com.qyik.hacks.event.events.RenderEvent;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.gui.HackMenuScreen;
import com.qyik.hacks.gui.HudOverlay;
import com.qyik.hacks.gui.TermsScreen;
import com.qyik.hacks.modules.ModuleManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QyikHacks - Fabric mod providing hack/cheat modules for Minecraft.
 *
 * USAGE RESTRICTION: These features may only be used in singleplayer or on servers
 * where you have explicit permission from the server owner. Users must accept
 * terms of service before any modules can be activated.
 */
public class QyikHacks implements ClientModInitializer {

    public static final String MOD_ID = "qyik-hacks";
    private static final Logger LOGGER = LoggerFactory.getLogger("QyikHacks");

    private static QyikHacks instance;

    private EventBus eventBus;
    private ModuleManager moduleManager;
    private HacksConfig config;
    private HudOverlay hudOverlay;

    private KeyBinding openMenuKey;
    private KeyBinding openTermsKey;

    private long tickCount = 0;

    @Override
    public void onInitializeClient() {
        instance = this;

        LOGGER.info("Initializing QyikHacks...");

        // Initialize config (loads terms acceptance)
        config = new HacksConfig();

        // Initialize event bus
        eventBus = new EventBus();

        // Initialize module manager and register all modules
        moduleManager = new ModuleManager();
        moduleManager.init();

        // Load saved module states
        moduleManager.loadAll();

        // Register keybinds
        registerKeybinds();

        // Register Fabric event hooks to bridge into our event system
        registerFabricEvents();

        // Initialize and register HUD overlay
        hudOverlay = new HudOverlay();
        hudOverlay.register();

        LOGGER.info("QyikHacks initialized with {} modules", moduleManager.getModules().size());
        if (!config.isTermsAccepted()) {
            LOGGER.info("Terms not yet accepted. Press F12 to open terms screen.");
        }
    }

    /**
     * Register keybindings with Fabric's key binding API.
     */
    private void registerKeybinds() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.qyik-hacks.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "category.qyik-hacks"
        ));

        openTermsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.qyik-hacks.open_terms",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_F12,
                "category.qyik-hacks"
        ));
    }

    /**
     * Register Fabric API event callbacks and bridge them to our EventBus.
     */
    private void registerFabricEvents() {
        // Client tick event - fires our TickEvent and handles keybinds
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;

            // Handle menu keybind
            if (openMenuKey.wasPressed()) {
                if (!config.isTermsAccepted()) {
                    // Show terms screen instead if not accepted
                    client.setScreen(new TermsScreen(client.currentScreen));
                } else {
                    client.setScreen(new HackMenuScreen());
                }
            }

            // Handle terms keybind
            if (openTermsKey.wasPressed()) {
                client.setScreen(new TermsScreen(client.currentScreen));
            }

            // Only dispatch events if terms are accepted
            if (config.isTermsAccepted()) {
                eventBus.post(new TickEvent(tickCount));
            }
        });

        // World render event - fires our RenderEvent
        WorldRenderEvents.AFTER_ENTITIES.register((WorldRenderContext context) -> {
            if (config.isTermsAccepted()) {
                eventBus.post(new RenderEvent(context.matrixStack(), context.tickCounter().getTickDelta(true)));
            }
        });

        // Key callback for our custom KeyEvent (used by ModuleManager for keybind toggles)
        // This is registered separately because Fabric's keybinding system doesn't expose raw key events
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            // We rely on GLFW callback installed by the mixin for raw key events
            // The mixin posts KeyEvent to our eventBus
        });
    }

    // --- Accessors ---

    public static QyikHacks getInstance() {
        return instance;
    }

    public EventBus getEventBus() {
        return eventBus;
    }

    public ModuleManager getModuleManager() {
        return moduleManager;
    }

    public HacksConfig getConfig() {
        return config;
    }

    public boolean isTermsAccepted() {
        return config != null && config.isTermsAccepted();
    }

    /**
     * Save all module states and settings. Called on shutdown or manually.
     */
    public void saveAll() {
        if (moduleManager != null) {
            moduleManager.saveAll();
        }
    }
}

package com.qyik.hacks.gui;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.HackModule;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * HUD overlay that displays active hack modules in the top-right corner.
 * Shows module name with key info (e.g., speed value, target coordinates).
 * Toggled with F1 (Minecraft's default HUD toggle).
 */
public class HudOverlay implements HudRenderCallback {

    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final int BG_COLOR = 0x80000000;
    private static final int PADDING = 3;
    private static final int LINE_HEIGHT = 12;

    // Category colors for visual distinction
    private static final int COLOR_MOVEMENT = 0x55FFFF;
    private static final int COLOR_COMBAT = 0xFF5555;
    private static final int COLOR_RENDER = 0xFFAA00;
    private static final int COLOR_WORLD = 0x55FF55;

    public HudOverlay() {
    }

    /**
     * Register this overlay with Fabric's HUD render callback.
     */
    public void register() {
        HudRenderCallback.EVENT.register(this);
    }

    @Override
    public void onHudRender(DrawContext drawContext, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        // Don't render if HUD is hidden (F1) or a screen is open
        if (mc.options.hudHidden) return;

        // Don't render if terms not accepted
        if (!QyikHacks.getInstance().isTermsAccepted()) return;

        TextRenderer textRenderer = mc.textRenderer;
        int screenWidth = mc.getWindow().getScaledWidth();

        // Collect enabled modules, sorted by name length (longest first for visual alignment)
        List<HackModule> enabledModules = QyikHacks.getInstance().getModuleManager().getEnabledModules()
                .stream()
                .sorted(Comparator.comparingInt((HackModule m) -> {
                    String display = getDisplayText(m);
                    return textRenderer.getWidth(display);
                }).reversed())
                .collect(Collectors.toList());

        if (enabledModules.isEmpty()) return;

        // Render the "QyikHacks" watermark
        int watermarkWidth = textRenderer.getWidth("QyikHacks");
        drawContext.drawTextWithShadow(textRenderer, "QyikHacks",
                screenWidth - watermarkWidth - PADDING - 2, PADDING, 0x5555FF);

        // Render each active module
        int y = PADDING + LINE_HEIGHT + 2;
        for (HackModule module : enabledModules) {
            String displayText = getDisplayText(module);
            int textWidth = textRenderer.getWidth(displayText);
            int x = screenWidth - textWidth - PADDING - 2;

            // Background bar
            drawContext.fill(x - PADDING, y - 1,
                    screenWidth - 1, y + LINE_HEIGHT - 1,
                    BG_COLOR);

            // Category color bar on the right edge
            int categoryColor = getCategoryColor(module.getCategory());
            drawContext.fill(screenWidth - 2, y - 1,
                    screenWidth, y + LINE_HEIGHT - 1,
                    categoryColor | 0xFF000000);

            // Module text
            drawContext.drawTextWithShadow(textRenderer, displayText, x, y, categoryColor);

            y += LINE_HEIGHT;
        }
    }

    /**
     * Get the display text for a module: "Name [info]" or just "Name".
     */
    private String getDisplayText(HackModule module) {
        String info = module.getHudInfo();
        if (info != null && !info.isEmpty()) {
            return module.getName() + " " + info;
        }
        return module.getName();
    }

    /**
     * Get the color for a module's category.
     */
    private int getCategoryColor(HackModule.Category category) {
        return switch (category) {
            case MOVEMENT -> COLOR_MOVEMENT;
            case COMBAT -> COLOR_COMBAT;
            case RENDER -> COLOR_RENDER;
            case WORLD -> COLOR_WORLD;
        };
    }
}

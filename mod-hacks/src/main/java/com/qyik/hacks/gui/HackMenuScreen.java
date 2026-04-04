package com.qyik.hacks.gui;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.stream.Collectors;

/**
 * In-game GUI for managing hack modules.
 * Opened with RIGHT_SHIFT. Shows modules organized by category in draggable windows.
 * Left-click to toggle modules, right-click to open settings.
 */
public class HackMenuScreen extends Screen {

    // Layout constants
    private static final int CATEGORY_WIDTH = 140;
    private static final int CATEGORY_HEADER_HEIGHT = 22;
    private static final int MODULE_HEIGHT = 18;
    private static final int SETTINGS_WIDTH = 180;
    private static final int PADDING = 4;

    // Dark theme colors
    private static final int BG_COLOR = 0xE0141420;
    private static final int HEADER_COLOR = 0xFF1E1E30;
    private static final int MODULE_BG = 0xC0181828;
    private static final int MODULE_HOVER = 0xC0252540;
    private static final int MODULE_ENABLED = 0xC0203020;
    private static final int TEXT_COLOR = 0xDDDDDD;
    private static final int TEXT_ENABLED = 0x55FF55;
    private static final int TEXT_DISABLED = 0xAAAAAA;
    private static final int ACCENT_COLOR = 0xFF5555FF;
    private static final int SETTINGS_BG = 0xE01A1A2A;

    // Category window positions (draggable)
    private final Map<HackModule.Category, int[]> categoryPositions = new HashMap<>();
    private HackModule.Category draggingCategory = null;
    private int dragOffsetX, dragOffsetY;

    // Settings panel
    private HackModule selectedModule = null;
    private int settingsX, settingsY;

    // Search
    private TextFieldWidget searchField;
    private String searchText = "";

    public HackMenuScreen() {
        super(Text.literal("QyikHacks Menu"));
    }

    @Override
    protected void init() {
        super.init();

        // Initialize category positions in a grid layout
        int startX = 20;
        int startY = 50;
        int col = 0;

        for (HackModule.Category category : HackModule.Category.values()) {
            if (!categoryPositions.containsKey(category)) {
                categoryPositions.put(category, new int[]{startX + col * (CATEGORY_WIDTH + 15), startY});
            }
            col++;
            if (col >= 4) {
                col = 0;
                startY += 200;
            }
        }

        // Search bar at top
        searchField = new TextFieldWidget(textRenderer, width / 2 - 100, 10, 200, 18, Text.literal("Search..."));
        searchField.setPlaceholder(Text.literal("Search modules..."));
        searchField.setChangedListener(text -> searchText = text.toLowerCase(Locale.ROOT));
        addDrawableChild(searchField);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Semi-transparent background overlay
        context.fill(0, 0, width, height, 0x80000000);

        // Title
        context.drawCenteredTextWithShadow(textRenderer, "QyikHacks", width / 2, 2, ACCENT_COLOR);

        // Render each category window
        for (HackModule.Category category : HackModule.Category.values()) {
            renderCategoryWindow(context, category, mouseX, mouseY);
        }

        // Render settings panel if a module is selected
        if (selectedModule != null) {
            renderSettingsPanel(context, mouseX, mouseY);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    /**
     * Render a category window with its modules.
     */
    private void renderCategoryWindow(DrawContext context, HackModule.Category category, int mouseX, int mouseY) {
        int[] pos = categoryPositions.get(category);
        int x = pos[0];
        int y = pos[1];

        List<HackModule> modules = getFilteredModules(category);
        int windowHeight = CATEGORY_HEADER_HEIGHT + modules.size() * MODULE_HEIGHT + PADDING * 2;

        // Window background
        context.fill(x, y, x + CATEGORY_WIDTH, y + windowHeight, BG_COLOR);

        // Header
        context.fill(x, y, x + CATEGORY_WIDTH, y + CATEGORY_HEADER_HEIGHT, HEADER_COLOR);
        context.fill(x, y + CATEGORY_HEADER_HEIGHT - 1, x + CATEGORY_WIDTH, y + CATEGORY_HEADER_HEIGHT, ACCENT_COLOR);
        context.drawCenteredTextWithShadow(textRenderer, category.getDisplayName(),
                x + CATEGORY_WIDTH / 2, y + 6, TEXT_COLOR);

        // Modules
        int moduleY = y + CATEGORY_HEADER_HEIGHT + PADDING;
        for (HackModule module : modules) {
            boolean hovered = mouseX >= x + PADDING && mouseX < x + CATEGORY_WIDTH - PADDING
                    && mouseY >= moduleY && mouseY < moduleY + MODULE_HEIGHT;

            // Module background
            int bgColor = module.isEnabled() ? MODULE_ENABLED : (hovered ? MODULE_HOVER : MODULE_BG);
            context.fill(x + PADDING, moduleY, x + CATEGORY_WIDTH - PADDING, moduleY + MODULE_HEIGHT - 1, bgColor);

            // Module name
            int textColor = module.isEnabled() ? TEXT_ENABLED : TEXT_DISABLED;
            context.drawTextWithShadow(textRenderer, module.getName(), x + PADDING + 4, moduleY + 4, textColor);

            // Keybind indicator
            String keyName = module.getKeybind() != -1 ? GLFW.glfwGetKeyName(module.getKeybind(), 0) : "";
            if (keyName == null) keyName = "?";
            if (module.getKeybind() != -1) {
                context.drawTextWithShadow(textRenderer, "[" + keyName.toUpperCase() + "]",
                        x + CATEGORY_WIDTH - PADDING - 4 - textRenderer.getWidth("[" + keyName.toUpperCase() + "]"),
                        moduleY + 4, 0x888888);
            }

            moduleY += MODULE_HEIGHT;
        }

        // Border
        drawBorder(context, x, y, x + CATEGORY_WIDTH, y + windowHeight, 0x40FFFFFF);
    }

    /**
     * Render the settings panel for the selected module.
     */
    private void renderSettingsPanel(DrawContext context, int mouseX, int mouseY) {
        List<Setting<?>> settings = selectedModule.getSettings();
        if (settings.isEmpty()) {
            selectedModule = null;
            return;
        }

        int panelHeight = 25 + settings.size() * 22 + PADDING * 2;

        // Panel background
        context.fill(settingsX, settingsY, settingsX + SETTINGS_WIDTH, settingsY + panelHeight, SETTINGS_BG);
        drawBorder(context, settingsX, settingsY, settingsX + SETTINGS_WIDTH, settingsY + panelHeight, ACCENT_COLOR);

        // Module name header
        context.drawTextWithShadow(textRenderer, selectedModule.getName() + " Settings",
                settingsX + PADDING + 2, settingsY + PADDING, TEXT_COLOR);

        int sy = settingsY + 25;
        for (Setting<?> setting : settings) {
            boolean hovered = mouseX >= settingsX + PADDING && mouseX < settingsX + SETTINGS_WIDTH - PADDING
                    && mouseY >= sy && mouseY < sy + 20;

            // Setting background
            context.fill(settingsX + PADDING, sy, settingsX + SETTINGS_WIDTH - PADDING, sy + 20, hovered ? 0x40FFFFFF : 0x20FFFFFF);

            // Setting name and value
            String displayText = setting.getName() + ": ";
            String valueText;

            if (setting.isBoolean()) {
                valueText = (Boolean) setting.getValue() ? "ON" : "OFF";
                int valueColor = (Boolean) setting.getValue() ? 0x55FF55 : 0xFF5555;
                context.drawTextWithShadow(textRenderer, displayText, settingsX + PADDING + 4, sy + 5, TEXT_COLOR);
                context.drawTextWithShadow(textRenderer, valueText,
                        settingsX + PADDING + 4 + textRenderer.getWidth(displayText), sy + 5, valueColor);
            } else if (setting.isNumber()) {
                Number val = (Number) setting.getValue();
                if (val instanceof Integer) {
                    valueText = String.valueOf(val.intValue());
                } else {
                    valueText = String.format("%.1f", val.doubleValue());
                }
                context.drawTextWithShadow(textRenderer, displayText, settingsX + PADDING + 4, sy + 5, TEXT_COLOR);
                context.drawTextWithShadow(textRenderer, valueText,
                        settingsX + PADDING + 4 + textRenderer.getWidth(displayText), sy + 5, 0xAAAAFF);

                // Draw slider bar
                if (setting.getMin() != null) {
                    int barX = settingsX + PADDING + 4;
                    int barW = SETTINGS_WIDTH - PADDING * 2 - 8;
                    int barY = sy + 16;
                    double progress = (val.doubleValue() - ((Number) setting.getMin()).doubleValue())
                            / (((Number) setting.getMax()).doubleValue() - ((Number) setting.getMin()).doubleValue());
                    context.fill(barX, barY, barX + barW, barY + 2, 0x40FFFFFF);
                    context.fill(barX, barY, barX + (int) (barW * progress), barY + 2, ACCENT_COLOR);
                }
            } else {
                valueText = String.valueOf(setting.getValue());
                context.drawTextWithShadow(textRenderer, displayText + valueText, settingsX + PADDING + 4, sy + 5, TEXT_COLOR);
            }

            sy += 22;
        }
    }

    /**
     * Get modules for a category, filtered by search text.
     */
    private List<HackModule> getFilteredModules(HackModule.Category category) {
        List<HackModule> modules = QyikHacks.getInstance().getModuleManager().getModulesByCategory(category);
        if (searchText.isEmpty()) return modules;
        return modules.stream()
                .filter(m -> m.getName().toLowerCase(Locale.ROOT).contains(searchText)
                        || m.getDescription().toLowerCase(Locale.ROOT).contains(searchText))
                .collect(Collectors.toList());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Check category header drags and module clicks
        for (HackModule.Category category : HackModule.Category.values()) {
            int[] pos = categoryPositions.get(category);
            int x = pos[0];
            int y = pos[1];

            // Header drag
            if (mouseX >= x && mouseX < x + CATEGORY_WIDTH && mouseY >= y && mouseY < y + CATEGORY_HEADER_HEIGHT) {
                if (button == 0) {
                    draggingCategory = category;
                    dragOffsetX = (int) mouseX - x;
                    dragOffsetY = (int) mouseY - y;
                    return true;
                }
            }

            // Module clicks
            List<HackModule> modules = getFilteredModules(category);
            int moduleY = y + CATEGORY_HEADER_HEIGHT + PADDING;
            for (HackModule module : modules) {
                if (mouseX >= x + PADDING && mouseX < x + CATEGORY_WIDTH - PADDING
                        && mouseY >= moduleY && mouseY < moduleY + MODULE_HEIGHT) {

                    if (button == 0) {
                        // Left click: toggle module
                        module.toggle();
                        return true;
                    } else if (button == 1) {
                        // Right click: open settings panel
                        if (selectedModule == module) {
                            selectedModule = null; // Close if already open
                        } else {
                            selectedModule = module;
                            settingsX = (int) mouseX + 10;
                            settingsY = (int) mouseY;
                            // Keep settings panel on screen
                            if (settingsX + SETTINGS_WIDTH > width) {
                                settingsX = (int) mouseX - SETTINGS_WIDTH - 10;
                            }
                        }
                        return true;
                    }
                }
                moduleY += MODULE_HEIGHT;
            }
        }

        // Click on settings panel - handle boolean toggles and slider adjustments
        if (selectedModule != null && button == 0) {
            if (handleSettingsClick(mouseX, mouseY)) return true;
        }

        // Click outside settings panel closes it
        if (selectedModule != null && button == 0) {
            selectedModule = null;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * Handle clicks on the settings panel (toggle booleans, adjust sliders).
     */
    @SuppressWarnings("unchecked")
    private boolean handleSettingsClick(double mouseX, double mouseY) {
        List<Setting<?>> settings = selectedModule.getSettings();
        int sy = settingsY + 25;

        for (Setting<?> setting : settings) {
            if (mouseX >= settingsX + PADDING && mouseX < settingsX + SETTINGS_WIDTH - PADDING
                    && mouseY >= sy && mouseY < sy + 20) {

                if (setting.isBoolean()) {
                    Setting<Boolean> boolSetting = (Setting<Boolean>) setting;
                    boolSetting.setValue(!boolSetting.getValue());
                    return true;
                } else if (setting.isNumber() && setting.getMin() != null) {
                    // Slider click: calculate new value based on click position
                    int barX = settingsX + PADDING + 4;
                    int barW = SETTINGS_WIDTH - PADDING * 2 - 8;
                    double progress = Math.max(0, Math.min(1, (mouseX - barX) / barW));

                    Number min = (Number) setting.getMin();
                    Number max = (Number) setting.getMax();
                    double newVal = min.doubleValue() + progress * (max.doubleValue() - min.doubleValue());

                    if (setting.getValue() instanceof Integer) {
                        ((Setting<Integer>) setting).setValue((int) Math.round(newVal));
                    } else if (setting.getValue() instanceof Double) {
                        ((Setting<Double>) setting).setValue(Math.round(newVal * 10.0) / 10.0);
                    } else if (setting.getValue() instanceof Float) {
                        ((Setting<Float>) setting).setValue((float) (Math.round(newVal * 10.0) / 10.0));
                    }
                    return true;
                } else if (setting.getValue() instanceof Enum) {
                    // Cycle through enum values
                    Enum<?> current = (Enum<?>) setting.getValue();
                    Enum<?>[] constants = current.getDeclaringClass().getEnumConstants();
                    int next = (current.ordinal() + 1) % constants.length;
                    ((Setting) setting).setValue(constants[next]);
                    return true;
                }
            }
            sy += 22;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingCategory != null && button == 0) {
            int[] pos = categoryPositions.get(draggingCategory);
            pos[0] = (int) mouseX - dragOffsetX;
            pos[1] = (int) mouseY - dragOffsetY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingCategory = null;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // Scroll on settings panel adjusts number values
        if (selectedModule != null) {
            List<Setting<?>> settings = selectedModule.getSettings();
            int sy = settingsY + 25;

            for (Setting<?> setting : settings) {
                if (mouseX >= settingsX + PADDING && mouseX < settingsX + SETTINGS_WIDTH - PADDING
                        && mouseY >= sy && mouseY < sy + 20 && setting.isNumber()) {
                    adjustNumberSetting(setting, verticalAmount > 0);
                    return true;
                }
                sy += 22;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @SuppressWarnings("unchecked")
    private void adjustNumberSetting(Setting<?> setting, boolean increase) {
        if (setting.getValue() instanceof Double) {
            Setting<Double> s = (Setting<Double>) setting;
            double step = 0.1;
            s.setValue(s.getValue() + (increase ? step : -step));
        } else if (setting.getValue() instanceof Integer) {
            Setting<Integer> s = (Setting<Integer>) setting;
            s.setValue(s.getValue() + (increase ? 1 : -1));
        } else if (setting.getValue() instanceof Float) {
            Setting<Float> s = (Setting<Float>) setting;
            s.setValue(s.getValue() + (increase ? 0.1f : -0.1f));
        }
    }

    private void drawBorder(DrawContext context, int x1, int y1, int x2, int y2, int color) {
        context.fill(x1, y1, x2, y1 + 1, color);       // Top
        context.fill(x1, y2 - 1, x2, y2, color);       // Bottom
        context.fill(x1, y1, x1 + 1, y2, color);       // Left
        context.fill(x2 - 1, y1, x2, y2, color);       // Right
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

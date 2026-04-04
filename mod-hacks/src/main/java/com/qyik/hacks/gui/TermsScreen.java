package com.qyik.hacks.gui;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.config.HacksConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CheckboxWidget;
import net.minecraft.text.Text;

/**
 * Full terms of service screen that must be accepted before any hack modules can be enabled.
 * The user must scroll to the bottom and check a checkbox before the Accept button activates.
 */
public class TermsScreen extends Screen {

    private static final String TERMS_TEXT =
            "QYIK HACKS - TERMS OF USE\n" +
            "\n" +
            "By accepting these terms, you acknowledge and agree to the following:\n" +
            "\n" +
            "1. USAGE RESTRICTIONS\n" +
            "These hack/cheat modules are provided EXCLUSIVELY for use in:\n" +
            "  - Singleplayer worlds\n" +
            "  - Servers where you have EXPLICIT PERMISSION from the server owner\n" +
            "\n" +
            "2. PROHIBITED USE\n" +
            "Using these features on public servers, realms, or any multiplayer\n" +
            "environment without explicit permission from the server administrator\n" +
            "is STRICTLY PROHIBITED.\n" +
            "\n" +
            "3. CONSEQUENCES\n" +
            "Unauthorized use of these features may result in:\n" +
            "  - Permanent bans from servers and platforms\n" +
            "  - Violation of Minecraft's End User License Agreement (EULA)\n" +
            "  - Violation of server-specific rules and terms of service\n" +
            "\n" +
            "4. DISCLAIMER\n" +
            "The developers of QyikHacks are not responsible for any consequences\n" +
            "resulting from misuse of these features. You use them entirely at\n" +
            "your own risk.\n" +
            "\n" +
            "5. AGREEMENT\n" +
            "I agree to only use these features in singleplayer or on servers\n" +
            "where I have explicit permission from the server owner. Using these\n" +
            "on public servers without permission may result in bans and is\n" +
            "against Minecraft's EULA.\n" +
            "\n" +
            "By checking the box below and clicking Accept, you confirm that\n" +
            "you have read, understood, and agree to these terms.";

    private final Screen parent;
    private ButtonWidget acceptButton;
    private boolean checkboxChecked = false;
    private int scrollOffset = 0;
    private int maxScroll = 0;
    private boolean scrolledToBottom = false;

    // Layout
    private static final int PADDING = 20;
    private static final int TEXT_AREA_TOP = 30;
    private static final int BOTTOM_HEIGHT = 70;
    private static final int LINE_HEIGHT = 12;

    private String[] lines;

    public TermsScreen(Screen parent) {
        super(Text.literal("QyikHacks - Terms of Use"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();

        // Split terms into lines
        lines = TERMS_TEXT.split("\n");

        // Calculate max scroll based on text height vs visible area
        int textAreaHeight = height - TEXT_AREA_TOP - BOTTOM_HEIGHT;
        int totalTextHeight = lines.length * LINE_HEIGHT;
        maxScroll = Math.max(0, totalTextHeight - textAreaHeight + LINE_HEIGHT);

        // Checkbox area
        int bottomY = height - BOTTOM_HEIGHT + 10;

        // Accept button (initially disabled)
        acceptButton = ButtonWidget.builder(Text.literal("Accept"), button -> {
            if (checkboxChecked && scrolledToBottom) {
                HacksConfig.getInstance().setTermsAccepted(true);
                client.setScreen(parent);
            }
        }).dimensions(width / 2 - 50, bottomY + 30, 100, 20).build();
        acceptButton.active = false;
        addDrawableChild(acceptButton);

        // Decline button
        ButtonWidget declineButton = ButtonWidget.builder(Text.literal("Decline"), button -> {
            client.setScreen(parent);
        }).dimensions(width / 2 + 60, bottomY + 30, 100, 20).build();
        addDrawableChild(declineButton);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Dark background
        context.fill(0, 0, width, height, 0xE0101018);

        // Title
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 10, 0xFF4444);

        // Terms text area with scrolling
        int textAreaHeight = height - TEXT_AREA_TOP - BOTTOM_HEIGHT;
        int textX = PADDING;
        int textY = TEXT_AREA_TOP;

        // Draw text area background
        context.fill(PADDING - 5, textY - 5, width - PADDING + 5, textY + textAreaHeight + 5, 0x80000000);

        // Scissor the text area
        context.enableScissor(PADDING - 5, textY - 5, width - PADDING + 5, textY + textAreaHeight + 5);

        for (int i = 0; i < lines.length; i++) {
            int lineY = textY + (i * LINE_HEIGHT) - scrollOffset;
            if (lineY >= textY - LINE_HEIGHT && lineY < textY + textAreaHeight + LINE_HEIGHT) {
                // Color headers differently
                int color = 0xCCCCCC;
                if (lines[i].matches("^\\d+\\..*")) {
                    color = 0xFFAA00; // Section headers in orange
                } else if (lines[i].startsWith("QYIK")) {
                    color = 0xFF4444; // Title in red
                } else if (lines[i].startsWith("  -")) {
                    color = 0xAAAAFF; // Bullet points in light blue
                }
                context.drawTextWithShadow(textRenderer, lines[i], textX, lineY, color);
            }
        }

        context.disableScissor();

        // Scroll indicator
        if (maxScroll > 0) {
            int scrollBarHeight = Math.max(20, (int) ((float) textAreaHeight / (textAreaHeight + maxScroll) * textAreaHeight));
            int scrollBarY = textY + (int) ((float) scrollOffset / maxScroll * (textAreaHeight - scrollBarHeight));
            context.fill(width - PADDING + 2, scrollBarY, width - PADDING + 6, scrollBarY + scrollBarHeight, 0x80FFFFFF);
        }

        // Check if scrolled to bottom
        if (scrollOffset >= maxScroll - 10) {
            scrolledToBottom = true;
        }

        // Checkbox area
        int bottomY = height - BOTTOM_HEIGHT + 10;

        // Draw checkbox manually
        int cbX = width / 2 - 150;
        int cbY = bottomY + 5;
        context.fill(cbX, cbY, cbX + 12, cbY + 12, 0xFFFFFFFF);
        context.fill(cbX + 1, cbY + 1, cbX + 11, cbY + 11, checkboxChecked ? 0xFF00AA00 : 0xFF333333);
        if (checkboxChecked) {
            context.drawTextWithShadow(textRenderer, "X", cbX + 3, cbY + 2, 0xFFFFFF);
        }

        String checkLabel = "I have read and agree to the terms above";
        int labelColor = scrolledToBottom ? 0xFFFFFF : 0x666666;
        context.drawTextWithShadow(textRenderer, checkLabel, cbX + 16, cbY + 2, labelColor);

        if (!scrolledToBottom) {
            context.drawCenteredTextWithShadow(textRenderer, "Please scroll to the bottom to read all terms",
                    width / 2, bottomY - 5, 0xFF6666);
        }

        // Update accept button state
        acceptButton.active = checkboxChecked && scrolledToBottom;

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollOffset = (int) Math.max(0, Math.min(maxScroll, scrollOffset - verticalAmount * LINE_HEIGHT * 3));
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Checkbox click detection
        int cbX = width / 2 - 150;
        int cbY = height - BOTTOM_HEIGHT + 15;
        if (scrolledToBottom && mouseX >= cbX && mouseX <= cbX + 12 && mouseY >= cbY && mouseY <= cbY + 12) {
            checkboxChecked = !checkboxChecked;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}

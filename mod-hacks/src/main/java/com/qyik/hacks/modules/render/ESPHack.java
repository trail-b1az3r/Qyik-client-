package com.qyik.hacks.modules.render;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.RenderEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import com.qyik.hacks.util.RenderUtil;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;

/**
 * Entity/player highlighting through walls using bounding box outlines.
 * Color coded by entity type with configurable render distance.
 * Name tags are visible through walls.
 */
public class ESPHack extends HackModule {

    private final Setting<Double> renderDistance = numberSetting("Render Distance", "Max distance to render ESP", 64.0, 16.0, 256.0);
    private final Setting<Boolean> showPlayers = booleanSetting("Players", "Highlight players", true);
    private final Setting<Boolean> showHostile = booleanSetting("Hostile", "Highlight hostile mobs", true);
    private final Setting<Boolean> showPassive = booleanSetting("Passive", "Highlight passive mobs", true);
    private final Setting<Boolean> showItems = booleanSetting("Items", "Highlight dropped items", true);
    private final Setting<Boolean> showNames = booleanSetting("Name Tags", "Show names through walls", true);
    private final Setting<Double> lineWidth = numberSetting("Line Width", "ESP box line width", 2.0, 1.0, 5.0);

    // Color constants
    private static final Color COLOR_PLAYER = new Color(255, 50, 50, 200);       // Red
    private static final Color COLOR_HOSTILE = new Color(255, 165, 0, 200);       // Orange
    private static final Color COLOR_PASSIVE = new Color(50, 255, 50, 200);       // Green
    private static final Color COLOR_ITEM = new Color(255, 255, 50, 200);         // Yellow

    public ESPHack() {
        // Right-Alt + E as keybind (E with modifier)
        super("ESP", "Entity highlighting through walls", Category.RENDER, GLFW.GLFW_KEY_E);
    }

    @Override
    @EventHandler
    public void onRender(RenderEvent event) {
        if (!PlayerUtil.isInGame()) return;

        MatrixStack matrices = event.getMatrixStack();

        for (Entity entity : mc.world.getEntities()) {
            if (entity == mc.player) continue;
            if (mc.player.distanceTo(entity) > renderDistance.getValue()) continue;

            Color color = getEntityColor(entity);
            if (color == null) continue; // Entity type not enabled

            // Interpolate entity position for smooth rendering
            double tickDelta = event.getTickDelta();
            double x = entity.prevX + (entity.getX() - entity.prevX) * tickDelta;
            double y = entity.prevY + (entity.getY() - entity.prevY) * tickDelta;
            double z = entity.prevZ + (entity.getZ() - entity.prevZ) * tickDelta;

            Box box = entity.getBoundingBox();
            Box renderBox = new Box(
                    x - entity.getWidth() / 2.0, y, z - entity.getWidth() / 2.0,
                    x + entity.getWidth() / 2.0, y + entity.getHeight(), z + entity.getWidth() / 2.0
            );

            // Draw box outline
            RenderUtil.drawBoxOutline(matrices, renderBox, color, (float) lineWidth.getValue().doubleValue());

            // Draw filled box with low alpha
            RenderUtil.drawBoxFilled(matrices, renderBox, RenderUtil.withAlpha(color, 30));

            // Draw name tag through walls
            if (showNames.getValue() && entity instanceof LivingEntity living) {
                drawNameTag(matrices, entity.getName().getString(), new Vec3d(x, y + entity.getHeight() + 0.3, z), color);
            }
        }
    }

    /**
     * Get the ESP color for an entity based on its type.
     * Returns null if the entity type is not enabled.
     */
    private Color getEntityColor(Entity entity) {
        if (entity instanceof PlayerEntity && showPlayers.getValue()) {
            return COLOR_PLAYER;
        } else if (entity instanceof HostileEntity && showHostile.getValue()) {
            return COLOR_HOSTILE;
        } else if (entity instanceof PassiveEntity && showPassive.getValue()) {
            return COLOR_PASSIVE;
        } else if (entity instanceof ItemEntity && showItems.getValue()) {
            return COLOR_ITEM;
        }
        return null;
    }

    /**
     * Draw a name tag at a world position that's visible through walls.
     * In 1.21.1, DrawContext is not available via inGameHud.getContext().
     * We construct a DrawContext directly from the available rendering state.
     */
    private void drawNameTag(MatrixStack matrices, String name, Vec3d pos, Color color) {
        Vec3d screenPos = RenderUtil.worldToScreen(pos);
        if (screenPos == null) return;

        TextRenderer textRenderer = mc.textRenderer;
        int textWidth = textRenderer.getWidth(name);
        float x = (float) screenPos.x - textWidth / 2f;
        float y = (float) screenPos.y;

        matrices.push();

        // Create a DrawContext using the immediate vertex consumer provider
        VertexConsumerProvider.Immediate immediate = mc.getBufferBuilders().getEntityVertexConsumers();
        net.minecraft.client.gui.DrawContext drawContext = new net.minecraft.client.gui.DrawContext(mc, immediate);

        int bgColor = (color.getRGB() & 0x00FFFFFF) | 0x60000000;
        drawContext.fill((int) x - 2, (int) y - 2, (int) x + textWidth + 2, (int) y + 10, bgColor);
        drawContext.drawText(textRenderer, name, (int) x, (int) y, 0xFFFFFFFF, true);
        immediate.draw();

        matrices.pop();
    }

    @Override
    public String getHudInfo() {
        long count = mc.world == null ? 0 : mc.world.getEntities().spliterator().estimateSize();
        return "[" + count + "]";
    }
}

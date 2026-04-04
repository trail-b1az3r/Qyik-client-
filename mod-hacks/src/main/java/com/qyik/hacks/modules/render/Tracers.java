package com.qyik.hacks.modules.render;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.RenderEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import com.qyik.hacks.util.RenderUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;

/**
 * Draws tracer lines from the player's crosshair to nearby entities.
 * Color coded by entity type, similar to ESP.
 */
public class Tracers extends HackModule {

    private final Setting<Double> maxDistance = numberSetting("Max Distance", "Maximum tracer distance", 64.0, 16.0, 256.0);
    private final Setting<Boolean> tracePlayers = booleanSetting("Players", "Draw tracers to players", true);
    private final Setting<Boolean> traceHostile = booleanSetting("Hostile", "Draw tracers to hostile mobs", true);
    private final Setting<Boolean> tracePassive = booleanSetting("Passive", "Draw tracers to passive mobs", false);
    private final Setting<Boolean> traceItems = booleanSetting("Items", "Draw tracers to dropped items", false);
    private final Setting<Double> lineWidth = numberSetting("Line Width", "Tracer line width", 1.5, 0.5, 5.0);

    // Colors matching ESP
    private static final Color COLOR_PLAYER = new Color(255, 50, 50, 220);
    private static final Color COLOR_HOSTILE = new Color(255, 165, 0, 220);
    private static final Color COLOR_PASSIVE = new Color(50, 255, 50, 220);
    private static final Color COLOR_ITEM = new Color(255, 255, 50, 220);

    public Tracers() {
        // T with modifier (Right-Alt + T)
        super("Tracers", "Lines from crosshair to entities", Category.RENDER, GLFW.GLFW_KEY_T);
    }

    @Override
    @EventHandler
    public void onRender(RenderEvent event) {
        if (!PlayerUtil.isInGame()) return;

        MatrixStack matrices = event.getMatrixStack();
        float tickDelta = event.getTickDelta();

        // Get the camera/eye position as the line origin
        Vec3d eyePos = mc.gameRenderer.getCamera().getPos();

        for (Entity entity : mc.world.getEntities()) {
            if (entity == mc.player) continue;

            double dist = mc.player.distanceTo(entity);
            if (dist > maxDistance.getValue()) continue;

            Color color = getEntityColor(entity);
            if (color == null) continue;

            // Interpolated entity position
            double x = entity.prevX + (entity.getX() - entity.prevX) * tickDelta;
            double y = entity.prevY + (entity.getY() - entity.prevY) * tickDelta;
            double z = entity.prevZ + (entity.getZ() - entity.prevZ) * tickDelta;
            Vec3d entityCenter = new Vec3d(x, y + entity.getHeight() / 2.0, z);

            // Draw line from camera to entity center
            RenderUtil.drawLine3D(matrices, eyePos, entityCenter, color,
                    (float) lineWidth.getValue().doubleValue());
        }
    }

    /**
     * Get the tracer color for an entity, or null if tracing is disabled for that type.
     */
    private Color getEntityColor(Entity entity) {
        if (entity instanceof PlayerEntity && tracePlayers.getValue()) {
            return COLOR_PLAYER;
        } else if (entity instanceof HostileEntity && traceHostile.getValue()) {
            return COLOR_HOSTILE;
        } else if (entity instanceof PassiveEntity && tracePassive.getValue()) {
            return COLOR_PASSIVE;
        } else if (entity instanceof ItemEntity && traceItems.getValue()) {
            return COLOR_ITEM;
        }
        return null;
    }

    @Override
    public String getHudInfo() {
        return "";
    }
}

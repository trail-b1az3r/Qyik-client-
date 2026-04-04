package com.qyik.hacks.util;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.awt.Color;

/**
 * Utility methods for rendering boxes, lines, and world-to-screen projection.
 * Updated for MC 1.21.1 rendering API:
 * - Uses VertexConsumerProvider and RenderLayer instead of deprecated shader references
 * - Removed RenderSystem.getModelViewMatrix() calls (removed in 1.21.x)
 * - Uses Tessellator/BufferBuilder with the 1.21.1 API
 */
public final class RenderUtil {

    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private RenderUtil() {
    }

    /**
     * Draw a 3D box outline in world space using RenderLayer.getLines().
     */
    public static void drawBoxOutline(MatrixStack matrices, Box box, Color color, float lineWidth) {
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        float x1 = (float) (box.minX - cam.x);
        float y1 = (float) (box.minY - cam.y);
        float z1 = (float) (box.minZ - cam.z);
        float x2 = (float) (box.maxX - cam.x);
        float y2 = (float) (box.maxY - cam.y);
        float z2 = (float) (box.maxZ - cam.z);

        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float a = color.getAlpha() / 255f;

        matrices.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.lineWidth(lineWidth);

        VertexConsumerProvider.Immediate immediate = mc.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer consumer = immediate.getBuffer(RenderLayer.getLines());
        Matrix4f matrix = matrices.peek().getPositionMatrix();

        // Bottom face
        drawLineSegment(consumer, matrices, matrix, x1, y1, z1, x2, y1, z1, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y1, z1, x2, y1, z2, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y1, z2, x1, y1, z2, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x1, y1, z2, x1, y1, z1, r, g, b, a);

        // Top face
        drawLineSegment(consumer, matrices, matrix, x1, y2, z1, x2, y2, z1, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y2, z1, x2, y2, z2, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y2, z2, x1, y2, z2, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x1, y2, z2, x1, y2, z1, r, g, b, a);

        // Vertical edges
        drawLineSegment(consumer, matrices, matrix, x1, y1, z1, x1, y2, z1, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y1, z1, x2, y2, z1, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x2, y1, z2, x2, y2, z2, r, g, b, a);
        drawLineSegment(consumer, matrices, matrix, x1, y1, z2, x1, y2, z2, r, g, b, a);

        immediate.draw();

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.lineWidth(1f);
        matrices.pop();
    }

    /**
     * Draw a filled 3D box in world space using RenderLayer.getDebugFilledBox().
     */
    public static void drawBoxFilled(MatrixStack matrices, Box box, Color color) {
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        float x1 = (float) (box.minX - cam.x);
        float y1 = (float) (box.minY - cam.y);
        float z1 = (float) (box.minZ - cam.z);
        float x2 = (float) (box.maxX - cam.x);
        float y2 = (float) (box.maxY - cam.y);
        float z2 = (float) (box.maxZ - cam.z);

        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float a = color.getAlpha() / 255f;

        matrices.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        VertexConsumerProvider.Immediate immediate = mc.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer consumer = immediate.getBuffer(RenderLayer.getDebugFilledBox());
        Matrix4f matrix = matrices.peek().getPositionMatrix();

        // Use WorldRenderer.drawBox helper logic - draw all 6 faces as quads
        // Bottom
        consumer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y1, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y1, z2).color(r, g, b, a);
        consumer.vertex(matrix, x1, y1, z2).color(r, g, b, a);

        // Top
        consumer.vertex(matrix, x1, y2, z1).color(r, g, b, a);
        consumer.vertex(matrix, x1, y2, z2).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z1).color(r, g, b, a);

        // North (z1)
        consumer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        consumer.vertex(matrix, x1, y2, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y1, z1).color(r, g, b, a);

        // South (z2)
        consumer.vertex(matrix, x1, y1, z2).color(r, g, b, a);
        consumer.vertex(matrix, x2, y1, z2).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        consumer.vertex(matrix, x1, y2, z2).color(r, g, b, a);

        // West (x1)
        consumer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        consumer.vertex(matrix, x1, y1, z2).color(r, g, b, a);
        consumer.vertex(matrix, x1, y2, z2).color(r, g, b, a);
        consumer.vertex(matrix, x1, y2, z1).color(r, g, b, a);

        // East (x2)
        consumer.vertex(matrix, x2, y1, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z1).color(r, g, b, a);
        consumer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        consumer.vertex(matrix, x2, y1, z2).color(r, g, b, a);

        immediate.draw();

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    /**
     * Draw a line between two world positions using RenderLayer.getLines().
     */
    public static void drawLine3D(MatrixStack matrices, Vec3d from, Vec3d to, Color color, float lineWidth) {
        Vec3d cam = mc.gameRenderer.getCamera().getPos();

        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float a = color.getAlpha() / 255f;

        matrices.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.lineWidth(lineWidth);

        VertexConsumerProvider.Immediate immediate = mc.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer consumer = immediate.getBuffer(RenderLayer.getLines());
        Matrix4f matrix = matrices.peek().getPositionMatrix();

        drawLineSegment(consumer, matrices, matrix,
                (float) (from.x - cam.x), (float) (from.y - cam.y), (float) (from.z - cam.z),
                (float) (to.x - cam.x), (float) (to.y - cam.y), (float) (to.z - cam.z),
                r, g, b, a);

        immediate.draw();

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.lineWidth(1f);
        matrices.pop();
    }

    /**
     * Project a world-space position to screen coordinates.
     * In 1.21.1, RenderSystem.getModelViewMatrix() is removed.
     * We use the projection matrix only, since the model-view is identity at HUD render time.
     *
     * @return Vec3d with x, y in screen pixels and z as depth, or null if behind camera
     */
    public static Vec3d worldToScreen(Vec3d worldPos) {
        Camera camera = mc.gameRenderer.getCamera();
        Vec3d cam = camera.getPos();

        // Transform to camera-relative coordinates
        float dx = (float) (worldPos.x - cam.x);
        float dy = (float) (worldPos.y - cam.y);
        float dz = (float) (worldPos.z - cam.z);

        // Build the camera rotation matrix manually from camera pitch/yaw
        // Camera looks along -Z in its local space
        float pitch = camera.getPitch();
        float yaw = camera.getYaw();

        double radPitch = Math.toRadians(pitch);
        double radYaw = Math.toRadians(yaw + 180.0f);

        float cosPitch = (float) Math.cos(radPitch);
        float sinPitch = (float) Math.sin(radPitch);
        float cosYaw = (float) Math.cos(radYaw);
        float sinYaw = (float) Math.sin(radYaw);

        // Rotate point into camera space
        // Right vector:   ( cosYaw,       0,       sinYaw)
        // Up vector:      (-sinPitch*sinYaw, cosPitch, sinPitch*cosYaw)  -- approximate
        // Forward vector: (-cosPitch*sinYaw, -sinPitch, cosPitch*cosYaw) -- into screen

        float rx = cosYaw * dx + sinYaw * dz;
        float ry = -sinPitch * sinYaw * dx + cosPitch * dy + sinPitch * cosYaw * dz;
        float rz = -cosPitch * sinYaw * dx - sinPitch * dy + cosPitch * cosYaw * dz;

        if (rz <= 0.0f) {
            return null; // Behind camera
        }

        // Apply perspective projection
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        Vector4f clipPos = new Vector4f(rx, ry, rz, 1.0f);
        clipPos.mul(projection);

        if (clipPos.w <= 0.0f) {
            return null;
        }

        // Perspective divide
        float ndcX = clipPos.x / clipPos.w;
        float ndcY = clipPos.y / clipPos.w;

        // Convert to screen coordinates
        int width = mc.getWindow().getScaledWidth();
        int height = mc.getWindow().getScaledHeight();
        float screenX = (ndcX + 1.0f) * 0.5f * width;
        float screenY = (1.0f - ndcY) * 0.5f * height;

        return new Vec3d(screenX, screenY, rz);
    }

    /**
     * Get a color with modified alpha.
     */
    public static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }

    /**
     * Interpolate between two colors.
     */
    public static Color lerpColor(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)
        );
    }

    // --- Internal helpers ---

    /**
     * Draw a line segment using LINES render layer with proper normals.
     * In 1.21.1, RenderLayer.getLines() uses POSITION_COLOR_NORMAL vertex format.
     */
    private static void drawLineSegment(VertexConsumer consumer, MatrixStack matrices, Matrix4f matrix,
                                         float x1, float y1, float z1,
                                         float x2, float y2, float z2,
                                         float r, float g, float b, float a) {
        // Compute the normal direction for the line
        float nx = x2 - x1;
        float ny = y2 - y1;
        float nz = z2 - z1;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 0) {
            nx /= len;
            ny /= len;
            nz /= len;
        } else {
            nx = 0;
            ny = 1;
            nz = 0;
        }

        consumer.vertex(matrix, x1, y1, z1).color(r, g, b, a).normal(matrices.peek(), nx, ny, nz);
        consumer.vertex(matrix, x2, y2, z2).color(r, g, b, a).normal(matrices.peek(), nx, ny, nz);
    }
}

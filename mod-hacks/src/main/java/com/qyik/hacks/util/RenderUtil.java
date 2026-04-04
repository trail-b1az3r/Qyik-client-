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
 */
public final class RenderUtil {

    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private RenderUtil() {
    }

    /**
     * Draw a 3D box outline in world space.
     */
    public static void drawBoxOutline(MatrixStack matrices, Box box, Color color, float lineWidth) {
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        double x1 = box.minX - cam.x;
        double y1 = box.minY - cam.y;
        double z1 = box.minZ - cam.z;
        double x2 = box.maxX - cam.x;
        double y2 = box.maxY - cam.y;
        double z2 = box.maxZ - cam.z;

        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float a = color.getAlpha() / 255f;

        matrices.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.lineWidth(lineWidth);
        RenderSystem.setShader(GameRenderer::getRenderTypeLineProgram);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);

        Matrix4f matrix = matrices.peek().getPositionMatrix();

        // Bottom face
        drawLine(buffer, matrix, x1, y1, z1, x2, y1, z1, r, g, b, a);
        drawLine(buffer, matrix, x2, y1, z1, x2, y1, z2, r, g, b, a);
        drawLine(buffer, matrix, x2, y1, z2, x1, y1, z2, r, g, b, a);
        drawLine(buffer, matrix, x1, y1, z2, x1, y1, z1, r, g, b, a);

        // Top face
        drawLine(buffer, matrix, x1, y2, z1, x2, y2, z1, r, g, b, a);
        drawLine(buffer, matrix, x2, y2, z1, x2, y2, z2, r, g, b, a);
        drawLine(buffer, matrix, x2, y2, z2, x1, y2, z2, r, g, b, a);
        drawLine(buffer, matrix, x1, y2, z2, x1, y2, z1, r, g, b, a);

        // Vertical edges
        drawLine(buffer, matrix, x1, y1, z1, x1, y2, z1, r, g, b, a);
        drawLine(buffer, matrix, x2, y1, z1, x2, y2, z1, r, g, b, a);
        drawLine(buffer, matrix, x2, y1, z2, x2, y2, z2, r, g, b, a);
        drawLine(buffer, matrix, x1, y1, z2, x1, y2, z2, r, g, b, a);

        BufferRenderer.drawWithGlobalProgram(buffer.end());

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.lineWidth(1f);
        matrices.pop();
    }

    /**
     * Draw a filled 3D box in world space.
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
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        Matrix4f matrix = matrices.peek().getPositionMatrix();

        // Bottom
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a);
        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a);

        // Top
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a);
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a);

        // North (z1)
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a);

        // South (z2)
        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a);
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a);

        // West (x1)
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a);
        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a);
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a);
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a);

        // East (x2)
        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a);
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a);
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a);

        BufferRenderer.drawWithGlobalProgram(buffer.end());

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    /**
     * Draw a line between two world positions.
     */
    public static void drawLine3D(MatrixStack matrices, Vec3d from, Vec3d to, Color color, float lineWidth) {
        Vec3d cam = mc.gameRenderer.getCamera().getPos();

        matrices.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.lineWidth(lineWidth);
        RenderSystem.setShader(GameRenderer::getRenderTypeLineProgram);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        Matrix4f matrix = matrices.peek().getPositionMatrix();

        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float a = color.getAlpha() / 255f;

        buffer.vertex(matrix, (float) (from.x - cam.x), (float) (from.y - cam.y), (float) (from.z - cam.z))
                .color(r, g, b, a);
        buffer.vertex(matrix, (float) (to.x - cam.x), (float) (to.y - cam.y), (float) (to.z - cam.z))
                .color(r, g, b, a);

        BufferRenderer.drawWithGlobalProgram(buffer.end());

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.lineWidth(1f);
        matrices.pop();
    }

    /**
     * Project a world-space position to screen coordinates.
     *
     * @return Vec3d with x, y in screen pixels and z as depth, or null if behind camera
     */
    public static Vec3d worldToScreen(Vec3d worldPos) {
        Camera camera = mc.gameRenderer.getCamera();
        Vec3d cam = camera.getPos();

        Vector4f pos = new Vector4f(
                (float) (worldPos.x - cam.x),
                (float) (worldPos.y - cam.y),
                (float) (worldPos.z - cam.z),
                1.0f
        );

        // Apply model-view and projection matrices
        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());

        pos.mul(modelView);
        pos.mul(projection);

        if (pos.w <= 0.0f) {
            return null; // Behind camera
        }

        // Perspective divide
        float ndcX = pos.x / pos.w;
        float ndcY = pos.y / pos.w;

        // Convert to screen coordinates
        int width = mc.getWindow().getScaledWidth();
        int height = mc.getWindow().getScaledHeight();
        float screenX = (ndcX + 1.0f) * 0.5f * width;
        float screenY = (1.0f - ndcY) * 0.5f * height;

        return new Vec3d(screenX, screenY, pos.z);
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

    private static void drawLine(BufferBuilder buffer, Matrix4f matrix,
                                  double x1, double y1, double z1,
                                  double x2, double y2, double z2,
                                  float r, float g, float b, float a) {
        buffer.vertex(matrix, (float) x1, (float) y1, (float) z1).color(r, g, b, a);
        buffer.vertex(matrix, (float) x2, (float) y2, (float) z2).color(r, g, b, a);
    }
}

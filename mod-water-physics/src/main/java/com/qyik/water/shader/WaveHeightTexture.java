package com.qyik.water.shader;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.physics.WaveGrid;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

/**
 * GPU texture containing wave simulation heights in GL_R32F format.
 * Updated each frame from WaveGrid data with smooth interpolation
 * between simulation steps for visually seamless wave motion.
 */
public class WaveHeightTexture {

    private int textureId;
    private final int width;
    private final int height;
    private float originX;
    private float originZ;

    private FloatBuffer pixelBuffer;
    private boolean allocated = false;

    public WaveHeightTexture(int width, int height) {
        this.width = width;
        this.height = height;
        allocate();
    }

    /**
     * Allocates the GL texture and CPU-side buffer.
     */
    private void allocate() {
        textureId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);

        // R32F format: single-channel 32-bit float
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F,
                width, height, 0, GL11.GL_RED, GL11.GL_FLOAT, (FloatBuffer) null);

        // Linear filtering for smooth interpolation when sampling between texels
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

        // Clamp to edge to prevent wrapping artifacts at grid boundaries
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

        // Allocate CPU buffer for upload
        pixelBuffer = MemoryUtil.memAllocFloat(width * height);

        allocated = true;
    }

    /**
     * Updates the texture with interpolated wave height data from the grid.
     * Performs temporal interpolation between the current and previous simulation
     * snapshots for smooth rendering between discrete simulation steps.
     *
     * @param grid      the wave grid to read heights from
     * @param tickDelta interpolation factor (0.0 = previous step, 1.0 = current step)
     */
    public void update(WaveGrid grid, float tickDelta) {
        if (!allocated || textureId <= 0) return;

        double[] current = grid.getRenderSnapshot();
        double[] previous = grid.getPrevRenderSnapshot();

        if (current == null || previous == null) return;

        this.originX = grid.getOriginX();
        this.originZ = grid.getOriginZ();

        // Interpolate between previous and current simulation state
        pixelBuffer.clear();
        int size = Math.min(width * height, current.length);
        for (int i = 0; i < size; i++) {
            float interpolated = (float) (previous[i] + (current[i] - previous[i]) * tickDelta);
            pixelBuffer.put(interpolated);
        }
        // Fill remainder with zero if grid is smaller than texture
        for (int i = size; i < width * height; i++) {
            pixelBuffer.put(0.0f);
        }
        pixelBuffer.flip();

        // Upload to GPU
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0,
                width, height, GL11.GL_RED, GL11.GL_FLOAT, pixelBuffer);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    /**
     * Returns the GL texture ID for binding.
     */
    public int getTextureId() {
        return textureId;
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public float getOriginX() { return originX; }
    public float getOriginZ() { return originZ; }

    /**
     * Releases all GL and CPU resources.
     */
    public void destroy() {
        if (textureId > 0) {
            GL11.glDeleteTextures(textureId);
            textureId = 0;
        }
        if (pixelBuffer != null) {
            MemoryUtil.memFree(pixelBuffer);
            pixelBuffer = null;
        }
        allocated = false;
    }
}

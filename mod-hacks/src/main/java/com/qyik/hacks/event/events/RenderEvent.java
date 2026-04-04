package com.qyik.hacks.event.events;

import net.minecraft.client.util.math.MatrixStack;

/**
 * Fired during world rendering, providing the matrix stack and partial tick for smooth rendering.
 */
public class RenderEvent {

    private final MatrixStack matrixStack;
    private final float tickDelta;

    public RenderEvent(MatrixStack matrixStack, float tickDelta) {
        this.matrixStack = matrixStack;
        this.tickDelta = tickDelta;
    }

    public MatrixStack getMatrixStack() {
        return matrixStack;
    }

    public float getTickDelta() {
        return tickDelta;
    }
}

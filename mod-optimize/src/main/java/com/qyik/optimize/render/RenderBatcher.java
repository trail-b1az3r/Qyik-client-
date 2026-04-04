package com.qyik.optimize.render;

import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.util.Identifier;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Render call batcher that minimizes GPU state changes.
 *
 * Optimization technique:
 *   Each OpenGL state change (binding textures, shaders, blend modes) is expensive.
 *   Vanilla Minecraft renders chunks in spatial order, causing frequent state switches
 *   as different block types use different textures/render layers.
 *
 *   This batcher:
 *   1. Collects all draw commands during the frame
 *   2. Sorts them by render state (texture atlas, blend mode, shader)
 *   3. Merges compatible commands into larger batches
 *   4. Optionally prepares indirect draw call buffers for single-dispatch rendering
 *
 *   Result: Reduces draw calls from thousands to hundreds, and state changes
 *   from hundreds to dozens.
 */
public class RenderBatcher {

    private final OptimizeConfig config;

    /**
     * A single draw command before batching.
     */
    public static class DrawCommand implements Comparable<DrawCommand> {
        public final Identifier texture;
        public final int renderLayer;       // 0=solid, 1=cutout, 2=translucent
        public final int shaderIndex;
        public final int vertexOffset;
        public final int vertexCount;
        public final float sortDistance;    // for translucent sorting
        public final long vboHandle;        // vertex buffer object

        public DrawCommand(Identifier texture, int renderLayer, int shaderIndex,
                           int vertexOffset, int vertexCount, float sortDistance,
                           long vboHandle) {
            this.texture = texture;
            this.renderLayer = renderLayer;
            this.shaderIndex = shaderIndex;
            this.vertexOffset = vertexOffset;
            this.vertexCount = vertexCount;
            this.sortDistance = sortDistance;
            this.vboHandle = vboHandle;
        }

        /**
         * Sort key: render layer first, then texture, then shader.
         * Translucent layer sorted back-to-front by distance.
         */
        @Override
        public int compareTo(DrawCommand other) {
            // Render layer first (solid before cutout before translucent)
            int cmp = Integer.compare(this.renderLayer, other.renderLayer);
            if (cmp != 0) return cmp;

            // Translucent: sort back-to-front
            if (this.renderLayer == 2) {
                return Float.compare(other.sortDistance, this.sortDistance);
            }

            // Opaque/cutout: group by texture to minimize binds
            cmp = this.texture.compareTo(other.texture);
            if (cmp != 0) return cmp;

            // Then by shader
            cmp = Integer.compare(this.shaderIndex, other.shaderIndex);
            if (cmp != 0) return cmp;

            // Then by VBO to minimize buffer binds
            return Long.compare(this.vboHandle, other.vboHandle);
        }
    }

    /**
     * A batched draw command - multiple draw commands merged into one.
     */
    public static class BatchedDraw {
        public final Identifier texture;
        public final int renderLayer;
        public final int shaderIndex;
        public final long vboHandle;
        public final List<int[]> segments; // list of (offset, count) pairs

        public BatchedDraw(Identifier texture, int renderLayer, int shaderIndex, long vboHandle) {
            this.texture = texture;
            this.renderLayer = renderLayer;
            this.shaderIndex = shaderIndex;
            this.vboHandle = vboHandle;
            this.segments = new ArrayList<>();
        }

        public void addSegment(int offset, int count) {
            // Try to merge with last segment if contiguous
            if (!segments.isEmpty()) {
                int[] last = segments.get(segments.size() - 1);
                if (last[0] + last[1] == offset) {
                    last[1] += count;
                    return;
                }
            }
            segments.add(new int[]{offset, count});
        }

        public int getTotalVertices() {
            int total = 0;
            for (int[] seg : segments) {
                total += seg[1];
            }
            return total;
        }
    }

    /**
     * Indirect draw command for GL_DRAW_INDIRECT_BUFFER.
     * Maps to glMultiDrawArraysIndirect or glMultiDrawElementsIndirect.
     */
    public static class IndirectDrawCommand {
        public final int count;      // vertex count
        public final int instanceCount;
        public final int first;      // first vertex offset
        public final int baseInstance;

        public IndirectDrawCommand(int count, int first) {
            this.count = count;
            this.instanceCount = 1;
            this.first = first;
            this.baseInstance = 0;
        }
    }

    // Per-frame command collection
    private final ConcurrentLinkedQueue<DrawCommand> pendingCommands = new ConcurrentLinkedQueue<>();
    private final List<BatchedDraw> currentBatches = new ArrayList<>();
    private final List<IndirectDrawCommand> indirectCommands = new ArrayList<>();

    // Stats
    private int frameDrawCalls = 0;
    private int frameBatchedDrawCalls = 0;
    private int frameStateChanges = 0;

    public RenderBatcher(OptimizeConfig config) {
        this.config = config;
    }

    /**
     * Called at the start of each frame to reset state.
     */
    public void beginFrame() {
        pendingCommands.clear();
        currentBatches.clear();
        indirectCommands.clear();
        frameDrawCalls = 0;
        frameBatchedDrawCalls = 0;
        frameStateChanges = 0;
    }

    /**
     * Submit a draw command for batching.
     * Thread-safe - can be called from chunk build threads.
     */
    public void submitDraw(DrawCommand cmd) {
        if (!config.isRenderBatchingEnabled()) {
            return; // Batching disabled, commands go through vanilla path
        }
        pendingCommands.add(cmd);
        frameDrawCalls++;
    }

    /**
     * Process all pending commands into batches.
     * Called on render thread before actual drawing.
     */
    public void flush() {
        if (!config.isRenderBatchingEnabled() || pendingCommands.isEmpty()) {
            return;
        }

        // Drain into sortable list
        List<DrawCommand> commands = new ArrayList<>(pendingCommands.size());
        DrawCommand cmd;
        while ((cmd = pendingCommands.poll()) != null) {
            commands.add(cmd);
        }

        // Sort by state to minimize changes
        Collections.sort(commands);

        // Build batches by grouping compatible commands
        BatchedDraw currentBatch = null;

        for (DrawCommand dc : commands) {
            boolean canMerge = currentBatch != null
                    && currentBatch.texture.equals(dc.texture)
                    && currentBatch.renderLayer == dc.renderLayer
                    && currentBatch.shaderIndex == dc.shaderIndex
                    && currentBatch.vboHandle == dc.vboHandle
                    && currentBatch.getTotalVertices() + dc.vertexCount <= config.getMaxBatchSize();

            if (canMerge) {
                currentBatch.addSegment(dc.vertexOffset, dc.vertexCount);
            } else {
                if (currentBatch != null) {
                    currentBatches.add(currentBatch);
                    frameStateChanges++;
                }
                currentBatch = new BatchedDraw(dc.texture, dc.renderLayer,
                        dc.shaderIndex, dc.vboHandle);
                currentBatch.addSegment(dc.vertexOffset, dc.vertexCount);
            }
        }

        if (currentBatch != null) {
            currentBatches.add(currentBatch);
            frameStateChanges++;
        }

        frameBatchedDrawCalls = currentBatches.size();

        // Prepare indirect draw buffer if enabled
        if (config.isIndirectDrawEnabled()) {
            prepareIndirectDrawBuffer();
        }
    }

    /**
     * Prepare indirect draw commands for GPU-driven rendering.
     * All commands sharing the same state can be dispatched in a single
     * glMultiDrawArraysIndirect call.
     */
    private void prepareIndirectDrawBuffer() {
        indirectCommands.clear();
        for (BatchedDraw batch : currentBatches) {
            for (int[] segment : batch.segments) {
                indirectCommands.add(new IndirectDrawCommand(segment[1], segment[0]));
            }
        }
    }

    /**
     * Called at end of frame for cleanup and stats.
     */
    public void endFrame() {
        flush();
    }

    /**
     * Get the batched draw list for the current frame.
     */
    public List<BatchedDraw> getBatches() {
        return Collections.unmodifiableList(currentBatches);
    }

    /**
     * Get indirect draw commands for the current frame.
     */
    public List<IndirectDrawCommand> getIndirectCommands() {
        return Collections.unmodifiableList(indirectCommands);
    }

    // --- Stats ---
    public int getFrameDrawCalls() { return frameDrawCalls; }
    public int getFrameBatchedDrawCalls() { return frameBatchedDrawCalls; }
    public int getFrameStateChanges() { return frameStateChanges; }

    public float getBatchingEfficiency() {
        if (frameDrawCalls == 0) return 1.0f;
        return 1.0f - ((float) frameBatchedDrawCalls / frameDrawCalls);
    }
}

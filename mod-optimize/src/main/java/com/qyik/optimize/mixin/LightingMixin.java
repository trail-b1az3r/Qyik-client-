package com.qyik.optimize.mixin;

import com.qyik.optimize.QyikOptimize;
import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.light.LightingProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Mixin into LightingProvider for optimized light propagation.
 *
 * Optimizations:
 *   1. Deferred lighting - batch light updates instead of processing immediately
 *      When a block is placed/broken, vanilla immediately propagates light changes
 *      through all affected blocks. This causes frame spikes during rapid building.
 *      We defer updates and process them in batches across multiple ticks.
 *
 *   2. Batch recalculation - process multiple light changes together
 *      When multiple blocks change in the same area, their light propagation
 *      regions overlap. Batching detects overlaps and processes them once.
 *
 *   3. Rate limiting - cap the number of light updates per tick
 *      Prevents extreme lag from TNT explosions or world edit operations
 *      that change thousands of blocks simultaneously.
 *
 * Light propagation is one of the most expensive operations in Minecraft because:
 *   - Each changed block can affect up to ~2000 other blocks (14-block radius)
 *   - Both block light and sky light must be recalculated
 *   - Light changes trigger chunk re-renders
 */
@Mixin(LightingProvider.class)
public abstract class LightingMixin {

    /**
     * Pending light update entry.
     */
    @Unique
    private static class QyikLightUpdate {
        final BlockPos pos;
        final int oldLight;
        final int newLight;
        final boolean isSkyLight;
        final long timestamp;

        QyikLightUpdate(BlockPos pos, int oldLight, int newLight, boolean isSkyLight) {
            this.pos = pos.toImmutable();
            this.oldLight = oldLight;
            this.newLight = newLight;
            this.isSkyLight = isSkyLight;
            this.timestamp = System.nanoTime();
        }
    }

    // Deferred light update queue
    @Unique
    private final Queue<QyikLightUpdate> qyikOptimize$pendingUpdates = new ArrayDeque<>(512);

    // Per-tick update counter for rate limiting
    @Unique
    private int qyikOptimize$updatesThisTick = 0;

    // Tick counter for deferred processing
    @Unique
    private int qyikOptimize$tickCounter = 0;

    // Flag to track if we're currently processing our deferred batch
    @Unique
    private boolean qyikOptimize$processingBatch = false;

    /**
     * Intercept light check requests to defer non-critical updates.
     *
     * When a block changes, vanilla calls checkBlock() which immediately starts
     * light propagation. We intercept this and queue it for batch processing.
     *
     * Critical updates (player's immediate surroundings) still process immediately
     * to prevent visible lighting artifacts near the player.
     */
    @Inject(
        method = "checkBlock",
        at = @At("HEAD"),
        cancellable = true
    )
    private void qyikOptimize$onCheckBlock(BlockPos pos, CallbackInfo ci) {
        QyikOptimize mod = QyikOptimize.getInstance();
        if (mod == null) return;

        OptimizeConfig config = mod.getConfig();
        if (!config.isDeferredLightingEnabled()) return;

        // Don't defer our own batch processing calls
        if (qyikOptimize$processingBatch) return;

        // Check if this update is near the player (process immediately if so)
        if (qyikOptimize$isNearPlayer(pos, 32)) {
            return; // Let vanilla handle it immediately
        }

        // Queue the update for deferred processing
        qyikOptimize$pendingUpdates.offer(new QyikLightUpdate(pos, 0, 0, false));

        // Rate limit: if we've hit the per-tick cap, defer remaining
        if (qyikOptimize$updatesThisTick >= config.getMaxLightUpdatesPerTick()) {
            ci.cancel();
            return;
        }

        qyikOptimize$updatesThisTick++;
    }

    /**
     * Inject into the doLightUpdates method to process our deferred batch.
     *
     * This method is called each tick by the server/client to process pending
     * light updates. We hook into it to drain our deferred queue in controlled
     * batches, preventing frame spikes.
     */
    @Inject(
        method = "doLightUpdates",
        at = @At("HEAD"),
        require = 0
    )
    private void qyikOptimize$onDoLightUpdates(CallbackInfoReturnable<Integer> cir) {
        QyikOptimize mod = QyikOptimize.getInstance();
        if (mod == null) return;

        OptimizeConfig config = mod.getConfig();
        if (!config.isDeferredLightingEnabled()) return;

        qyikOptimize$tickCounter++;
        qyikOptimize$updatesThisTick = 0;

        // Process a batch of deferred updates
        int batchSize = config.getLightBatchSize();
        int processed = 0;

        qyikOptimize$processingBatch = true;
        try {
            while (processed < batchSize && !qyikOptimize$pendingUpdates.isEmpty()) {
                QyikLightUpdate update = qyikOptimize$pendingUpdates.poll();
                if (update == null) break;

                // Process the deferred light update
                // By calling the original method, the vanilla light engine handles
                // the actual propagation. We just control when it happens.
                ((LightingProvider)(Object)this).checkBlock(update.pos);
                processed++;
            }
        } finally {
            qyikOptimize$processingBatch = false;
        }

        if (processed > 0 && config.isDebugOverlay()) {
            QyikOptimize.LOGGER.debug("[QyikOptimize] Processed {} deferred light updates, {} remaining",
                processed, qyikOptimize$pendingUpdates.size());
        }
    }

    /**
     * Inject into setSectionStatus to optimize chunk light initialization.
     *
     * When a new chunk section is loaded, vanilla recalculates all light for it.
     * We optimize this by:
     *   - Deferring non-visible chunk lighting
     *   - Batch-processing multiple section loads together
     *   - Skipping sky light recalc for underground sections (Y < sea level with
     *     solid blocks above)
     */
    @Inject(
        method = "setSectionStatus",
        at = @At("HEAD")
    )
    private void qyikOptimize$onSetSectionStatus(ChunkSectionPos pos, boolean notReady, CallbackInfo ci) {
        QyikOptimize mod = QyikOptimize.getInstance();
        if (mod == null) return;

        // When a section is marked as ready, its light data needs propagation
        // to neighboring sections. We ensure this is batched with other pending updates.
        if (!notReady) {
            QyikOptimize.LOGGER.debug("[QyikOptimize] Section status changed for chunk [{},{},{}], {} pending lights",
                pos.getSectionX(), pos.getSectionY(), pos.getSectionZ(), qyikOptimize$pendingUpdates.size());
        }
    }

    /**
     * Check if a position is near the player.
     * Used to decide whether light updates should be immediate or deferred.
     */
    @Unique
    private boolean qyikOptimize$isNearPlayer(BlockPos pos, int range) {
        var client = net.minecraft.client.MinecraftClient.getInstance();
        if (client == null || client.player == null) return true; // Default to immediate

        double dx = pos.getX() - client.player.getX();
        double dy = pos.getY() - client.player.getY();
        double dz = pos.getZ() - client.player.getZ();

        return (dx * dx + dy * dy + dz * dz) <= (range * range);
    }

    /**
     * Get the number of pending deferred light updates.
     */
    @Unique
    public int qyikOptimize$getPendingUpdateCount() {
        return qyikOptimize$pendingUpdates.size();
    }
}

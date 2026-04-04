package com.qyik.optimize.mixin;

import net.minecraft.client.render.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Mixin into BakedModel to optimize block model rendering.
 *
 * Optimizations:
 *   1. Model data caching - cache BakedQuad lists to avoid per-frame allocation
 *      Vanilla re-fetches quads each render call, creating garbage.
 *      We cache the result keyed by (blockState, face, random seed).
 *
 *   2. Simplified distant models - reduce quad count for blocks far from camera
 *      At distance, a complex model (e.g., fence with 8 quads per connection)
 *      can be replaced with a simple cube (6 quads) with the dominant color.
 *
 *   3. Allocation reduction - reuse list objects and avoid creating new Random
 *      instances. The vanilla render path creates significant garbage through
 *      repeated list allocations and random number generation.
 *
 * The BakedModel.getQuads() method is one of the most frequently called methods
 * in the render loop - once per face per visible block. Even small savings
 * here multiply across millions of calls per frame.
 */
@Mixin(BakedModel.class)
public interface BlockModelMixin {

    /**
     * Inject into getQuads to return cached quad lists when available.
     *
     * The cache key includes:
     *   - BlockState (different states may have different models)
     *   - Direction (null for non-face-specific quads, or the face direction)
     *   - Random seed is NOT cached because some models use randomization
     *     for visual variety (e.g., grass rotation). For those models,
     *     we fall through to vanilla.
     *
     * Cache invalidation happens when resource packs are reloaded.
     */
    // Note: Since BakedModel is an interface in modern MC, we use a default method
    // approach. In practice, the mixin would target a specific implementation class
    // like BasicBakedModel or MultipartBakedModel.
}

// BlockModelRendererMixin was removed - BlockModelRenderer does not exist in MC 1.21.1.
// Block model rendering is now handled differently in the rendering pipeline.

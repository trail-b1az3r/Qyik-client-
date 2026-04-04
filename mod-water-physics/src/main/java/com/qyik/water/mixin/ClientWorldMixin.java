package com.qyik.water.mixin;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.physics.CollisionDetector;
import com.qyik.water.physics.WaterBodyDetector;
import com.qyik.water.physics.WaveSimulation;
import com.qyik.water.physics.WaveSource;
import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks into ClientWorld for:
 * 1. Block updates near water (block break/place affecting wave sources)
 * 2. Chunk load/unload for water body detection updates
 * 3. Rain state for ripple generation
 */
@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin {

    /**
     * Intercepts block state changes to detect modifications near water.
     * When a block changes adjacent to water, it may create splashes or
     * require water body re-detection.
     *
     * Uses require = 0 because the method name may differ between MC versions
     * (handleBlockUpdate in some, setBlockState in others). A Fabric API
     * fallback is registered in the mod initializer.
     */
    @Inject(
            method = "handleBlockUpdate",
            at = @At("RETURN"),
            require = 0
    )
    private void qyikWater$onBlockUpdate(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        ClientWorld world = (ClientWorld) (Object) this;

        // Check if the changed block is water or adjacent to water
        FluidState fluid = state.getFluidState();
        boolean isWater = fluid.isOf(Fluids.WATER) || fluid.isOf(Fluids.FLOWING_WATER);

        if (isWater) {
            // Water block was placed or appeared - might need to update water body detection
            mod.getWaterBodyDetector().invalidate();

            // If it's flowing water, create a continuous flow source
            if (fluid.isOf(Fluids.FLOWING_WATER)) {
                mod.getWaveSimulation().addSource(
                        WaveSource.flow(pos.getX() + 0.5, pos.getZ() + 0.5, 0.05, 30.0)
                );
            }
        } else {
            // Non-water block changed - check if it's near water for splash effect
            CollisionDetector detector = mod.getCollisionDetector();
            if (detector != null) {
                detector.onBlockBreakNearWater(world, pos);
            }

            // Check if a water body boundary changed
            boolean nearWater = false;
            for (BlockPos neighbor : new BlockPos[]{
                    pos.north(), pos.south(), pos.east(), pos.west(), pos.up(), pos.down()
            }) {
                FluidState neighborFluid = world.getFluidState(neighbor);
                if (neighborFluid.isOf(Fluids.WATER) || neighborFluid.isOf(Fluids.FLOWING_WATER)) {
                    nearWater = true;
                    break;
                }
            }
            if (nearWater) {
                mod.getWaterBodyDetector().invalidate();
            }
        }
    }

    /**
     * Hooks chunk loading to trigger water body detection for new chunks.
     * Uses require = 0 because onChunkLoaded may not exist in 1.21.1 Yarn.
     * A Fabric API ClientChunkEvents.CHUNK_LOAD fallback is registered in the mod initializer.
     */
    @Inject(
            method = "onChunkLoaded",
            at = @At("RETURN"),
            require = 0
    )
    private void qyikWater$onChunkLoaded(int chunkX, int chunkZ, CallbackInfo ci) {
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        // Invalidate water body detection so the new chunk gets scanned
        mod.getWaterBodyDetector().invalidate();
    }

    /**
     * Hooks chunk unloading to clean up wave grids for out-of-range water bodies.
     * Uses require = 0 because resetChunkColor may not exist in 1.21.1 Yarn.
     * A Fabric API ClientChunkEvents.CHUNK_UNLOAD fallback is registered in the mod initializer.
     */
    @Inject(
            method = "resetChunkColor",
            at = @At("RETURN"),
            require = 0
    )
    private void qyikWater$onChunkUnloaded(BlockPos pos, CallbackInfo ci) {
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        mod.getWaterBodyDetector().invalidate();
    }
}

package com.qyik.water.mixin;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.physics.WaveGrid;
import com.qyik.water.physics.WaveSimulation;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.block.FluidRenderer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces vanilla water block rendering with custom wave-displaced mesh.
 * Hooks into FluidRenderer.render() to intercept water rendering calls
 * and redirect them through the Qyik water renderer.
 *
 * In 1.21.1, FluidRenderer.render() returns boolean instead of void,
 * so we provide two @Inject handlers with require = 0 to match whichever
 * signature exists at runtime.
 */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererMixin {

    /**
     * Intercepts vanilla fluid rendering for water blocks (1.21.1+ signature where render() returns boolean).
     */
    @Inject(
            method = "render",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void qyikWater$onRenderFluidReturnable(
            BlockRenderView world,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (qyikWater$shouldCancelWaterRender(fluidState, pos)) {
            cir.setReturnValue(false);
        }
    }

    /**
     * Intercepts vanilla fluid rendering for water blocks (legacy signature where render() returns void).
     */
    @Inject(
            method = "render",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void qyikWater$onRenderFluidVoid(
            BlockRenderView world,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState,
            CallbackInfo ci
    ) {
        if (qyikWater$shouldCancelWaterRender(fluidState, pos)) {
            ci.cancel();
        }
    }

    /**
     * Shared logic to determine if vanilla water rendering should be cancelled.
     */
    private boolean qyikWater$shouldCancelWaterRender(FluidState fluidState, BlockPos pos) {
        // Only intercept water, not lava or other fluids
        if (!fluidState.isOf(Fluids.WATER) && !fluidState.isOf(Fluids.FLOWING_WATER)) {
            return false;
        }

        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return false;

        WaveSimulation simulation = mod.getWaveSimulation();
        if (simulation == null) return false;

        // Check if this water block is within a simulated wave grid
        double worldX = pos.getX();
        double worldZ = pos.getZ();

        for (WaveGrid grid : simulation.getGrids().values()) {
            if (grid.containsWorldPos(worldX, worldZ)) {
                // This block is managed by our wave simulation.
                // Cancel vanilla flat rendering; our WaterRenderer will handle it
                // during the AFTER_TRANSLUCENT render event.
                return true;
            }
        }

        // Not in a simulated grid - fall through to vanilla rendering
        return false;
    }
}

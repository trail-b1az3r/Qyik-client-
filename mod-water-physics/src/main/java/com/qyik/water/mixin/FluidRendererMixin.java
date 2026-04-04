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

/**
 * Replaces vanilla water block rendering with custom wave-displaced mesh.
 * Hooks into FluidRenderer.render() to intercept water rendering calls
 * and redirect them through the Qyik water renderer.
 */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererMixin {

    /**
     * Intercepts vanilla fluid rendering for water blocks.
     * When the fluid is water, cancels vanilla rendering so the custom
     * WaterRenderer handles it instead with wave-displaced geometry.
     */
    @Inject(
            method = "render",
            at = @At("HEAD"),
            cancellable = true
    )
    private void qyikWater$onRenderFluid(
            BlockRenderView world,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState,
            CallbackInfo ci
    ) {
        // Only intercept water, not lava or other fluids
        if (!fluidState.isOf(Fluids.WATER) && !fluidState.isOf(Fluids.FLOWING_WATER)) {
            return;
        }

        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        WaveSimulation simulation = mod.getWaveSimulation();
        if (simulation == null) return;

        // Check if this water block is within a simulated wave grid
        double worldX = pos.getX();
        double worldZ = pos.getZ();

        for (WaveGrid grid : simulation.getGrids().values()) {
            if (grid.containsWorldPos(worldX, worldZ)) {
                // This block is managed by our wave simulation.
                // Cancel vanilla flat rendering; our WaterRenderer will handle it
                // during the AFTER_TRANSLUCENT render event.
                ci.cancel();
                return;
            }
        }

        // Not in a simulated grid - fall through to vanilla rendering
    }
}
